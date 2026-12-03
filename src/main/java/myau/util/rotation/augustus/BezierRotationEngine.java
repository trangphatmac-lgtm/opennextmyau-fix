package myau.util.rotation.augustus;

import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import myau.util.rotation.augustus.math.DoubleSampleWindow;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.math.SimplexNoise;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import myau.util.rotation.augustus.simulation.AugustusPlayerSimulator;
import myau.util.rotation.augustus.simulation.EntityMovementPredictor;
import myau.util.rotation.augustus.simulation.PositionHistoryProvider;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class BezierRotationEngine {
    public boolean applyRecordedMouseJitter = false;
    private double lastYawFactor = 0.5;
    private final TargetTrajectoryPredictor trajectoryPredictor = new TargetTrajectoryPredictor();
    private RotationKinematicState kinematicState;
    private double[] overlapPitchRange;
    public float predictionInaccuracySmoothness = 0.05F;
    public double maxOrthogonalScale = 0.3;
    public boolean skipYawOutOfReach = true;
    private final DoubleSampleWindow angularVelocityWindow = new DoubleSampleWindow(4);
    public int minLookaheadTicks = 2;
    private int reactionTick = 0;
    public double maxPitchOffset = 0.0;
    private int lastReactionResetTick = 0;
    public int superCorrectionDelay = 0;
    private int lastVelocitySign = 0;
    private final double outOfReachYawTolerance = 15.0;
    public boolean duplicateEndControlPoint = true;
    public double maxAimpointAngleDiff = 60.0;
    public boolean adaptCurveIfNeeded = false;
    public double superCorrectionProbability = 0.0;
    public double bestVecPitchInterpolation = 0.0;
    public float pitchOffsetPhase = 0.0F;
    public boolean skipPitchOutOfReach = true;
    public final Random random = new Random();
    private AnglePredictionSample[] lastPredictionSamples;
    public double preDecelerationFactor = 1.0;
    public double minRotationOnTarget = 1.0;
    public double maxRotationOnTarget = 1.0;
    public double aimSpeed = 8.0;
    public double minPitchOffset = 0.0;
    private double forcedTargetPitch = Double.NaN;
    private double lastPitchFactor = 0.5;
    private float aimRadiusNoisePhase = 0.0F;
    private double storedVelocityDirection = 0.0;
    private final BezierRotationStepper curveStepper = new BezierRotationStepper();
    private BezierCurve2D activeCurve;
    public int attentionWindow = 3;
    public int maxReactionTime = 0;
    private double clampedOverlapPitch;
    public int minReactionTime = 0;
    private EntityLivingBase lastTarget;
    public int maxLookaheadTicks = 3;
    public double minYawOffset = -10.0;
    public double additionalInaccuracy = 0.0;
    public double minOrthogonalScale = 0.0;
    public float yawOffsetPhase = 0.0F;
    public double minPredictionInaccuracy = 0.0;
    public double maxPredictionInaccuracy = 0.0;
    public double maxOrthogonalMovement = 10.0;
    public double postDecelerationFactor = 1.0;
    public double pitchOffsetSpeed = 0.0;
    public double maxLookaheadSlopeThreshold = 30.0;
    public boolean additionalAccuracy = false;
    private int ticksSinceDirectionChange = 0;
    private Vec2d smoothedAimOffset;
    public double maxYawOffset = 10.0;
    public double yawOffsetSpeed = 0.05000000074505806;

    public void setPositionHistoryProvider(PositionHistoryProvider provider) {
        this.trajectoryPredictor.positionHistoryProvider = provider;
    }

    public Rotation computeRotation(
        EntityLivingBase entity,
        EntityPlayerSP player,
        float currentYaw,
        float currentPitch,
        double targetYaw,
        double targetPitch,
        Vec3 aimDelta,
        Vec3 aimPoint
    ) {
        this.curveStepper.adaptCurveIfNeeded = this.adaptCurveIfNeeded;
        this.curveStepper.aimSpeed = this.aimSpeed;
        this.curveStepper.preDecelerationFactor = this.preDecelerationFactor;
        this.curveStepper.postDecelerationFactor = this.postDecelerationFactor;

        if (this.kinematicState == null || this.kinematicState.getCreatedTick() + 1 != player.ticksExisted) {
            this.kinematicState = new RotationKinematicState(
                new Vec2d(
                    EntityBoundsUtil.getShortestSignedAngleDelta(
                        MathHelper.wrapAngleTo180_double((double) AugustusEntityTracker.getPrevReportedYaw()),
                        MathHelper.wrapAngleTo180_double((double) AugustusEntityTracker.getLastReportedYaw())
                    ) / 0.15 / 3.0,
                    (double) (AugustusEntityTracker.getLastReportedPitch() - AugustusEntityTracker.getPrevReportedPitch()) / 0.15 / 3.0
                ),
                (double) currentYaw,
                (double) currentPitch
            );
            this.activeCurve = null;
            this.reactionTick = player.ticksExisted;
            this.lastReactionResetTick = player.ticksExisted;
            this.smoothedAimOffset = null;
            this.aimRadiusNoisePhase = (float) ThreadLocalRandom.current().nextDouble(-100.0, 100.0);
        }

        if (this.lastTarget != entity) {
            this.activeCurve = null;
            this.kinematicState.setAngles((double) currentYaw, (double) currentPitch);
            this.smoothedAimOffset = null;
            this.aimRadiusNoisePhase = (float) ThreadLocalRandom.current().nextDouble(-100.0, 100.0);
        }

        this.lastTarget = entity;
        if (player.ticksExisted - this.reactionTick > this.maxReactionTime
            || (this.additionalAccuracy && player.ticksExisted - this.lastReactionResetTick > this.maxReactionTime)) {
            int delay = this.minReactionTime < this.maxReactionTime
                ? ThreadLocalRandom.current().nextInt(this.minReactionTime, this.maxReactionTime)
                : this.minReactionTime;
            this.lastReactionResetTick = this.reactionTick = player.ticksExisted - delay;
        }

        if (this.reactionTick < player.ticksExisted && Math.random() <= this.superCorrectionProbability) {
            this.trySuperCorrection(player, entity);
        }

        this.computeOverlapPitchRange(player, entity, (double) currentPitch);
        RotationKinematicState nextState = this.stepKinematicState(this.kinematicState, player, entity, targetPitch);
        this.kinematicState = nextState;
        return new Rotation((float) nextState.getYaw(), (float) nextState.getPitch());
    }

    private AnglePredictionSample[] predictTargetAngles(
        EntityPlayerSP player,
        EntityLivingBase entity,
        double minInaccuracy,
        double maxInaccuracy,
        double padding
    ) {
        int extraLookahead = this.maxLookaheadTicks > this.minLookaheadTicks
            ? this.random.nextInt(this.maxLookaheadTicks - this.minLookaheadTicks + 1)
            : 0;
        this.trajectoryPredictor.inaccuracyNoiseStep = this.predictionInaccuracySmoothness;
        int targetTick = player.ticksExisted + this.minLookaheadTicks + extraLookahead;
        AnglePredictionSample[] samples = this.trajectoryPredictor.predictYawBounds(
            player, entity, this.reactionTick, targetTick, this.attentionWindow, minInaccuracy, maxInaccuracy, padding
        );
        if (extraLookahead > 0
            && samples != null
            && Math.abs(samples[0].angularSlope + samples[1].angularSlope) / 2.0 > this.maxLookaheadSlopeThreshold / (double) extraLookahead) {
            targetTick = player.ticksExisted + this.minLookaheadTicks;
            samples = this.trajectoryPredictor.predictYawBounds(
                player, entity, this.reactionTick, targetTick, 3, minInaccuracy, maxInaccuracy, padding
            );
        }
        return samples;
    }

    public void syncCurrentRotation(float yaw, float pitch, boolean updateVelocity) {
        if (this.kinematicState != null) {
            this.kinematicState.setAngles((double) yaw, (double) pitch);
            if (updateVelocity) {
                this.kinematicState.setAngularVelocity(
                    new Vec2d(
                        EntityBoundsUtil.getShortestSignedAngleDelta(
                            MathHelper.wrapAngleTo180_double((double) AugustusEntityTracker.getLastReportedYaw()),
                            MathHelper.wrapAngleTo180_double((double) yaw)
                        ) / 0.15,
                        (double) (pitch - AugustusEntityTracker.getLastReportedPitch()) / 0.15
                    )
                );
            }
        }
    }

    private void buildBezierCurve(
        RotationKinematicState state,
        EntityPlayerSP player,
        EntityLivingBase entity,
        double angularSlope,
        double[] targetYawRange,
        double[] targetPitchRange,
        double bestVecPitch,
        boolean enforcedMinSpan
    ) {
        double startYaw = state.getYaw();
        double startPitch = state.getPitch();
        double tangentAngle = 0.0;
        if (this.activeCurve != null) {
            Vec2d cur = this.activeCurve.evaluate(this.activeCurve.getProgress());
            Vec2d prev = this.activeCurve.evaluate(this.activeCurve.getPreviousProgress());
            Vec2d tangent = cur.subtract(prev);
            startYaw = MathHelper.wrapAngleTo180_double(cur.x);
            startPitch = cur.y;
            tangentAngle = Math.atan2(tangent.y, tangent.x);
            if (!Double.isFinite(tangentAngle)) {
                tangentAngle = 0.0;
            }
            if (!this.activeCurve.stationary) {
                double centerDelta = HitboxAngleUtil.getShortestAngularDistance(
                    this.activeCurve.targetCenterYaw,
                    MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(targetYawRange, 0.5))
                );
                Vec3 eyes = player.getPositionEyes(1.0F);
                AxisAlignedBB box = EntityBoundsUtil.getEntityBoundingBoxAt(entity, McGeometryHelper.getInterpolatedPos(entity, 1.0F), true);
                if (enforcedMinSpan && centerDelta < this.outOfReachYawTolerance
                    && AugustusRotationEngine.clampPointToBox(eyes, box).distanceTo(eyes) > 3.0) {
                    if (this.skipYawOutOfReach && this.activeCurve.targetYawRange != null) {
                        targetYawRange = this.activeCurve.targetYawRange;
                    }
                    if (this.skipPitchOutOfReach && this.activeCurve.targetPitchRange != null) {
                        targetPitchRange = this.activeCurve.targetPitchRange;
                    }
                }
            }
        }

        Vec2d start = new Vec2d(startYaw, startPitch);
        double angleOffsetDeg = this.random.nextDouble() * this.maxAimpointAngleDiff * (double) (this.random.nextBoolean() ? -1 : 1);
        double minSpan = Math.min(
            HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(targetYawRange[0]), MathHelper.wrapAngleTo180_double(targetYawRange[1])),
            Math.abs(targetPitchRange[0] - targetPitchRange[1])
        );
        double radius = minSpan * MathStatisticsUtil.lerp(0.3, 0.8, (double) Math.abs(SimplexNoise.noise(this.aimRadiusNoisePhase, 0.0F))) / 2.0;
        this.aimRadiusNoisePhase += 0.025F;
        double rad = tangentAngle + angleOffsetDeg / 180.0 * Math.PI;
        Vec2d offset = new Vec2d(Math.cos(rad) * radius, Math.sin(rad) * radius);
        if (this.smoothedAimOffset != null) {
            double blend = this.maxRotationOnTarget > this.minRotationOnTarget
                ? ThreadLocalRandom.current().nextDouble(this.minRotationOnTarget, this.maxRotationOnTarget)
                : this.minRotationOnTarget;
            offset = this.smoothedAimOffset.lerp(offset, blend);
        }
        this.smoothedAimOffset = offset;

        Vec2d goal = offset.add(new Vec2d(HitboxAngleUtil.lerpRange(targetYawRange, 0.5), HitboxAngleUtil.lerpRange(targetPitchRange, 0.5)));
        this.angularVelocityWindow.add(Math.abs(angularSlope));

        double normYaw = HitboxAngleUtil.getNormalizedYawPosition(targetYawRange[0], targetYawRange[1], MathHelper.wrapAngleTo180_double(goal.x));
        double normPitch = MathStatisticsUtil.lerp(
            HitboxAngleUtil.inverseLerpRange(targetPitchRange, goal.y),
            MathHelper.clamp_double(HitboxAngleUtil.inverseLerpRange(targetPitchRange, startPitch), 0.0, 1.0),
            0.2
        );
        if (!Double.isFinite(this.lastPitchFactor)) {
            this.lastPitchFactor = 0.0;
        }
        double smoothedPitchFactor = MathStatisticsUtil.lerp(normPitch, this.lastPitchFactor, 0.5);
        this.lastYawFactor = normYaw;
        this.lastPitchFactor = normPitch;

        double yawNoise = (double) Math.abs(SimplexNoise.noise(this.yawOffsetPhase, 3.23F));
        double pitchNoise = (double) Math.abs(SimplexNoise.noise(this.pitchOffsetPhase, -5.34F));
        goal.x = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(targetYawRange, normYaw))
            + MathStatisticsUtil.lerp(this.minYawOffset, this.maxYawOffset, yawNoise);
        goal.y = HitboxAngleUtil.lerpRange(targetPitchRange, smoothedPitchFactor)
            + MathStatisticsUtil.lerp(this.minPitchOffset, this.maxPitchOffset, pitchNoise);
        goal.y = MathStatisticsUtil.lerp(goal.y, bestVecPitch, this.bestVecPitchInterpolation);
        if (Double.isFinite(this.forcedTargetPitch)) {
            goal.y = this.forcedTargetPitch;
            this.forcedTargetPitch = Double.NaN;
        }

        Vec2d delta = new Vec2d(
            EntityBoundsUtil.getShortestSignedAngleDelta(start.x, MathHelper.wrapAngleTo180_double(goal.x)),
            goal.y - start.y
        );
        Vec2d perp = delta.length() == 0.0 ? delta : delta.perpendicular().normalize();
        if (!Double.isFinite(perp.x) || !Double.isFinite(perp.y)) {
            perp = new Vec2d(0.0, 0.0);
        }

        double midT = this.random.nextDouble() * 0.2 + 0.4;
        double orthoMag = MathHelper.clamp_double(
            MathStatisticsUtil.lerp(this.minOrthogonalScale, this.maxOrthogonalScale, Math.random())
                * delta.length()
                * (double) (ThreadLocalRandom.current().nextBoolean() ? -1 : 1),
            -this.maxOrthogonalMovement,
            this.maxOrthogonalMovement
        );
        Vec2d midOffset = perp.length() == 0.0 ? new Vec2d(0.0, 0.0) : delta.scale(midT).add(perp.scale(orthoMag));

        BezierCurve2D curve = new BezierCurve2D();
        curve.controlPoints.add(start);
        curve.controlPoints.add(midOffset.add(start));
        curve.controlPoints.add(delta.add(start));
        if (this.duplicateEndControlPoint) {
            curve.controlPoints.add(delta.add(start));
        }
        curve.setProgress(1.0 / (double) (this.minLookaheadTicks + 1));
        curve.targetCenterYaw = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(targetYawRange, 0.5));
        curve.speedScale = 1.0;
        curve.targetYawRange = targetYawRange;
        curve.targetPitchRange = targetPitchRange;
        curve.durationTicks = this.minLookaheadTicks;
        this.activeCurve = curve;
    }

    private void computeOverlapPitchRange(EntityPlayerSP player, EntityLivingBase entity, double currentPitch) {
        ArrayList<Vec3> playerTraj;
        ArrayList<Vec3> targetTraj;
        if (this.trajectoryPredictor.positionHistoryProvider != null) {
            playerTraj = this.trajectoryPredictor.positionHistoryProvider.getPlayerTrajectory(player.ticksExisted);
            targetTraj = this.trajectoryPredictor.positionHistoryProvider.getTargetTrajectory(player.ticksExisted);
        } else {
            playerTraj = AugustusPlayerSimulator.predictPlayerTrajectory(
                5, player, player.posX, player.posY, player.posZ, AugustusPlayerSimulator.MoveInputState.fromPlayer(player)
            );
            targetTraj = EntityMovementPredictor.predictTrajectoryFromServerPos(entity, playerTraj.size());
        }

        playerTraj.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
        targetTraj.add(McGeometryHelper.getInterpolatedPos(entity, 1.0F));
        int count = Math.min(playerTraj.size(), targetTraj.size());
        double[][] ranges = new double[count][];
        ArrayList<Double> candidates = new ArrayList<>(count * 2);

        for (int i = 0; i < count; i++) {
            AxisAlignedBB box = EntityBoundsUtil.getEntityBoundingBoxAt(entity, targetTraj.get(i), false);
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

        this.overlapPitchRange = new double[]{Math.min(bestA, bestB), Math.max(bestA, bestB)};
        this.clampedOverlapPitch = MathHelper.clamp_double(currentPitch, this.overlapPitchRange[0], this.overlapPitchRange[1]);
    }

    public static boolean enforceMinimumYawSpan(Entity entity, double[] yawRange) {
        double[] refRange = HitboxAngleUtil.getYawRange(new Vec3(0.0, 0.0, 0.0), EntityBoundsUtil.getEntityBoundingBoxAt(entity, new Vec3(3.4, 0.0, 0.0), true));
        double minSpan = HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(refRange[0]), MathHelper.wrapAngleTo180_double(refRange[1]));
        if (HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(yawRange[0]), MathHelper.wrapAngleTo180_double(yawRange[1])) < minSpan) {
            double mid = (yawRange[0] + yawRange[1]) / 2.0;
            yawRange[0] = mid - minSpan / 2.0;
            yawRange[1] = mid + minSpan / 2.0;
            return true;
        }
        return false;
    }

    private RotationKinematicState stepKinematicState(RotationKinematicState state, EntityPlayerSP player, EntityLivingBase entity, double bestVecPitch) {
        AnglePredictionSample[] samples = this.predictTargetAngles(
            player, entity, this.minPredictionInaccuracy, this.maxPredictionInaccuracy, this.additionalInaccuracy
        );
        if (samples == null) {
            samples = new AnglePredictionSample[]{
                new AnglePredictionSample(0.0, 0.0, state.getYaw(), state.getYaw(), 0),
                new AnglePredictionSample(0.0, 0.0, state.getYaw(), state.getYaw(), 0)
            };
            if (this.activeCurve == null || this.activeCurve.getProgress() >= 1.0) {
                this.lastPredictionSamples = samples;
                this.activeCurve = new BezierCurve2D();
                this.activeCurve.stationary = true;
            }
        }

        double[] yawRange = HitboxAngleUtil.normalizeYawInterval(samples[0].predictedAngle, samples[1].predictedAngle);
        yawRange[0] -= this.additionalInaccuracy;
        yawRange[1] += this.additionalInaccuracy;
        boolean enforcedMinSpan = enforceMinimumYawSpan(entity, yawRange);

        this.yawOffsetPhase = (float) ((double) this.yawOffsetPhase + this.yawOffsetSpeed);
        this.pitchOffsetPhase = (float) ((double) this.pitchOffsetPhase + this.pitchOffsetSpeed);

        if (this.activeCurve != null && !(this.activeCurve.getProgress() >= 1.0) && !(this.random.nextDouble() < 0.01)) {
            this.activeCurve.advanceProgress(1.0 / (double) (this.minLookaheadTicks + 1));
        } else {
            this.lastPredictionSamples = samples;
            double avgSlope = (this.lastPredictionSamples[0].angularSlope + this.lastPredictionSamples[1].angularSlope) / 2.0;
            double dir = avgSlope == 0.0 ? (this.random.nextBoolean() ? -1.0 : 1.0) : avgSlope;
            int sign = avgSlope < 0.0 ? -1 : (avgSlope > 0.0 ? 1 : 0);
            if (this.ticksSinceDirectionChange == -1 || ((sign != this.lastVelocitySign || avgSlope == 0.0) && this.ticksSinceDirectionChange > 20)) {
                this.storedVelocityDirection = dir;
                this.ticksSinceDirectionChange = 0;
            }
            this.lastVelocitySign = sign;
            this.buildBezierCurve(state, player, entity, avgSlope, yawRange, this.overlapPitchRange, bestVecPitch, enforcedMinSpan);
        }

        this.ticksSinceDirectionChange++;
        double slope = (this.lastPredictionSamples[0].angularSlope + this.lastPredictionSamples[1].angularSlope) / 2.0;
        RotationKinematicState next = this.curveStepper.step(state, this.activeCurve, slope);
        next.setTargetYawBounds(yawRange);
        return next;
    }

    private void trySuperCorrection(EntityPlayerSP player, EntityLivingBase entity) {
        Vec3 predPlayer = this.trajectoryPredictor.predictPlayerPosition(player, this.reactionTick, player.ticksExisted);
        Vec3 predTarget = this.trajectoryPredictor.predictTargetPosition(entity, this.reactionTick, player.ticksExisted);
        Vec3 curPlayer = McGeometryHelper.getInterpolatedPos(player, 1.0F);
        Vec3 curTarget = McGeometryHelper.getInterpolatedPos(entity, 1.0F);
        Vec3 predRel = predTarget.subtract(predPlayer);
        Vec3 curRel = curTarget.subtract(curPlayer);
        double predAng = MathHelper.wrapAngleTo180_double(Math.atan2(predRel.zCoord, predRel.xCoord) / Math.PI * 180.0);
        double curAng = MathHelper.wrapAngleTo180_double(Math.atan2(curRel.zCoord, curRel.xCoord) / Math.PI * 180.0);
        if (McGeometryHelper.horizontalLength(predRel.subtract(curRel)) < 0.2
            && HitboxAngleUtil.getShortestAngularDistance(predAng, curAng) < 2.0) {
            this.reactionTick = Math.max(player.ticksExisted - this.superCorrectionDelay, 0);
        }
    }

    public void overrideTargetPitch(double pitch) {
        this.forcedTargetPitch = pitch;
        this.activeCurve = null;
    }

    public void reset() {
        this.kinematicState = null;
        this.activeCurve = null;
        this.lastTarget = null;
        this.smoothedAimOffset = null;
        this.forcedTargetPitch = Double.NaN;
    }
}
