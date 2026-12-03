package myau.util.rotation.augustus;

import java.util.ArrayList;
import java.util.Collections;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.math.SimplexNoise;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import myau.util.rotation.augustus.simulation.AugustusPlayerSimulator;
import myau.util.rotation.augustus.simulation.EntityMotionSnapshot;
import myau.util.rotation.augustus.simulation.EntityMovementPredictor;
import myau.util.rotation.augustus.simulation.PlayerTickSnapshot;
import myau.util.rotation.augustus.simulation.PositionHistoryProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class TargetTrajectoryPredictor {
    private static final Minecraft mc = Minecraft.getMinecraft();
    public float inaccuracyNoiseStep = 0.0F;
    public float inaccuracyNoisePhase = 0.0F;
    public PositionHistoryProvider positionHistoryProvider;

    public AnglePredictionSample clampAndScalePrediction(AnglePredictionSample[] samples, double targetBound, double scale) {
        double[] interval = HitboxAngleUtil.normalizeYawInterval(samples[0].predictedAngle, samples[1].predictedAngle);
        double t = MathHelper.clamp_double(HitboxAngleUtil.getNormalizedYawPosition(interval[0], interval[1], targetBound), 0.0, 1.0);
        if (Double.isNaN(t)) {
            t = 0.0;
        }

        double clampedAngle = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(interval, t));
        AnglePredictionSample chosen = samples[t < 0.5 ? 0 : 1];
        double slope = chosen.predictionTicks == 0
            ? 0.0
            : (EntityBoundsUtil.getShortestSignedAngleDelta(chosen.baseAngle, clampedAngle) - chosen.angularIntercept) / (double) chosen.predictionTicks;
        slope *= scale;
        double scaledAngle = MathHelper.wrapAngleTo180_double(chosen.baseAngle + slope * (double) chosen.predictionTicks + chosen.angularIntercept);
        return new AnglePredictionSample(slope, chosen.angularIntercept, scaledAngle, chosen.baseAngle, chosen.predictionTicks);
    }

    public AnglePredictionSample[] predictYawBounds(
        EntityPlayerSP player,
        EntityLivingBase entity,
        int reactionTick,
        int targetTick,
        int attentionWindow,
        double minInaccuracy,
        double maxInaccuracy,
        double padding
    ) {
        AnglePredictionSample[] minSamples = AngleTrendRegressor.predictAngleBounds(this, player, entity, reactionTick, targetTick, attentionWindow, padding, 0);
        AnglePredictionSample[] maxSamples = AngleTrendRegressor.predictAngleBounds(this, player, entity, reactionTick, targetTick, attentionWindow, padding, 1);
        if (minSamples == null || maxSamples == null) {
            return null;
        }
        AxisAlignedBB futureBox = EntityBoundsUtil.getEntityBoundingBoxAt(entity, this.predictTargetPosition(entity, reactionTick, targetTick), true);
        double[] expandedYawRange = HitboxAngleUtil.getExpandedYawRange(this.predictPlayerPosition(player, reactionTick, targetTick), futureBox, padding, Double.NaN);
        expandedYawRange[0] = MathHelper.wrapAngleTo180_double(expandedYawRange[0]);
        expandedYawRange[1] = MathHelper.wrapAngleTo180_double(expandedYawRange[1]);

        this.inaccuracyNoisePhase += this.inaccuracyNoiseStep;
        if (this.inaccuracyNoisePhase > 1000.0F) {
            this.inaccuracyNoisePhase -= 1000.0F;
        }

        double scale = 1.0 + MathStatisticsUtil.lerp(minInaccuracy, maxInaccuracy, (double) Math.abs(SimplexNoise.noise(this.inaccuracyNoisePhase, 0.0F)));
        AnglePredictionSample minOut = this.clampAndScalePrediction(minSamples, expandedYawRange[0], scale);
        AnglePredictionSample maxOut = this.clampAndScalePrediction(maxSamples, expandedYawRange[1], scale);
        return new AnglePredictionSample[]{minOut, maxOut};
    }

    public Vec3 predictTargetPosition(EntityLivingBase entity, int reactionTick, int targetTick) {
        if (this.positionHistoryProvider != null) {
            return this.positionHistoryProvider.getTargetPositionAtTick(reactionTick, targetTick);
        }
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        BoundedHistoryList<Vec3> posHist = data.positionHistory;
        BoundedHistoryList<EntityMotionSnapshot> motionHist = data.motionSnapshotHistory;
        if (posHist.isEmpty() || motionHist.isEmpty() || mc.thePlayer == null) {
            return McGeometryHelper.getInterpolatedPos(entity, 1.0F);
        }
        int playerTick = mc.thePlayer.ticksExisted;
        if (playerTick - targetTick > posHist.size() - 1) {
            return posHist.get(0);
        }
        if (reactionTick < targetTick && reactionTick >= 0) {
            int offset = Math.max(0, playerTick - reactionTick);
            int forwardTicks = targetTick - reactionTick;
            EntityMotionSnapshot snap = offset > motionHist.size() - 1 ? motionHist.get(0) : motionHist.getFromEnd(offset);
            return EntityMovementPredictor.predictPositionFromSnapshot(entity, snap, forwardTicks);
        }
        int offset = MathHelper.clamp_int(playerTick - targetTick, 0, posHist.size() - 1);
        return posHist.getFromEnd(offset);
    }

    public Vec3 predictPlayerPosition(EntityPlayerSP player, int reactionTick, int targetTick) {
        return this.predictPlayerPositionAtTick(player, reactionTick, player.ticksExisted, targetTick);
    }

    public Vec3 predictPlayerPositionAtTick(EntityPlayerSP player, int reactionTick, int currentTick, int targetTick) {
        if (this.positionHistoryProvider != null) {
            return this.positionHistoryProvider.getPlayerPositionAtTick(reactionTick, currentTick, targetTick);
        }
        BoundedHistoryList<PlayerTickSnapshot> snaps = AugustusEntityTracker.getOrCreate(player).playerTickSnapshots;
        if (snaps.isEmpty()) {
            return McGeometryHelper.getInterpolatedPos(player, 1.0F);
        }
        if (player.ticksExisted - targetTick > snaps.size() - 1) {
            return snaps.get(0).position;
        }
        if (reactionTick >= targetTick) {
            int offset = MathHelper.clamp_int(player.ticksExisted - targetTick, 0, snaps.size() - 1);
            return snaps.getFromEnd(offset).position;
        }
        int reactionOffset = player.ticksExisted - reactionTick;
        int simTicks = targetTick - reactionTick;
        if (reactionOffset < 0 || snaps.size() <= reactionOffset) {
            return McGeometryHelper.getInterpolatedPos(player, 1.0F);
        }
        ArrayList<PlayerTickSnapshot> list = new ArrayList<>();
        int maxIdx = Math.min(currentTick - reactionTick, snaps.size() - 1);
        for (int i = 0; i <= maxIdx; i++) {
            list.add(snaps.getFromEnd(i));
        }
        Collections.reverse(list);
        double[] pos = AugustusPlayerSimulator.simulatePlayerSnapshotsFinal(player, list, Math.max(0, simTicks - 1), false);
        return new Vec3(pos[0], pos[1], pos[2]);
    }

    public Vec3 getPredictedEntityPosition(EntityLivingBase entity, int reactionTick, int targetTick) {
        if (entity == mc.thePlayer) {
            return this.predictPlayerPosition(mc.thePlayer, reactionTick, targetTick);
        }
        return this.predictTargetPosition(entity, reactionTick, targetTick);
    }
}
