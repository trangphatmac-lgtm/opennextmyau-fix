package myau.util.rotation.augustus.unoise3;

import java.util.ArrayList;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.util.rotation.augustus.AugustusRotationEngine;
import myau.util.rotation.augustus.EntityBoundsUtil;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.DoubleSampleWindow;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import myau.util.rotation.augustus.simulation.PlayerTickSnapshot;
import myau.util.rotation.augustus.simulation.TrajectoryPredictionUtil;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class UNoise3MovementFilter {
    private final FloatProperty minInaccuracyForFilter;
    private final FloatProperty minInaccuracyMoment;
    private final IntProperty filterTimeOffset;
    private final IntProperty targetMovementConstantOffset;
    private final IntProperty playerMovementConstantOffset;

    public final DoubleSampleWindow inaccuracyWindow = new DoubleSampleWindow(10);
    public EntityPlayerSP player;
    public int targetTickOffset = 0;
    public int playerTickOffset = 0;

    public UNoise3MovementFilter(UNoise3SettingContext ctx) {
        PropertyCollector collector = ctx.getCollector();
        this.minInaccuracyForFilter = collector.addFloat(ctx.key("filter-min-inaccuracy"), 20.0F, 10.0F, 30.0F, ctx.getVisibility());
        this.minInaccuracyMoment = collector.addFloat(ctx.key("filter-min-inaccuracy-moment"), 20.0F, 10.0F, 30.0F, ctx.getVisibility());
        this.filterTimeOffset = collector.addInt(ctx.key("filter-time-offset"), 1, -2, 2, ctx.getVisibility());
        this.targetMovementConstantOffset = collector.addInt(ctx.key("target-movement-constant"), 0, -3, 3, ctx.getVisibility());
        this.playerMovementConstantOffset = collector.addInt(ctx.key("player-movement-constant"), 0, -3, 3, ctx.getVisibility());
    }

    public UNoise3PredictionEntry[] predictPitchEntries(
        EntityPlayerSP player,
        EntityLivingBase entity,
        int baseTick,
        int inputKnowledgeTick,
        int inputOffset,
        int targetTick
    ) {
        ArrayList<Vec3> targetPositions = this.predictEntityPositions(entity, baseTick, targetTick + this.targetTickOffset);
        ArrayList<Vec3> playerPositions = TrajectoryPredictionUtil.predictPlayerPositions(
            player, baseTick, inputKnowledgeTick, inputOffset, targetTick + this.playerTickOffset
        );
        boolean filtered = false;
        double minDist = 1.0;
        Vec3 bestTargetPos = TrajectoryPredictionUtil.getClampedPosition(targetPositions, 0);
        Vec3 bestPlayerPos = TrajectoryPredictionUtil.getClampedPosition(playerPositions, 0);
        int lastIdx = 0;

        int maxCount = Math.max(targetPositions.size(), playerPositions.size());
        for (int i = 0; i < maxCount; lastIdx = i++) {
            Vec3 tp = TrajectoryPredictionUtil.getClampedPosition(targetPositions, i);
            Vec3 pp = TrajectoryPredictionUtil.getClampedPosition(playerPositions, i);
            if (McGeometryHelper.length(tp.subtract(pp)) < minDist) {
                filtered = true;
                break;
            }
            bestTargetPos = tp;
            bestPlayerPos = pp;
        }

        boolean tooClose = McGeometryHelper.length(bestTargetPos.subtract(bestPlayerPos)) < minDist;
        Vec3 prevTargetPos = TrajectoryPredictionUtil.getClampedPosition(targetPositions, lastIdx - 1);
        Vec3 prevPlayerPos = TrajectoryPredictionUtil.getClampedPosition(playerPositions, lastIdx - 1);
        double[] pitchRange = HitboxAngleUtil.getPitchRange(bestPlayerPos, EntityBoundsUtil.getEntityBoundingBoxAt(entity, bestTargetPos, false));
        double[] prevPitchRange = HitboxAngleUtil.getPitchRange(prevPlayerPos, EntityBoundsUtil.getEntityBoundingBoxAt(entity, prevTargetPos, false));

        double minPitch = pitchRange[0];
        double maxPitch = pitchRange[1];
        double velMin = filtered ? 0.0 : EntityBoundsUtil.getShortestSignedAngleDelta(MathHelper.wrapAngleTo180_double(prevPitchRange[0]), minPitch);
        double velMax = filtered ? 0.0 : EntityBoundsUtil.getShortestSignedAngleDelta(MathHelper.wrapAngleTo180_double(prevPitchRange[1]), maxPitch);

        UNoise3PredictionEntry e1 = new UNoise3PredictionEntry(bestPlayerPos, bestTargetPos, velMin, 0.0, minPitch, prevPitchRange[0], 1);
        UNoise3PredictionEntry e2 = new UNoise3PredictionEntry(bestPlayerPos, bestTargetPos, velMax, 0.0, maxPitch, prevPitchRange[1], 1);
        e1.filtered = e2.filtered = filtered;
        e1.tooClose = e2.tooClose = tooClose;
        return new UNoise3PredictionEntry[]{e1, e2};
    }

    public ArrayList<Vec3> predictPlayerPositions(EntityPlayerSP player, int baseTick, int targetTick) {
        return TrajectoryPredictionUtil.predictPlayerPositions(player, baseTick, player.ticksExisted, 0, targetTick);
    }

    public double predictMinDistance(EntityPlayerSP player, EntityLivingBase entity, int ticksAhead) {
        ArrayList<Vec3> playerPos = this.predictEntityPositions(player, player.ticksExisted, player.ticksExisted + ticksAhead);
        ArrayList<Vec3> targetPos = this.predictEntityPositions(entity, player.ticksExisted, player.ticksExisted + ticksAhead);
        int count = Math.max(playerPos.size(), targetPos.size());
        double minDist = Double.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            Vec3 pp = TrajectoryPredictionUtil.getClampedPosition(playerPos, i);
            AxisAlignedBB box = EntityBoundsUtil.getEntityBoundingBoxAt(entity, TrajectoryPredictionUtil.getClampedPosition(targetPos, i), true);
            Vec3 clamped = AugustusRotationEngine.clampPointToBox(pp.addVector(0.0, (double) player.getEyeHeight(), 0.0), box);
            minDist = Math.min(minDist, McGeometryHelper.length(clamped.subtract(pp)));
        }
        return minDist;
    }

    public Vec3 getHistoricalPlayerPos(EntityPlayerSP player, int tick) {
        BoundedHistoryList<PlayerTickSnapshot> snaps = AugustusEntityTracker.getOrCreate(player).playerTickSnapshots;
        if (snaps.isEmpty()) {
            return McGeometryHelper.getInterpolatedPos(player, 1.0F);
        }
        int idx = MathHelper.clamp_int(player.ticksExisted - tick, 0, snaps.size() - 1);
        return snaps.getFromEnd(idx).position;
    }

    public Vec3 getHistoricalTargetPos(EntityLivingBase entity, int tick) {
        BoundedHistoryList<Vec3> hist = AugustusEntityTracker.getOrCreate(entity).positionHistory;
        if (hist.isEmpty()) {
            return McGeometryHelper.getInterpolatedPos(entity, 1.0F);
        }
        int playerTick = this.player != null ? this.player.ticksExisted : entity.ticksExisted;
        int idx = MathHelper.clamp_int(playerTick - tick, 0, hist.size() - 1);
        return hist.getFromEnd(idx);
    }

    public ArrayList<Vec3> predictEntityPositions(EntityLivingBase entity, int baseTick, int targetTick) {
        if (entity instanceof EntityPlayerSP) {
            return this.predictPlayerPositions((EntityPlayerSP) entity, baseTick, targetTick);
        }
        return TrajectoryPredictionUtil.predictTargetPositions(this.player, entity, baseTick, targetTick);
    }

    public UNoise3PredictionEntry[] predictYawEntries(
        EntityPlayerSP player,
        EntityLivingBase entity,
        int baseTick,
        int inputKnowledgeTick,
        int inputOffset,
        int targetTick
    ) {
        int tgtConst = this.targetMovementConstantOffset.getValue();
        int plrConst = this.playerMovementConstantOffset.getValue();

        ArrayList<Vec3> targetPositions = this.predictEntityPositions(entity, baseTick, targetTick + this.targetTickOffset + tgtConst);
        ArrayList<Vec3> playerPositions = TrajectoryPredictionUtil.predictPlayerPositions(
            player, baseTick, inputKnowledgeTick, inputOffset, targetTick + this.playerTickOffset + plrConst
        );

        double predMidYaw = MathHelper.wrapAngleTo180_double(
            HitboxAngleUtil.lerpRange(
                HitboxAngleUtil.getYawRange(
                    TrajectoryPredictionUtil.getClampedPosition(playerPositions, playerPositions.size() - 1),
                    EntityBoundsUtil.getEntityBoundingBoxAt(entity, TrajectoryPredictionUtil.getClampedPosition(targetPositions, targetPositions.size() - 1), false)
                ),
                0.5
            )
        );
        double curMidYaw = MathHelper.wrapAngleTo180_double(
            HitboxAngleUtil.lerpRange(
                HitboxAngleUtil.getYawRange(
                    player.getPositionEyes(1.0F),
                    EntityBoundsUtil.getEntityBoundingBoxAt(entity, McGeometryHelper.getInterpolatedPos(entity, 1.0F), false)
                ),
                0.5
            )
        );
        double diff = HitboxAngleUtil.getShortestAngularDistance(predMidYaw, curMidYaw);
        boolean filtered = false;
        if (diff > (double) this.minInaccuracyForFilter.getValue()) {
            for (int t = baseTick; t <= targetTick; t++) {
                Vec3 pp = TrajectoryPredictionUtil.getClampedPosition(playerPositions, t - baseTick);
                Vec3 tp = TrajectoryPredictionUtil.getClampedPosition(targetPositions, t - baseTick);
                Vec3 histP = this.getHistoricalPlayerPos(player, t + 1);
                Vec3 histT = this.getHistoricalTargetPos(entity, t + 1);
                Vec2d predDir = new Vec2d(pp.xCoord, pp.zCoord).subtract(new Vec2d(tp.xCoord, tp.zCoord));
                Vec2d histDir = new Vec2d(histP.xCoord, histP.zCoord).subtract(new Vec2d(histT.xCoord, histT.zCoord));
                if (predDir.angleDegrees(histDir) > (double) this.minInaccuracyMoment.getValue()) {
                    filtered = true;
                    targetTick = Math.min(t + this.filterTimeOffset.getValue(), targetTick);
                }
            }
        }

        ArrayList<Vec3> prevTargetPositions = this.predictEntityPositions(entity, baseTick, targetTick + this.targetTickOffset + tgtConst - 1);
        ArrayList<Vec3> prevPlayerPositions = TrajectoryPredictionUtil.predictPlayerPositions(
            player, baseTick, inputKnowledgeTick, inputOffset, targetTick + this.playerTickOffset + plrConst - 1
        );
        targetPositions = this.predictEntityPositions(entity, baseTick, targetTick + this.targetTickOffset + tgtConst);
        playerPositions = TrajectoryPredictionUtil.predictPlayerPositions(
            player, baseTick, inputKnowledgeTick, inputOffset, targetTick + this.playerTickOffset + plrConst
        );

        double minDist = 1.0;
        Vec3 bestTargetPos = TrajectoryPredictionUtil.getClampedPosition(targetPositions, 0);
        Vec3 bestPlayerPos = TrajectoryPredictionUtil.getClampedPosition(playerPositions, 0);
        int lastIdx = 0;
        double closestHoriz = Double.POSITIVE_INFINITY;

        int maxCount = Math.max(targetPositions.size(), playerPositions.size());
        for (int j = 0; j < maxCount; lastIdx = j++) {
            Vec3 tp = TrajectoryPredictionUtil.getClampedPosition(targetPositions, j);
            Vec3 pp = TrajectoryPredictionUtil.getClampedPosition(playerPositions, j);
            double horiz = McGeometryHelper.horizontalLength(tp.subtract(pp));
            if (horiz < minDist) {
                filtered = true;
                break;
            }
            closestHoriz = Math.min(closestHoriz, horiz);
            bestTargetPos = tp;
            bestPlayerPos = pp;
        }

        boolean tooClose = closestHoriz < minDist;
        Vec3 prevTargetPos = TrajectoryPredictionUtil.getClampedPosition(prevTargetPositions, lastIdx - 1);
        Vec3 prevPlayerPos = TrajectoryPredictionUtil.getClampedPosition(prevPlayerPositions, lastIdx - 1);
        double[] yawRange = HitboxAngleUtil.getYawRange(bestPlayerPos, EntityBoundsUtil.getEntityBoundingBoxAt(entity, bestTargetPos, false));
        double[] prevYawRange = HitboxAngleUtil.getYawRange(prevPlayerPos, EntityBoundsUtil.getEntityBoundingBoxAt(entity, prevTargetPos, false));

        double minYaw = MathHelper.wrapAngleTo180_double(yawRange[0]);
        double maxYaw = MathHelper.wrapAngleTo180_double(yawRange[1]);
        double prevMinYaw = MathHelper.wrapAngleTo180_double(prevYawRange[0]);
        double prevMaxYaw = MathHelper.wrapAngleTo180_double(prevYawRange[1]);
        double velMin = filtered ? 0.0 : EntityBoundsUtil.getShortestSignedAngleDelta(prevMinYaw, minYaw);
        double velMax = filtered ? 0.0 : EntityBoundsUtil.getShortestSignedAngleDelta(prevMaxYaw, maxYaw);

        UNoise3PredictionEntry e1 = new UNoise3PredictionEntry(bestPlayerPos, bestTargetPos, velMin, 0.0, minYaw, prevMinYaw, 1);
        UNoise3PredictionEntry e2 = new UNoise3PredictionEntry(bestPlayerPos, bestTargetPos, velMax, 0.0, maxYaw, prevMaxYaw, 1);
        e1.filtered = e2.filtered = filtered;
        e1.tooClose = e2.tooClose = tooClose;
        return new UNoise3PredictionEntry[]{e1, e2};
    }
}
