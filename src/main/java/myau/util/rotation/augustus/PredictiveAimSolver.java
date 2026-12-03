package myau.util.rotation.augustus;

import java.util.ArrayList;
import myau.util.rotation.augustus.math.AugustusRandom;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import myau.util.rotation.augustus.simulation.AugustusPlayerSimulator;
import myau.util.rotation.augustus.simulation.EntityMotionSnapshot;
import myau.util.rotation.augustus.simulation.EntityMovementPredictor;
import myau.util.rotation.augustus.simulation.PlayerTickSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class PredictiveAimSolver {
    private static final Minecraft mc = Minecraft.getMinecraft();
    public static final int HISTORY_BUFFER_SIZE = 23;

    public int minTargetResponseTicks = 3;
    public int maxTargetResponseTicks = 5;
    public int minPlayerResponseTicks = 4;
    public int maxPlayerResponseTicks = 4;
    public float minAcceleration = 3.0F;
    public float maxAcceleration = 6.0F;
    public float minAimSpeed = 20.0F;
    public float maxAimSpeed = 30.0F;
    public double minLeadDistanceScale = 1.5;
    public double betterAccelerationFactor = 0.0;

    private Rotation previousTargetRotation = new Rotation();
    private Rotation currentTargetRotation = new Rotation();
    private EntityLivingBase lastTarget = null;

    public Rotation computeRotation(
        EntityLivingBase entity,
        EntityPlayerSP player,
        float currentYaw,
        float currentPitch,
        double targetYaw,
        double targetPitch,
        Vec3 aimDelta,
        Vec3 aimPoint,
        AugustusRotationState rotationState
    ) {
        if (entity == null || player == null) {
            return new Rotation(currentYaw, currentPitch);
        }
        Vec3 playerEyes = player.getPositionEyes(1.0F);
        Vec3 targetPos = McGeometryHelper.getInterpolatedPos(entity, 1.0F);

        int playerSpan = Math.max(1, this.maxPlayerResponseTicks - this.minPlayerResponseTicks + 1);
        Vec3 predPlayerPos = new Vec3(0.0, 0.0, 0.0);
        for (int i = this.minPlayerResponseTicks; i <= this.maxPlayerResponseTicks; i++) {
            predPlayerPos = predPlayerPos.add(McGeometryHelper.scale(this.predictEntityPosition(player, i), 1.0 / (double) playerSpan));
        }
        predPlayerPos = predPlayerPos.addVector(0.0, (double) player.getEyeHeight(), 0.0);

        int targetSpan = Math.max(1, this.maxTargetResponseTicks - this.minTargetResponseTicks + 1);
        Vec3 predTargetPos = new Vec3(0.0, 0.0, 0.0);
        for (int j = this.minTargetResponseTicks; j <= this.maxTargetResponseTicks; j++) {
            predTargetPos = predTargetPos.add(McGeometryHelper.scale(this.predictEntityPosition(entity, j), 1.0 / (double) targetSpan));
        }

        predTargetPos = this.enforceMinimumHorizontalLead(targetPos, playerEyes, predTargetPos, predPlayerPos, this.minLeadDistanceScale);
        Rotation currentRot = new Rotation(currentYaw, currentPitch);
        Rotation desiredRot = this.computePredictedTargetAngles(entity, player, predPlayerPos, predTargetPos, targetPos, currentRot);
        Rotation stepped = this.applyAccelerationAndHoldCheck(entity, player, playerEyes, desiredRot, currentRot, rotationState);
        this.lastTarget = entity;
        return this.applyAntiAxisLockJitter(stepped, new Rotation(MathHelper.wrapAngleTo180_float(currentYaw), currentPitch));
    }

    private float computeOverlapPitch(EntityPlayerSP player, EntityLivingBase entity, double currentPitch) {
        if (McGeometryHelper.getDistanceToEntityBox(player, entity) > 4.0F) {
            return (float) currentPitch;
        }
        ArrayList<Vec3> playerTraj = AugustusPlayerSimulator.predictPlayerTrajectory(
            5, player, player.posX, player.posY, player.posZ, AugustusPlayerSimulator.MoveInputState.fromPlayer(player)
        );
        ArrayList<Vec3> targetTraj = EntityMovementPredictor.predictTrajectoryFromServerPos(entity, playerTraj.size());
        playerTraj.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
        targetTraj.add(McGeometryHelper.getInterpolatedPos(entity, 1.0F));
        int count = Math.min(playerTraj.size(), targetTraj.size());
        double[][] ranges = new double[count][];
        ArrayList<Double> candidates = new ArrayList<>(count * 2);

        for (int i = 0; i < count; i++) {
            double expand = MathHelper.clamp_double((double) (McGeometryHelper.getDistanceToEntityBox(player, entity) - 3.0F) / 3.0, 0.0, 1.0);
            AxisAlignedBB box = EntityBoundsUtil.createPlayerBoundingBox(targetTraj.get(i), false).expand(expand, expand, expand);
            double[] range = HitboxAngleUtil.getPitchRange(playerTraj.get(i).addVector(0.0, (double) player.getEyeHeight(), 0.0), box);
            ranges[i] = range;
            candidates.add(range[0]);
            candidates.add(range[1]);
        }

        double bestA = currentPitch;
        double bestB = currentPitch;
        double bestDist = 0.0;
        int bestCount = -1;
        int bestIdx = 0;

        for (int i = 0; i < candidates.size(); i++) {
            double val = candidates.get(i);
            int hits = 0;
            for (double[] r : ranges) {
                if (val >= r[0] && val <= r[1]) {
                    hits++;
                }
            }
            if (hits > bestCount || (hits == bestCount && Math.abs(currentPitch - val) < bestDist)) {
                bestA = val;
                bestDist = Math.abs(currentPitch - val);
                bestCount = hits;
                bestIdx = i;
            }
        }

        bestDist = 0.0;
        bestCount = -1;
        for (int i = 0; i < candidates.size(); i++) {
            if (i != bestIdx) {
                double val = candidates.get(i);
                if (val != bestA) {
                    int hits = 0;
                    for (double[] r : ranges) {
                        if (val >= r[0] && val <= r[1]) {
                            hits++;
                        }
                    }
                    if (hits > bestCount || (hits == bestCount && Math.abs(bestA - val) < bestDist)) {
                        bestB = val;
                        bestDist = Math.abs(bestA - val);
                        bestCount = hits;
                        bestIdx = i;
                    }
                }
            }
        }

        double minPitch = Math.min(bestA, bestB);
        double maxPitch = Math.max(bestA, bestB);
        return (float) MathHelper.clamp_double(currentPitch, minPitch, maxPitch);
    }

    private Vec3 enforceMinimumHorizontalLead(Vec3 targetPos, Vec3 playerEyes, Vec3 predTargetPos, Vec3 predPlayerEyes, double minLead) {
        Vec3 curRel = targetPos.subtract(playerEyes);
        Vec3 predRel = predTargetPos.subtract(predPlayerEyes);
        Vec3 curHoriz = new Vec3(curRel.xCoord, 0.0, curRel.zCoord);
        Vec3 predHoriz = new Vec3(predRel.xCoord, 0.0, predRel.zCoord);
        Vec3 adjusted = null;
        double curLen = McGeometryHelper.length(curHoriz);
        if (McGeometryHelper.length(predHoriz) < minLead && curLen > 1.0E-6) {
            Vec3 shift = predTargetPos.subtract(targetPos);
            for (double dist = curLen; dist < 10.0; dist += 0.1) {
                adjusted = McGeometryHelper.scale(curHoriz, dist / curLen).add(playerEyes).add(shift);
                if (McGeometryHelper.length(adjusted.subtract(predPlayerEyes)) > minLead) {
                    break;
                }
            }
        }
        if (adjusted == null) {
            adjusted = predTargetPos;
        }
        return new Vec3(adjusted.xCoord, predTargetPos.yCoord, adjusted.zCoord);
    }

    private Rotation applyAntiAxisLockJitter(Rotation nextRot, Rotation prevRot) {
        double dYaw = Math.abs(EntityBoundsUtil.getShortestSignedAngleDelta((double) nextRot.yaw, (double) prevRot.yaw));
        double dPitch = (double) Math.abs(nextRot.pitch - prevRot.pitch);
        if ((!(dPitch > 0.075) && !(dYaw > 0.075))
            || (!(dYaw < 0.075) && !(dPitch < 0.075) && !(dYaw / dPitch < 0.1) && !(dPitch / dYaw < 0.1))) {
            return nextRot;
        }
        nextRot.yaw += AugustusRandom.nextFloat(-0.6, 0.6);
        nextRot.pitch += AugustusRandom.nextFloat(-0.6, 0.6);
        return new Rotation(nextRot.yaw, nextRot.pitch);
    }

    private void updateTargetRotationHistory(EntityLivingBase entity, float yaw, float pitch) {
        if (this.lastTarget != null && entity != null && entity.getEntityId() == this.lastTarget.getEntityId()) {
            this.previousTargetRotation = new Rotation(this.currentTargetRotation);
            this.currentTargetRotation = new Rotation(yaw, pitch);
        } else {
            this.previousTargetRotation = new Rotation(yaw, pitch);
            this.currentTargetRotation = new Rotation(yaw, pitch);
        }
    }

    private Vec3 predictEntityPositionWithOffset(EntityLivingBase entity, int ticks, int offset) {
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        if (entity != mc.thePlayer) {
            BoundedHistoryList<EntityMotionSnapshot> history = data.motionSnapshotHistory;
            if (history.isEmpty()) {
                return McGeometryHelper.getInterpolatedPos(entity, 1.0F);
            }
            EntityMotionSnapshot snapshot;
            if (!history.isFull()) {
                snapshot = history.get(history.size() - 1);
            } else {
                int idx = MathHelper.clamp_int(HISTORY_BUFFER_SIZE - ticks - 1 + offset, 0, history.size() - 1);
                snapshot = history.get(idx);
            }
            return EntityMovementPredictor.predictPositionFromSnapshot(entity, snapshot, ticks);
        }

        BoundedHistoryList<PlayerTickSnapshot> snaps = data.playerTickSnapshots;
        int startIdx = snaps.size() - ticks - 1;
        if (startIdx >= 0 && startIdx < snaps.size()) {
            ArrayList<PlayerTickSnapshot> list = new ArrayList<>();
            for (int i = startIdx; i < snaps.size(); i++) {
                list.add(snaps.get(i));
            }
            double[] pos = AugustusPlayerSimulator.simulatePlayerSnapshotsFinal((EntityPlayerSP) entity, list, ticks, false);
            return new Vec3(pos[0], pos[1], pos[2]);
        }
        return McGeometryHelper.getInterpolatedPos(entity, 1.0F);
    }

    private Rotation applyAccelerationAndHoldCheck(
        EntityLivingBase entity,
        EntityPlayerSP player,
        Vec3 playerEyes,
        Rotation targetRot,
        Rotation currentRot,
        AugustusRotationState rotationState
    ) {
        Vec3 bestHit = AugustusRotationEngine.getBestHitVec(entity, 0, 100);
        Rotation probeRot = new Rotation(
            currentRot.yaw,
            AugustusRotationEngine.getRotationsBetweenPoints(bestHit, playerEyes, currentRot, 180.0F, 180.0F).pitch
        );
        double expand = entity.hurtTime >= 5 && player.hurtTime <= 5 ? 0.2 : -0.3;
        MovingObjectPosition hit = RayTraceUtil.rayTraceEntity(1.0F, probeRot, 7.0, expand);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            Vec3 nextTargetPos = EntityMovementPredictor.predictConstantHorizontalPosition(entity, 1);
            AxisAlignedBB contracted = AugustusRotationEngine.createEntityBoxAt(entity, nextTargetPos.xCoord, nextTargetPos.yCoord, nextTargetPos.zCoord)
                .contract(0.3, 0.3, 0.3);
            double[] nextPlayerPos = AugustusPlayerSimulator.predictPlayerPosition(0, player);
            Vec3 nextEyes = new Vec3(nextPlayerPos[0], nextPlayerPos[1], nextPlayerPos[2]).addVector(0.0, (double) player.getEyeHeight(), 0.0);
            Vec3 nearest = AugustusRotationEngine.getScaledNearestPointInBox(nextEyes, contracted, 0, 100);
            float probePitch = AugustusRotationEngine.getRotationsBetweenPoints(nearest, nextEyes, currentRot, 180.0F, 180.0F).pitch;
            Vec3 look = McGeometryHelper.getLookCustom2(player, 1.0F, currentRot.yaw, probePitch);
            MovingObjectPosition nextHit = contracted.calculateIntercept(
                nextEyes,
                nextEyes.addVector(look.xCoord * 7.0, look.yCoord * 7.0, look.zCoord * 7.0)
            );
            if (nextHit != null || entity.hurtTime < 5 || player.hurtTime > 5) {
                targetRot.yaw = MathHelper.wrapAngleTo180_float(currentRot.yaw);
            }
        }

        this.updateTargetRotationHistory(entity, targetRot.yaw, targetRot.pitch);

        float prevYawDelta = rotationState != null
            ? rotationState.getPreviousRotation().yaw - rotationState.getLastTickRotation().yaw
            : 0.0F;
        float prevPitchDelta = rotationState != null
            ? rotationState.getPreviousRotation().pitch - rotationState.getLastTickRotation().pitch
            : 0.0F;

        float yawSpeed = AugustusRandom.nextFloat(this.minAimSpeed, this.maxAimSpeed);
        float yawAccel = AugustusRandom.nextFloat(this.minAcceleration, this.maxAcceleration);
        boolean useBetterAccel = this.betterAccelerationFactor != 0.0;
        float targetYawRate = (float) Math.min(
            (double) Math.abs(this.previousTargetRotation.yaw - this.currentTargetRotation.yaw) * this.betterAccelerationFactor,
            (double) this.minAimSpeed
        );
        float outYaw = AugustusRotationEngine.accelerateAngle(
            currentRot.yaw,
            targetRot.yaw,
            yawSpeed,
            prevYawDelta,
            yawAccel,
            this.minAcceleration,
            this.maxAcceleration,
            useBetterAccel,
            targetYawRate
        );

        float pitchSpeed = AugustusRandom.nextFloat(this.minAimSpeed, this.maxAimSpeed);
        float pitchAccel = AugustusRandom.nextFloat(this.minAcceleration, this.maxAcceleration);
        float targetPitchRate = (float) Math.min(
            (double) Math.abs(this.previousTargetRotation.pitch - this.currentTargetRotation.pitch) * this.betterAccelerationFactor,
            (double) this.minAimSpeed
        );
        float outPitch = AugustusRotationEngine.accelerateAngle(
            currentRot.pitch,
            targetRot.pitch,
            pitchSpeed,
            prevPitchDelta,
            pitchAccel,
            this.minAcceleration,
            this.maxAcceleration,
            useBetterAccel,
            targetPitchRate
        );
        return new Rotation(MathHelper.wrapAngleTo180_float(outYaw), outPitch);
    }

    private Rotation computePredictedTargetAngles(
        EntityLivingBase entity,
        EntityPlayerSP player,
        Vec3 predPlayerEyes,
        Vec3 predTargetPos,
        Vec3 curTargetPos,
        Rotation currentRot
    ) {
        AxisAlignedBB predBox = AugustusRotationEngine.createEntityBoxAt(entity, predTargetPos.xCoord, predTargetPos.yCoord, predTargetPos.zCoord);
        Vec3 aimDelta = AugustusRotationEngine.getScaledNearestPointInBox(predPlayerEyes, predBox, 100, 20).subtract(predPlayerEyes);
        float yaw = (float) (MathHelper.atan2(aimDelta.zCoord, aimDelta.xCoord) * 180.0 / Math.PI - 90.0);
        float pitch = this.computeOverlapPitch(player, entity, (double) currentRot.pitch);
        return new Rotation(yaw, pitch);
    }

    public void reset() {
        this.lastTarget = null;
    }

    private Vec3 predictEntityPosition(EntityLivingBase entity, int ticks) {
        return this.predictEntityPositionWithOffset(entity, ticks, 0);
    }
}
