package myau.util.rotation.augustus.unoise3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.util.rotation.augustus.AugustusGcdUtil;
import myau.util.rotation.augustus.AugustusRotationEngine;
import myau.util.rotation.augustus.EntityBoundsUtil;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.RayTraceUtil;
import myau.util.rotation.augustus.Rotation;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.math.TuplePair;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.settings.VarianceNoiseConfig;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import myau.util.rotation.augustus.simulation.AugustusPlayerSimulator;
import myau.util.rotation.augustus.simulation.EntityMotionSnapshot;
import myau.util.rotation.augustus.simulation.EntityMovementPredictor;
import myau.util.rotation.augustus.simulation.TrajectoryPredictionUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class UNoise3PointSelector {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private final ArrayList<UNoise3AimMode> horizontalAimModes = new ArrayList<>();
    private final ArrayList<UNoise3AimMode> horizontalPredictedAimModes = new ArrayList<>();
    private final ArrayList<UNoise3AimMode> verticalAimModes = new ArrayList<>();
    private final ArrayList<UNoise3AimMode> verticalPredictedAimModes = new ArrayList<>();
    private final ArrayList<UNoise3AimMode> allAimModes = new ArrayList<>();

    private final VarianceNoiseConfig horizontalOffset;
    private final VarianceNoiseConfig verticalOffset;

    private final BooleanProperty constantHorizontalBB;
    private final FloatProperty constantHorizontalBBSize;
    private final BooleanProperty constantHBBOutOfReach;
    private final FloatProperty constantHBBOutOfReachSize;

    private final BooleanProperty constantVerticalBB;
    private final FloatProperty constantVerticalBBSize;
    private final BooleanProperty constantVBBOutOfReach;
    private final FloatProperty constantVBBOutOfReachSize;

    private final FloatProperty horizontalFastThreshold;
    private final FloatProperty verticalFastThreshold;

    private final UNoise3RandomForceTicker randomForceTicker = new UNoise3RandomForceTicker();
    private final RotationSilenceController globalSilenceController;
    private final RotationSilenceController horizontalSilenceController;
    private final RotationSilenceController horizontalPredSilenceController;
    private final RotationSilenceController verticalSilenceController;
    private final RotationSilenceController verticalPredSilenceController;

    private final RandomizedRangeConfig futureDelaySetting;
    private final RandomizedRangeConfig futureIntervalDelaySetting;
    private final RandomizedRangeConfig noobDelaySetting;

    private final TickDelayedPointCache<Double> noobPitchCache;
    private final TickDelayedPointCache<Double> futurePitchCache;
    private final TickDelayedPointCache<double[]> futurePitchBoundsCache;

    private final BooleanSupplier smartAimSupplier;
    private final Supplier<String> mouseSensModeSupplier;
    private final double[][] emptyBoundsPair = new double[2][];

    private boolean firstTickOnTarget = false;
    private double latestClampedNoobPitch = 0.0;
    public double lastOutputYaw = 0.0;
    public double lastOutputPitch = 0.0;
    public double unsilencedYaw = 0.0;
    public double unsilencedPredYaw = 0.0;
    public double unsilencedPitch = 0.0;
    public double unsilencedPredPitch = 0.0;
    public EntityPlayerSP player;

    public UNoise3PointSelector(
        PropertyCollector collector,
        BooleanSupplier corePredVis,
        BooleanSupplier horizVis,
        BooleanSupplier horizPredVis,
        BooleanSupplier vertVis,
        BooleanSupplier vertPredVis,
        BooleanSupplier smartAimSupplier,
        Supplier<String> mouseSensModeSupplier
    ) {
        this.smartAimSupplier = smartAimSupplier != null ? smartAimSupplier : () -> false;
        this.mouseSensModeSupplier = mouseSensModeSupplier != null ? mouseSensModeSupplier : () -> "Advanced";

        // Horizontal (9 modes)
        UNoise3SettingContext hCtx = new UNoise3SettingContext(collector, "noise3-horizontal", horizVis, this);
        this.horizontalAimModes.add(new UNoise3BestVecAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3MidAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3NearestVecAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3NearestToAimGoalMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3PointAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3NoiseAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3EsoundAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3CircleAimMode(hCtx, false));
        this.horizontalAimModes.add(new UNoise3RandomPointAimMode(hCtx, this.randomForceTicker, false));

        this.horizontalOffset = new VarianceNoiseConfig(collector, "noise3-horizontal-offset", false, horizVis)
            .withStrength(0.0F, 0.0F, 20.0F);
        this.horizontalOffset.addDefaultLayer();

        this.constantHorizontalBB = collector.addBoolean("noise3-horizontal-constant-bounding-box", false, horizVis);
        this.constantHorizontalBBSize = collector.addFloat("noise3-horizontal-constant-bounding-box-size", 20.0F, 1.0F, 50.0F, PropertyCollector.and(horizVis, this.constantHorizontalBB::getValue));
        this.constantHBBOutOfReach = collector.addBoolean("noise3-horizontal-constant-bounding-box-out-of-reach", true, horizVis);
        this.constantHBBOutOfReachSize = collector.addFloat("noise3-horizontal-constant-bounding-box-out-of-reach-size", 20.0F, 1.0F, 50.0F, PropertyCollector.and(horizVis, this.constantHBBOutOfReach::getValue));
        this.horizontalSilenceController = new RotationSilenceController(hCtx, false);

        // Horizontal Predicted (8 modes)
        UNoise3SettingContext hpCtx = new UNoise3SettingContext(collector, "noise3-horizontal-predicted", horizPredVis, this);
        this.horizontalPredictedAimModes.add(new UNoise3BestVecAimMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3MidAimMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3NearestVecAimMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3NearestToAimGoalMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3PointAimMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3NoiseAimMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3CircleAimMode(hpCtx, false));
        this.horizontalPredictedAimModes.add(new UNoise3RandomPointAimMode(hpCtx, this.randomForceTicker, false));
        this.horizontalPredSilenceController = new RotationSilenceController(hpCtx, false);

        // Vertical (12 modes)
        UNoise3SettingContext vCtx = new UNoise3SettingContext(collector, "noise3-vertical", vertVis, this);
        this.verticalAimModes.add(new UNoise3BestVecAimMode(vCtx, true));
        this.verticalAimModes.add(new UNoise3MidAimMode(vCtx, true));
        this.verticalAimModes.add(new UNoise3NearestVecAimMode(vCtx, true));
        this.verticalAimModes.add(new UNoise3NearestToAimGoalMode(vCtx, true));
        this.verticalAimModes.add(new UNoise3NoiseAimMode(vCtx, true));
        UNoise3FutureAimMode futureMode = new UNoise3FutureAimMode(vCtx);
        this.verticalAimModes.add(futureMode);
        UNoise3FutureIntervalAimMode futureIntMode = new UNoise3FutureIntervalAimMode(vCtx);
        this.verticalAimModes.add(futureIntMode);
        UNoise3NoobAimMode noobMode = new UNoise3NoobAimMode(vCtx);
        this.verticalAimModes.add(noobMode);
        this.verticalAimModes.add(new UNoise3EsoundAimMode(vCtx, true));
        this.verticalAimModes.add(new UNoise3CircleAimMode(vCtx, true));
        this.verticalAimModes.add(new UNoise3RandomPointAimMode(vCtx, this.randomForceTicker, true));
        this.verticalAimModes.add(new UNoise3RangeBasedAimMode(vCtx));

        this.futureDelaySetting = futureMode.getFutureDelay();
        this.futureIntervalDelaySetting = futureIntMode.getFutureIntervalDelay();
        this.noobDelaySetting = noobMode.getDelay();

        this.verticalOffset = new VarianceNoiseConfig(collector, "noise3-vertical-offset", false, vertVis)
            .withStrength(0.0F, 0.0F, 20.0F);
        this.verticalOffset.addDefaultLayer();
        this.verticalSilenceController = new RotationSilenceController(vCtx, false);

        this.constantVerticalBB = collector.addBoolean("noise3-vertical-constant-bounding-box", false, vertVis);
        this.constantVerticalBBSize = collector.addFloat("noise3-vertical-constant-bounding-box-size", 20.0F, 1.0F, 50.0F, PropertyCollector.and(vertVis, this.constantVerticalBB::getValue));
        this.constantVBBOutOfReach = collector.addBoolean("noise3-vertical-constant-bounding-box-out-of-reach", true, vertVis);
        this.constantVBBOutOfReachSize = collector.addFloat("noise3-vertical-constant-bounding-box-out-of-reach-size", 20.0F, 1.0F, 50.0F, PropertyCollector.and(vertVis, this.constantVBBOutOfReach::getValue));

        // Vertical Predicted (8 modes)
        UNoise3SettingContext vpCtx = new UNoise3SettingContext(collector, "noise3-vertical-predicted", vertPredVis, this);
        this.verticalPredictedAimModes.add(new UNoise3BestVecAimMode(vpCtx, true));
        this.verticalPredictedAimModes.add(new UNoise3MidAimMode(vpCtx, true));
        this.verticalPredictedAimModes.add(new UNoise3NearestVecAimMode(vpCtx, true));
        this.verticalPredictedAimModes.add(new UNoise3NearestToAimGoalMode(vpCtx, true));
        this.verticalPredictedAimModes.add(new UNoise3NoiseAimMode(vpCtx, true));
        this.verticalPredictedAimModes.add(new UNoise3CircleAimMode(vpCtx, true));
        this.verticalPredictedAimModes.add(new UNoise3RandomPointAimMode(vpCtx, this.randomForceTicker, true));
        this.verticalPredictedAimModes.add(new UNoise3RangeBasedAimMode(vpCtx));
        this.verticalPredSilenceController = new RotationSilenceController(vpCtx, false);

        // Global Point Selector settings
        this.horizontalFastThreshold = collector.addFloat("noise3-horizontal-fast-threshold", 2.0F, 0.0F, 360.0F, corePredVis);
        this.verticalFastThreshold = collector.addFloat("noise3-vertical-fast-threshold", 3.0F, 0.0F, 180.0F, corePredVis);
        UNoise3SettingContext globalTickerCtx = new UNoise3SettingContext(collector, "noise3-global-random-ticker", corePredVis, this);
        this.randomForceTicker.initSettings(globalTickerCtx, () -> true);
        UNoise3SettingContext globalSilCtx = new UNoise3SettingContext(collector, "noise3-global", corePredVis, this);
        this.globalSilenceController = new RotationSilenceController(globalSilCtx, true);

        for (UNoise3AimMode mode : this.verticalAimModes) {
            mode.setVertical(true);
        }
        for (UNoise3AimMode mode : this.verticalPredictedAimModes) {
            mode.setVertical(true);
        }

        this.allAimModes.addAll(this.horizontalAimModes);
        this.allAimModes.addAll(this.horizontalPredictedAimModes);
        this.allAimModes.addAll(this.verticalAimModes);
        this.allAimModes.addAll(this.verticalPredictedAimModes);

        this.noobPitchCache = new TickDelayedPointCache<>(() -> this.noobDelaySetting.nextValue(true));
        this.futurePitchCache = new TickDelayedPointCache<>(() -> this.futureDelaySetting.nextValue(true));
        this.futurePitchBoundsCache = new TickDelayedPointCache<>(() -> this.futureIntervalDelaySetting.nextValue(true));
    }

    public int getTotalAimModeCount() {
        return this.allAimModes.size();
    }

    public void resetState(double yaw, double pitch) {
        this.lastOutputYaw = this.unsilencedYaw = this.unsilencedPredYaw = yaw;
        this.lastOutputPitch = this.unsilencedPitch = this.unsilencedPredPitch = pitch;
        this.noobPitchCache.resetDelay();
        this.futurePitchBoundsCache.resetDelay();
        this.futurePitchCache.resetDelay();
        this.globalSilenceController.reset();
        this.horizontalSilenceController.reset();
        this.verticalSilenceController.reset();
        this.horizontalPredSilenceController.reset();
        this.verticalPredSilenceController.reset();
        this.firstTickOnTarget = true;
        UNoise3CircleAimMode.randomizeAllPhases();
    }

    private static boolean isAngleWithinBounds(double[] bounds, double angle, boolean vertical) {
        double norm = vertical
            ? HitboxAngleUtil.inverseLerpRange(bounds, angle)
            : HitboxAngleUtil.getNormalizedYawPosition(bounds[0], bounds[1], angle);
        return norm >= 0.0 && norm <= 1.0;
    }

    public static double computeWeightedAngleAverage(ArrayList<Vec2d> list, boolean wrapYaw) {
        return computeWeightedAngleAverage(list, new ArrayList<>(), wrapYaw);
    }

    public static double computeWeightedAngleAverage(ArrayList<Vec2d> list1, ArrayList<Vec2d> list2, boolean wrapYaw) {
        double sum = 0.0;
        double totalWeight = 0.0;
        double prevAngle = Double.NaN;
        ArrayList<Vec2d> combined = new ArrayList<>(list1.size() + list2.size());
        combined.addAll(list1);
        combined.addAll(list2);

        for (Vec2d entry : combined) {
            double ang = entry.x;
            if (wrapYaw && Double.isFinite(prevAngle)) {
                double diff = ang - prevAngle;
                while (diff > 180.0 || diff < -180.0) {
                    if (diff > 180.0) {
                        ang -= 360.0;
                    } else {
                        ang += 360.0;
                    }
                    diff = ang - prevAngle;
                }
            }
            sum += ang * entry.y;
            totalWeight += entry.y;
            prevAngle = ang;
        }
        return totalWeight == 0.0 ? 0.0 : sum / totalWeight;
    }

    private double[] computeOptimalFuturePitchRange(
        ArrayList<Vec3> playerTraj,
        ArrayList<Vec3> targetTraj,
        Entity entity,
        double eyeHeight,
        double refPitch
    ) {
        int count = Math.min(playerTraj.size(), targetTraj.size());
        double[][] ranges = new double[count][];
        ArrayList<Double> candidates = new ArrayList<>(count * 2);

        for (int i = 0; i < count; i++) {
            AxisAlignedBB box = EntityBoundsUtil.getEntityBoundingBoxAt(entity, targetTraj.get(i), true);
            double[] r = HitboxAngleUtil.getPitchRange(playerTraj.get(i).addVector(0.0, eyeHeight, 0.0), box);
            ranges[i] = r;
            candidates.add(r[0]);
            candidates.add(r[1]);
        }

        double bestA = refPitch;
        double bestB = refPitch;
        double bestDist = 0.0;
        int bestHits = -1;
        int bestIdx = 0;

        for (int i = 0; i < candidates.size(); i++) {
            double val = candidates.get(i);
            int hits = 0;
            for (double[] r : ranges) {
                if (val >= r[0] && val <= r[1]) {
                    hits++;
                }
            }
            if (hits > bestHits || (hits == bestHits && Math.abs(refPitch - val) < bestDist)) {
                bestA = val;
                bestDist = Math.abs(refPitch - val);
                bestHits = hits;
                bestIdx = i;
            }
        }

        bestDist = 0.0;
        bestHits = -1;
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
                    if (hits > bestHits || (hits == bestHits && Math.abs(bestA - val) < bestDist)) {
                        bestB = val;
                        bestDist = Math.abs(bestA - val);
                        bestHits = hits;
                        bestIdx = i;
                    }
                }
            }
        }

        return new double[]{bestA, bestB};
    }

    private void updateFuturePitchCaches(EntityPlayerSP player, EntityLivingBase entity, double refPitch, double minPredDist) {
        ArrayList<Vec3> playerTraj = AugustusPlayerSimulator.predictPlayerTrajectory(
            5, player, player.posX, player.posY, player.posZ, AugustusPlayerSimulator.MoveInputState.fromPlayer(player)
        );
        ArrayList<Vec3> targetTraj = TrajectoryPredictionUtil.predictTargetPositions(
            player, entity, player.ticksExisted, player.ticksExisted + playerTraj.size()
        );
        playerTraj.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
        targetTraj.add(McGeometryHelper.getInterpolatedPos(entity, 1.0F));

        double[] rawRange = this.computeOptimalFuturePitchRange(playerTraj, targetTraj, entity, (double) player.getEyeHeight(), refPitch);
        double[] sortedRange = new double[]{Math.min(rawRange[0], rawRange[1]), Math.max(rawRange[0], rawRange[1])};
        double clampedPitch = MathHelper.clamp_double(refPitch, sortedRange[0], sortedRange[1]);

        this.futurePitchBoundsCache.update(sortedRange);
        this.futurePitchCache.update(clampedPitch);
        this.latestClampedNoobPitch = clampedPitch;

        if (minPredDist < 3.1 && player.onGround) {
            ArrayList<Vec3> jumpTraj = AugustusPlayerSimulator.predictPlayerTrajectory(
                playerTraj.size(), player, player.posX, player.posY, player.posZ, 0.25,
                AugustusPlayerSimulator.MoveInputState.fromPlayer(player)
            );
            jumpTraj.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
            ArrayList<Vec3> jumpCopy = new ArrayList<>(jumpTraj);

            List<AxisAlignedBB> colliding = McGeometryHelper.getCollidingBoundingBoxesCapped(
                mc.theWorld, entity, entity.getEntityBoundingBox().addCoord(0.0, -0.11125, 0.0)
            );
            double dy = -0.11125;
            boolean canJump = false;
            for (AxisAlignedBB bb : colliding) {
                dy = bb.calculateYOffset(entity.getEntityBoundingBox(), dy);
                if (dy != entity.posY) {
                    canJump = true;
                    break;
                }
            }

            BoundedHistoryList<EntityMotionSnapshot> motionHist = AugustusEntityTracker.getOrCreate(entity).motionSnapshotHistory;
            if (canJump && !motionHist.isEmpty()) {
                EntityMotionSnapshot latestSnap = motionHist.getFromEnd(0);
                ArrayList<Vec3> targetJump = EntityMovementPredictor.predictTrajectoryFromSnapshot(entity, latestSnap, 5, 0.0, 0.25, 0.0);
                targetTraj.addAll(targetJump);
                targetTraj.add(McGeometryHelper.getInterpolatedPos(entity, 1.0F));
                jumpTraj.addAll(new ArrayList<>(jumpTraj));
                jumpTraj.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
                targetTraj.addAll(targetJump);
                targetTraj.add(McGeometryHelper.getInterpolatedPos(entity, 1.0F));
                jumpTraj.addAll(jumpCopy);
                jumpTraj.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
            }

            double[] noobRaw = this.computeOptimalFuturePitchRange(jumpTraj, targetTraj, entity, (double) player.getEyeHeight(), refPitch);
            double[] noobRange = new double[]{Math.min(noobRaw[0], noobRaw[1]), Math.max(noobRaw[0], noobRaw[1])};
            double[] curPitchRange = HitboxAngleUtil.getPitchRange(
                player.getPositionEyes(1.0F),
                EntityBoundsUtil.getEntityBoundingBoxAt(entity, McGeometryHelper.getInterpolatedPos(entity, 1.0F), true)
            );
            noobRange[0] = MathHelper.clamp_double(noobRange[0], curPitchRange[0], curPitchRange[1]);
            noobRange[1] = MathHelper.clamp_double(noobRange[1], curPitchRange[0], curPitchRange[1]);
            this.latestClampedNoobPitch = MathHelper.clamp_double(refPitch, noobRange[0], noobRange[1]);
        }

        this.noobPitchCache.update(this.latestClampedNoobPitch);
    }

    @SuppressWarnings("unchecked")
    private ArrayList<ArrayList<Vec2d>>[] sampleHittableSurfaceGrid(Vec3 eyes, EntityLivingBase entity, AxisAlignedBB box, double maxDist) {
        if (AugustusRotationEngine.clampPointToBox(eyes, box).distanceTo(eyes) > maxDist) {
            return new ArrayList[]{new ArrayList<>(), new ArrayList<>()};
        }
        double[] yawRange = HitboxAngleUtil.getYawRange(eyes, box);
        double[] pitchRange = HitboxAngleUtil.getPitchRange(eyes, box);
        float baseYaw = this.player.rotationYaw;
        float basePitch = this.player.rotationPitch;
        float wrappedYaw = MathHelper.wrapAngleTo180_float(baseYaw);
        ArrayList<ArrayList<Vec2d>> hittableGrid = new ArrayList<>();
        ArrayList<ArrayList<Vec2d>> unoccludedGrid = new ArrayList<>();
        double baseY = eyes.yCoord - (double) mc.thePlayer.getEyeHeight();
        double maxDistSq = maxDist * maxDist;

        for (int i = 0; i <= 50; i++) {
            double u = (double) i * 0.02;
            float qYaw = AugustusGcdUtil.quantizeAngleDelta(
                baseYaw,
                (float) EntityBoundsUtil.getShortestSignedAngleDelta((double) wrappedYaw, (double) MathHelper.wrapAngleTo180_float((float) HitboxAngleUtil.lerpRange(yawRange, u)))
            );
            ArrayList<Vec2d> unoccludedCol = new ArrayList<>();
            ArrayList<Vec2d> hittableCol = new ArrayList<>();

            for (int j = 0; j <= 50; j++) {
                double v = (double) j * 0.02;
                float qPitch = AugustusGcdUtil.quantizeAngleDelta(basePitch, (float) HitboxAngleUtil.lerpRange(pitchRange, v) - basePitch);
                MovingObjectPosition hit = RayTraceUtil.rayTraceCustom(1.0F, qYaw, qPitch, 15.0, 15.0, 0.0, false, eyes.xCoord, baseY, eyes.zCoord, box, entity);
                if (hit != null && hit.entityHit == entity) {
                    unoccludedCol.add(new Vec2d(u, v));
                    if (hit.hitVec.squareDistanceTo(eyes) <= maxDistSq) {
                        hittableCol.add(new Vec2d(u, v));
                    } else {
                        hittableCol.add(null);
                    }
                } else {
                    unoccludedCol.add(null);
                    hittableCol.add(null);
                }
            }
            hittableGrid.add(hittableCol);
            unoccludedGrid.add(unoccludedCol);
        }
        return new ArrayList[]{hittableGrid, unoccludedGrid};
    }

    private static TuplePair<Vec2d, Vec2d> findLargestHittableRectangle(ArrayList<ArrayList<Vec2d>> grid) {
        if (grid == null || grid.isEmpty()) {
            return null;
        }
        int cols = grid.size();
        int rows = 0;
        for (List<Vec2d> col : grid) {
            if (col != null) {
                rows = Math.max(rows, col.size());
            }
        }
        if (rows == 0) {
            return null;
        }

        int[] heights = new int[cols];
        UNoise3HitboxGridRect best = null;
        int bestArea = 0;

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                List<Vec2d> col = grid.get(c);
                heights[c] = (col != null && col.size() > r && col.get(r) != null) ? heights[c] + 1 : 0;
            }
            ArrayDeque<Integer> stack = new ArrayDeque<>();
            for (int k = 0; k <= cols; k++) {
                int h = k == cols ? 0 : heights[k];
                while (!stack.isEmpty() && h < heights[stack.peek()]) {
                    int height = heights[stack.pop()];
                    int maxCol = k - 1;
                    int minCol = stack.isEmpty() ? 0 : stack.peek() + 1;
                    int area = height * (maxCol - minCol + 1);
                    if (area > bestArea) {
                        bestArea = area;
                        best = new UNoise3HitboxGridRect(minCol, maxCol, r - height + 1, r);
                    }
                }
                if (k < cols) {
                    stack.push(k);
                }
            }
        }

        if (best == null) {
            return null;
        }
        return new TuplePair<>(grid.get(best.minCol).get(best.minRow), grid.get(best.maxCol).get(best.maxRow));
    }

    private double[][] extractBoundsFromSurfaceGrid(Vec3 eyes, ArrayList<ArrayList<Vec2d>> grid, AxisAlignedBB box, boolean fallbackToBox) {
        TuplePair<Vec2d, Vec2d> rect = findLargestHittableRectangle(grid);
        double[] yawRange = HitboxAngleUtil.getYawRange(eyes, box);
        double[] pitchRange = HitboxAngleUtil.getPitchRange(eyes, box);
        if (rect == null) {
            return fallbackToBox ? new double[][]{yawRange, pitchRange} : null;
        }
        Vec2d first = rect.getFirst();
        Vec2d second = rect.getSecond();
        double[][] out = new double[2][];
        out[0] = HitboxAngleUtil.normalizeYawInterval(
            MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(yawRange, first.x)),
            MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(yawRange, second.x))
        );
        out[1] = HitboxAngleUtil.findMinMaxWithIndices(new double[]{
            HitboxAngleUtil.lerpRange(pitchRange, first.y),
            HitboxAngleUtil.lerpRange(pitchRange, second.y)
        });
        return out;
    }

    private boolean hasAnySurfaceRestriction(ArrayList<UNoise3AimMode> modes) {
        for (UNoise3AimMode mode : modes) {
            if (mode.isSurfaceRestrictionActive()) {
                return true;
            }
        }
        return false;
    }

    public Vec2d selectTargetAngles(
        UNoise3PredictionScheduler scheduler,
        EntityPlayerSP player,
        EntityLivingBase entity,
        Vec3 predYawPlayerPos,
        Vec3 predYawTargetPos,
        Vec3 predPitchPlayerPos,
        Vec3 predPitchTargetPos,
        double curYaw,
        double curPitch,
        double fallbackYaw,
        double fallbackPitch,
        double minPredDist,
        double targetYawVel,
        double targetPitchVel
    ) {
        this.updateFuturePitchCaches(player, entity, this.lastOutputPitch, minPredDist);
        double cachedFuturePitch = this.futurePitchCache.getCachedValue() != null ? this.futurePitchCache.getCachedValue() : fallbackPitch;
        double[] cachedFutureBounds = this.futurePitchBoundsCache.getCachedValue() != null
            ? this.futurePitchBoundsCache.getCachedValue()
            : new double[]{fallbackPitch, fallbackPitch};
        double cachedNoobPitch = this.noobPitchCache.getCachedValue() != null ? this.noobPitchCache.getCachedValue() : fallbackPitch;

        boolean fastTarget = Math.abs(targetYawVel) > (double) this.horizontalFastThreshold.getValue()
            || Math.abs(targetPitchVel) > (double) this.verticalFastThreshold.getValue();
        double globalSilence = this.globalSilenceController.computeSilenceFactor(0.0);
        boolean globalKeepTicking = this.globalSilenceController.shouldKeepTicking(false);
        boolean globalOffTargetSilence = this.globalSilenceController.shouldSilenceOffTarget(false);
        this.randomForceTicker.tick();

        Vec3 playerEyes = player.getPositionEyes(1.0F);
        Vec3 targetPos = McGeometryHelper.getInterpolatedPos(entity, 1.0F);
        AxisAlignedBB targetBox = EntityBoundsUtil.getEntityBoundingBoxAt(entity, targetPos, true);
        Vec3 closestPoint = AugustusRotationEngine.clampPointToBox(playerEyes, targetBox);

        UNoise3AimContext ctx = new UNoise3AimContext();
        ctx.player = player;
        ctx.target = entity;
        ctx.playerEyePos = playerEyes;
        ctx.targetPos = targetPos;
        ctx.closestTargetPoint = closestPoint;
        ctx.targetBoundingBox = targetBox;
        ctx.expandedAngleBounds = HitboxAngleUtil.getYawRange(playerEyes, targetBox);
        ctx.exactAngleBounds = HitboxAngleUtil.getYawRange(playerEyes, EntityBoundsUtil.getEntityBoundingBoxAt(entity, targetPos, false));
        ctx.delayedFuturePitchBounds = cachedFutureBounds;
        ctx.delayedFuturePitch = cachedFuturePitch;
        ctx.delayedNoobPitch = cachedNoobPitch;
        ctx.currentAngle = curYaw;
        ctx.lastGoalAngle = this.lastOutputYaw;
        ctx.silencedGoalAngle = this.unsilencedYaw;
        ctx.vertical = false;
        ctx.firstTickOnTarget = this.firstTickOnTarget;
        this.firstTickOnTarget = false;

        boolean needCurSurface = this.hasAnySurfaceRestriction(this.horizontalAimModes) || this.hasAnySurfaceRestriction(this.verticalAimModes);
        boolean needPredSurface = this.hasAnySurfaceRestriction(this.horizontalPredictedAimModes) || this.hasAnySurfaceRestriction(this.verticalPredictedAimModes);

        Vec3 predPitchEyes = predPitchPlayerPos.addVector(0.0, (double) mc.thePlayer.getEyeHeight(), 0.0);
        ArrayList<ArrayList<Vec2d>>[] curGrids = needCurSurface ? this.sampleHittableSurfaceGrid(playerEyes, entity, targetBox, 3.0) : null;
        ArrayList<ArrayList<Vec2d>>[] predGrids = needPredSurface
            ? this.sampleHittableSurfaceGrid(predPitchEyes, entity, EntityBoundsUtil.getEntityBoundingBoxAt(entity, predPitchTargetPos, true), 3.0)
            : null;

        double[][] curHitBounds = needCurSurface ? this.extractBoundsFromSurfaceGrid(playerEyes, curGrids[0], targetBox, false) : this.emptyBoundsPair;
        double[][] curUnoccBounds = needCurSurface ? this.extractBoundsFromSurfaceGrid(playerEyes, curGrids[1], targetBox, true) : this.emptyBoundsPair;
        double[][] predHitBounds = needPredSurface ? this.extractBoundsFromSurfaceGrid(playerEyes, predGrids[0], targetBox, false) : this.emptyBoundsPair;
        double[][] predUnoccBounds = needPredSurface ? this.extractBoundsFromSurfaceGrid(playerEyes, predGrids[1], targetBox, true) : this.emptyBoundsPair;

        if (curHitBounds == null) {
            curHitBounds = curUnoccBounds;
        }
        if (predHitBounds == null) {
            predHitBounds = predUnoccBounds;
        }

        // 1. Horizontal current
        ctx.hittableAngleBounds = curHitBounds[0];
        ctx.unoccludedAngleBounds = curUnoccBounds[0];
        double constHalfYaw = Double.NaN;
        if (minPredDist > 3.1 && this.constantHBBOutOfReach.getValue()) {
            constHalfYaw = (double) this.constantHBBOutOfReachSize.getValue() / 2.0;
        } else if (this.constantHorizontalBB.getValue()) {
            constHalfYaw = (double) this.constantHorizontalBBSize.getValue() / 2.0;
        }
        if (Double.isFinite(constHalfYaw)) {
            double mid = HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, 0.5);
            ctx.expandedAngleBounds = ctx.exactAngleBounds = HitboxAngleUtil.normalizeYawInterval(
                MathHelper.wrapAngleTo180_double(mid - constHalfYaw),
                MathHelper.wrapAngleTo180_double(mid + constHalfYaw)
            );
        }

        double hSilence = resolveSilence(this.horizontalSilenceController, globalSilence, globalOffTargetSilence, fastTarget, ctx, false);
        ArrayList<Vec2d> hWeights = this.evaluateAimModeGroup(ctx, this.horizontalAimModes, hSilence, false, this.horizontalSilenceController.shouldKeepTicking(globalKeepTicking));

        // 2. Horizontal predicted
        ctx.playerEyePos = predYawPlayerPos.addVector(0.0, (double) player.getEyeHeight(), 0.0);
        ctx.targetPos = predYawTargetPos;
        ctx.targetBoundingBox = EntityBoundsUtil.getEntityBoundingBoxAt(entity, predYawTargetPos, true);
        ctx.closestTargetPoint = AugustusRotationEngine.clampPointToBox(ctx.playerEyePos, ctx.targetBoundingBox);
        ctx.expandedAngleBounds = HitboxAngleUtil.getYawRange(ctx.playerEyePos, ctx.targetBoundingBox);
        ctx.exactAngleBounds = HitboxAngleUtil.getYawRange(ctx.playerEyePos, EntityBoundsUtil.getEntityBoundingBoxAt(entity, predYawTargetPos, false));
        ctx.silencedGoalAngle = this.unsilencedPredYaw;
        ctx.hittableAngleBounds = predHitBounds[0];
        ctx.unoccludedAngleBounds = predUnoccBounds[0];
        if (Double.isFinite(constHalfYaw)) {
            double mid = HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, 0.5);
            ctx.expandedAngleBounds = ctx.exactAngleBounds = HitboxAngleUtil.normalizeYawInterval(
                MathHelper.wrapAngleTo180_double(mid - constHalfYaw),
                MathHelper.wrapAngleTo180_double(mid + constHalfYaw)
            );
        }

        double hpSilence = resolveSilence(this.horizontalPredSilenceController, globalSilence, globalOffTargetSilence, fastTarget, ctx, false);
        ArrayList<Vec2d> hpWeights = this.evaluateAimModeGroup(ctx, this.horizontalPredictedAimModes, hpSilence, false, this.horizontalPredSilenceController.shouldKeepTicking(globalKeepTicking));

        // 3. Vertical current
        ctx.playerEyePos = playerEyes;
        ctx.targetPos = targetPos;
        ctx.closestTargetPoint = closestPoint;
        ctx.targetBoundingBox = targetBox;
        ctx.expandedAngleBounds = HitboxAngleUtil.getPitchRange(playerEyes, targetBox);
        ctx.exactAngleBounds = HitboxAngleUtil.getPitchRange(playerEyes, EntityBoundsUtil.getEntityBoundingBoxAt(entity, targetPos, false));
        ctx.currentAngle = curPitch;
        ctx.lastGoalAngle = this.lastOutputPitch;
        ctx.silencedGoalAngle = this.unsilencedPitch;
        ctx.vertical = true;
        ctx.hittableAngleBounds = curHitBounds[1];
        ctx.unoccludedAngleBounds = curUnoccBounds[1];

        double constHalfPitch = Double.NaN;
        if (minPredDist > 3.1 && this.constantVBBOutOfReach.getValue()) {
            constHalfPitch = (double) this.constantVBBOutOfReachSize.getValue() / 2.0;
        } else if (this.constantVerticalBB.getValue()) {
            constHalfPitch = (double) this.constantVerticalBBSize.getValue() / 2.0;
        }
        if (Double.isFinite(constHalfPitch)) {
            double mid = HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, 0.5);
            ctx.expandedAngleBounds = ctx.exactAngleBounds = new double[]{mid - constHalfPitch, mid + constHalfPitch};
        }

        double vSilence = resolveSilence(this.verticalSilenceController, globalSilence, globalOffTargetSilence, fastTarget, ctx, true);
        ArrayList<Vec2d> vWeights = this.evaluateAimModeGroup(ctx, this.verticalAimModes, vSilence, true, this.verticalSilenceController.shouldKeepTicking(globalKeepTicking));

        // 4. Vertical predicted
        ctx.playerEyePos = predPitchPlayerPos.addVector(0.0, (double) player.getEyeHeight(), 0.0);
        ctx.targetPos = predPitchTargetPos;
        ctx.targetBoundingBox = EntityBoundsUtil.getEntityBoundingBoxAt(entity, predPitchTargetPos, true);
        ctx.closestTargetPoint = AugustusRotationEngine.clampPointToBox(ctx.playerEyePos, ctx.targetBoundingBox);
        ctx.expandedAngleBounds = HitboxAngleUtil.getPitchRange(ctx.playerEyePos, ctx.targetBoundingBox);
        ctx.exactAngleBounds = HitboxAngleUtil.getPitchRange(playerEyes, EntityBoundsUtil.getEntityBoundingBoxAt(entity, predPitchTargetPos, false));
        ctx.silencedGoalAngle = this.unsilencedPredPitch;
        ctx.hittableAngleBounds = predHitBounds[1];
        ctx.unoccludedAngleBounds = predUnoccBounds[1];
        if (Double.isFinite(constHalfPitch)) {
            double mid = HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, 0.5);
            ctx.expandedAngleBounds = ctx.exactAngleBounds = new double[]{mid - constHalfPitch, mid + constHalfPitch};
        }

        double vpSilence = resolveSilence(this.verticalPredSilenceController, globalSilence, globalOffTargetSilence, fastTarget, ctx, true);
        ArrayList<Vec2d> vpWeights = this.evaluateAimModeGroup(ctx, this.verticalPredictedAimModes, vpSilence, true, this.verticalPredSilenceController.shouldKeepTicking(globalKeepTicking));

        double outYaw = MathHelper.wrapAngleTo180_double(computeWeightedAngleAverage(hWeights, hpWeights, true));
        double outPitch = computeWeightedAngleAverage(vWeights, vpWeights, false);
        if (hWeights.isEmpty() && hpWeights.isEmpty()) {
            outYaw = MathHelper.wrapAngleTo180_double(fallbackYaw);
        }
        if (vWeights.isEmpty() && vpWeights.isEmpty()) {
            outPitch = fallbackPitch;
        }

        if (this.smartAimSupplier.getAsBoolean()) {
            double[] adjusted = this.avoidBlockObstruction(player, entity, (float) outYaw, (float) outPitch);
            outYaw = adjusted[0];
            outPitch = adjusted[1];
        }

        if (!Double.isFinite(outYaw)) {
            outYaw = curYaw;
        }
        if (!Double.isFinite(outPitch)) {
            outPitch = curPitch;
        }

        this.horizontalOffset.stepLayers();
        this.verticalOffset.stepLayers();
        double finalYaw = MathHelper.wrapAngleTo180_double(outYaw + this.horizontalOffset.sample());
        double finalPitch = MathHelper.clamp_double(outPitch + this.verticalOffset.sample(), -90.0, 90.0);

        this.lastOutputYaw = finalYaw;
        this.lastOutputPitch = finalPitch;
        if (hSilence == 0.0) {
            this.unsilencedYaw = finalYaw;
        }
        if (hpSilence == 0.0) {
            this.unsilencedPredYaw = finalYaw;
        }
        if (vSilence == 0.0) {
            this.unsilencedPitch = finalPitch;
        }
        if (vpSilence == 0.0) {
            this.unsilencedPredPitch = finalPitch;
        }

        return new Vec2d(finalYaw, finalPitch);
    }

    private static double resolveSilence(
        RotationSilenceController ctrl,
        double globalSilence,
        boolean globalOffTargetSilence,
        boolean fastTarget,
        UNoise3AimContext ctx,
        boolean vertical
    ) {
        double factor = ctrl.computeSilenceFactor(globalSilence);
        if (fastTarget) {
            return 0.0;
        }
        if (factor <= 0.0 || ctrl.shouldSilenceOffTarget(globalOffTargetSilence)) {
            return factor;
        }
        if (isAngleWithinBounds(ctx.expandedAngleBounds, ctx.lastGoalAngle, vertical)
            && isAngleWithinBounds(ctx.expandedAngleBounds, ctx.silencedGoalAngle, vertical)) {
            return factor;
        }
        return 0.0;
    }

    private double[] avoidBlockObstruction(EntityPlayerSP player, EntityLivingBase entity, float yaw, float pitch) {
        MovingObjectPosition ignoreHit = RayTraceUtil.rayTrace(1.0F, yaw, pitch, 3.0, 3.0, 0.0, true);
        if (ignoreHit != null && ignoreHit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && ignoreHit.entityHit == entity) {
            MovingObjectPosition blockHit = RayTraceUtil.rayTraceDefaultReach(1.0F, yaw, pitch);
            if (blockHit != null && blockHit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                return this.findNearestUnobstructedAngle(player, entity, yaw, pitch);
            }
        }
        return new double[]{(double) yaw, (double) pitch};
    }

    private double[] findNearestUnobstructedAngle(EntityPlayerSP player, EntityLivingBase entity, float yaw, float pitch) {
        double border = (double) entity.getCollisionBorderSize();
        Vec3 eyes = player.getPositionEyes(1.0F);
        AxisAlignedBB box = entity.getEntityBoundingBox().expand(border, border, border);
        double[] yawRange = HitboxAngleUtil.getYawRange(eyes, box);
        double[] pitchRange = HitboxAngleUtil.getPitchRange(eyes, box);
        double curU = HitboxAngleUtil.getNormalizedYawPosition(yawRange[0], yawRange[1], (double) yaw);
        double curV = HitboxAngleUtil.inverseLerpRange(pitchRange, (double) pitch);
        double bestDistSq = Double.MAX_VALUE;
        double bestU = curU;
        double bestV = curV;

        float baseYaw = player.rotationYaw;
        float basePitch = player.rotationPitch;
        String sensMode = this.mouseSensModeSupplier.get();
        Rotation probe = new Rotation();

        for (int i = 0; i <= 50; i++) {
            double u = (double) i * 0.02;
            float testYaw = (float) HitboxAngleUtil.lerpRange(yawRange, u);
            for (int j = 0; j <= 50; j++) {
                double v = (double) j * 0.02;
                double du = u - curU;
                double dv = v - curV;
                double distSq = du * du + dv * dv;
                if (distSq < bestDistSq) {
                    AugustusGcdUtil.applyMouseSensitivityFix(probe, testYaw, (float) HitboxAngleUtil.lerpRange(pitchRange, v), baseYaw, basePitch, sensMode);
                    MovingObjectPosition hit = RayTraceUtil.rayTraceDefaultReach(1.0F, probe.yaw, probe.pitch);
                    if (hit != null && hit.entityHit == entity) {
                        bestDistSq = distSq;
                        bestU = u;
                        bestV = v;
                    }
                }
            }
        }
        return new double[]{HitboxAngleUtil.lerpRange(yawRange, bestU), HitboxAngleUtil.lerpRange(pitchRange, bestV)};
    }

    private ArrayList<Vec2d> evaluateAimModeGroup(
        UNoise3AimContext ctx,
        ArrayList<UNoise3AimMode> modes,
        double silenceFactor,
        boolean vertical,
        boolean keepTicking
    ) {
        ArrayList<Vec2d> out = new ArrayList<>();
        for (UNoise3AimMode mode : modes) {
            double weight = mode.sampleWeight(ctx);
            if (weight != 0.0) {
                if (silenceFactor == 0.0 || keepTicking) {
                    mode.stepNoise();
                }
                double angle = mode.computeTargetAngle(ctx);
                if (!vertical) {
                    angle = MathHelper.wrapAngleTo180_double(angle);
                }
                if (silenceFactor > 0.0) {
                    out.add(new Vec2d(angle, weight * (1.0 - silenceFactor)));
                    out.add(new Vec2d(ctx.silencedGoalAngle, weight * silenceFactor));
                } else {
                    out.add(new Vec2d(angle, weight));
                }
            }
        }
        return out;
    }
}
