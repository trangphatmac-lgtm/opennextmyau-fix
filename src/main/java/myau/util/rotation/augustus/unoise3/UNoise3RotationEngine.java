package myau.util.rotation.augustus.unoise3;

import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.property.properties.ModeProperty;
import myau.util.rotation.augustus.EntityBoundsUtil;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.Noise3RotationProvider;
import myau.util.rotation.augustus.Rotation;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.math.MutableDoubleRef;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.IntervalNoiseConfig;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class UNoise3RotationEngine implements Noise3RotationProvider {
    private static final ArrayList<UNoise3RotationEngine> ENGINES = new ArrayList<>();
    private static final String[] POINT_MODES = new String[]{"Provided", "Prediction"};
    private static final String[] VIEW_SECTIONS = new String[]{
        "CORE", "MOUSE", "PREDICTION", "HORIZONTAL", "HORIZONTAL_PREDICTED", "VERTICAL", "VERTICAL_PREDICTED", "ALL"
    };

    private final ModeProperty viewSection;
    private final ModeProperty pointSelectionMode;
    public final UNoise3PredictionScheduler predictionScheduler;
    public final UNoise3PointSelector pointSelector;
    private final UNoise3MouseSimulator mouseSimulator;

    private final IntervalNoiseConfig aimSpeed;
    private final IntervalNoiseConfig decelPre;
    private final IntervalNoiseConfig decelPost;
    private final IntervalNoiseConfig decelPostHighspeed;
    private final FloatProperty highSpeedDeg;
    private final IntervalNoiseConfig speedAtLargeRotation;
    private final IntervalNoiseConfig speedAtInitialRotation;
    private final FloatProperty largeRotationDeg;
    private final IntProperty resyncChanceAtGoal;
    private final RandomizedRangeConfig resyncUpdateDelay;
    private final IntProperty removeNoiseChance;
    private final RandomizedRangeConfig recalcRemoveNoise;
    private final RandomizedRangeConfig resyncDelay;

    private final Supplier<String> rotationUpdateModeSupplier;

    private EntityLivingBase lastTarget;
    private int lastUpdateTick = -1;
    private double actualYaw = 0.0;
    private double actualPitch = 0.0;
    private double baseYaw = 0.0;
    private double basePitch = 0.0;
    private double largeRotationSpeed = 8.0;
    private boolean resyncPending = false;
    private boolean resyncQueued = false;
    private int resyncCooldownSubsteps = 0;
    private boolean resyncAtGoalEnabled = true;
    private int resyncChanceRecalcTicks = 0;
    private int noNoiseRecalcTicks = 0;
    private Vec2d cachedAimGoal = null;
    private int remainingLookaheadTicks = 0;

    public UNoise3RotationEngine(
        PropertyCollector collector,
        BooleanSupplier noise3Visible,
        BooleanSupplier smartAimSupplier,
        Supplier<String> mouseSensModeSupplier,
        Supplier<String> rotationUpdateModeSupplier
    ) {
        this.rotationUpdateModeSupplier = rotationUpdateModeSupplier != null ? rotationUpdateModeSupplier : () -> "Vanilla";

        this.viewSection = collector.addMode("noise3-view", 0, VIEW_SECTIONS, noise3Visible);
        BooleanSupplier coreVis = PropertyCollector.and(noise3Visible, () -> this.isView(0));
        BooleanSupplier mouseVis = PropertyCollector.and(noise3Visible, () -> this.isView(1));
        BooleanSupplier predSectionVis = PropertyCollector.and(noise3Visible, () -> this.isPredictionPointMode() && this.isView(2));
        BooleanSupplier horizVis = PropertyCollector.and(noise3Visible, () -> this.isPredictionPointMode() && this.isView(3));
        BooleanSupplier horizPredVis = PropertyCollector.and(noise3Visible, () -> this.isPredictionPointMode() && this.isView(4));
        BooleanSupplier vertVis = PropertyCollector.and(noise3Visible, () -> this.isPredictionPointMode() && this.isView(5));
        BooleanSupplier vertPredVis = PropertyCollector.and(noise3Visible, () -> this.isPredictionPointMode() && this.isView(6));
        BooleanSupplier corePredVis = PropertyCollector.and(coreVis, this::isPredictionPointMode);

        this.pointSelectionMode = collector.addMode("noise3-point-selection-mode", 1, POINT_MODES, coreVis);

        UNoise3SettingContext predCtx = new UNoise3SettingContext(collector, "noise3-prediction", predSectionVis);
        this.predictionScheduler = new UNoise3PredictionScheduler(predCtx);

        this.pointSelector = new UNoise3PointSelector(
            collector,
            corePredVis,
            horizVis,
            horizPredVis,
            vertVis,
            vertPredVis,
            smartAimSupplier,
            mouseSensModeSupplier
        );

        UNoise3SettingContext mouseCtx = new UNoise3SettingContext(collector, "noise3-mouse", mouseVis);
        this.aimSpeed = new IntervalNoiseConfig(collector, "noise3-mouse-aim-speed", 15.0F, 20.0F, 1.0F, 100.0F, false, true, mouseVis);
        this.decelPre = new IntervalNoiseConfig(collector, "noise3-mouse-deceleration-factor-pre", 1.0F, 1.0F, 0.5F, 2.0F, false, false, mouseVis);
        this.decelPost = new IntervalNoiseConfig(collector, "noise3-mouse-deceleration-factor-post", 1.0F, 1.0F, 0.5F, 8.0F, false, false, mouseVis);
        this.decelPostHighspeed = new IntervalNoiseConfig(collector, "noise3-mouse-deceleration-factor-post-high-speed", 2.0F, 2.0F, 0.5F, 8.0F, false, false, mouseVis);
        this.highSpeedDeg = collector.addFloat("noise3-mouse-high-speed-threshold", 10.0F, 5.0F, 20.0F, mouseVis);
        this.speedAtLargeRotation = new IntervalNoiseConfig(collector, "noise3-mouse-speed-at-large-rotation", 30.0F, 40.0F, 1.0F, 100.0F, false, true, mouseVis);
        this.speedAtInitialRotation = new IntervalNoiseConfig(collector, "noise3-mouse-speed-at-initial-rotation", 30.0F, 40.0F, 1.0F, 100.0F, false, true, mouseVis);
        this.largeRotationDeg = collector.addFloat("noise3-mouse-large-rotation-degrees", 30.0F, 1.0F, 180.0F, mouseVis);

        this.mouseSimulator = new UNoise3MouseSimulator(mouseCtx);

        this.aimSpeed.addDefaultLayer();
        this.decelPre.addDefaultLayer();
        this.decelPost.addDefaultLayer();
        this.speedAtLargeRotation.addDefaultLayer();
        this.speedAtInitialRotation.addDefaultLayer();
        this.decelPostHighspeed.addDefaultLayer();

        this.resyncChanceAtGoal = collector.addInt("noise3-mouse-resync-at-aim-goal-chance", 0, 0, 100, mouseVis);
        this.resyncUpdateDelay = collector.addRandomizedIntRange("noise3-mouse-resync-recalculate-delay", 1, 1, 1, 5, true, mouseVis);
        this.removeNoiseChance = collector.addInt("noise3-mouse-no-noise-near-target-chance", 0, 0, 100, mouseVis);
        this.recalcRemoveNoise = collector.addRandomizedIntRange("noise3-mouse-no-noise-recalculate-delay", 1, 5, 1, 8, true, mouseVis);
        this.resyncDelay = collector.addRandomizedIntRange("noise3-mouse-resync-delay-milliseconds", 0, 0, 0, 1000, false, mouseVis);

        this.mouseSimulator.onGoalReached = () -> {
            if (this.resyncAtGoalEnabled) {
                this.requestResync();
            }
            this.mouseSimulator.setAcceleration(this.aimSpeed.sample() * 20.0, false);
            this.mouseSimulator.clearAccelerationCap();
            this.mouseSimulator.preDecelerationFactor = this.decelPre.sample();
            this.mouseSimulator.postDecelerationFactor = this.decelPost.sample();
            this.mouseSimulator.postHighSpeedDecelFactor = this.decelPostHighspeed.sample();
            this.mouseSimulator.highSpeedThresholdDeg = (double) this.highSpeedDeg.getValue();
            this.largeRotationSpeed = this.speedAtLargeRotation.sample() * 20.0;
            if (this.remainingLookaheadTicks > 0) {
                this.predictionScheduler.forceRecompute = true;
            }
            this.remainingLookaheadTicks = 0;
            this.cachedAimGoal = null;
        };
        this.mouseSimulator.onResyncTriggered = this::requestResync;

        ENGINES.add(this);
    }

    private boolean isView(int sectionIndex) {
        int val = this.viewSection.getValue();
        return val == sectionIndex || val == 7;
    }

    private boolean isPredictionPointMode() {
        return this.pointSelectionMode.getValue() == 1;
    }

    public static void syncAllEngines(double yaw, double pitch) {
        for (UNoise3RotationEngine engine : ENGINES) {
            engine.syncAngles(yaw, pitch);
        }
    }

    public void syncAngles(double yaw, double pitch) {
        yaw = MathHelper.wrapAngleTo180_double(yaw);
        pitch = MathHelper.clamp_double(pitch, -90.0, 90.0);
        this.pointSelector.resetState(yaw, pitch);
        this.baseYaw = yaw;
        this.basePitch = pitch;
        this.actualYaw = yaw;
        this.actualPitch = pitch;
    }

    @Override
    public void reset() {
        this.lastTarget = null;
        this.lastUpdateTick = -1;
        this.cachedAimGoal = null;
        this.remainingLookaheadTicks = 0;
        this.resyncPending = false;
        this.resyncQueued = false;
        this.resyncCooldownSubsteps = 0;
    }

    private void processQueuedResync() {
        if (this.resyncCooldownSubsteps == 0 && this.resyncQueued) {
            this.triggerResync();
        }
    }

    private void requestResync() {
        if (this.resyncCooldownSubsteps > 0) {
            this.resyncQueued = true;
        } else {
            this.triggerResync();
        }
    }

    private void triggerResync() {
        this.resyncCooldownSubsteps = (int) ((double) this.resyncDelay.nextInt(true) / 16.6);
        this.resyncQueued = false;
        this.resyncPending = true;
    }

    private void tickResyncCooldown() {
        if (this.resyncCooldownSubsteps > 0) {
            this.resyncCooldownSubsteps--;
        }
    }

    private Vec2d resolveAimGoal(
        EntityLivingBase entity,
        EntityPlayerSP player,
        float curYaw,
        float curPitch,
        double fallbackYaw,
        double fallbackPitch,
        UNoise3PredictionEntry[] yawPreds,
        UNoise3PredictionEntry[] pitchPreds
    ) {
        if (this.cachedAimGoal != null
            && this.predictionScheduler.lookaheadEndTick >= player.ticksExisted
            && this.remainingLookaheadTicks > 0) {
            this.remainingLookaheadTicks--;
            return this.cachedAimGoal;
        }

        Vec2d goal;
        if (this.isPredictionPointMode()) {
            double yawVel = (yawPreds[0].angularVelocity + yawPreds[1].angularVelocity) / 2.0;
            double pitchVel = (pitchPreds[0].angularVelocity + pitchPreds[1].angularVelocity) / 2.0;
            double minPredDist = this.predictionScheduler.movementFilter.predictMinDistance(player, entity, 4);
            goal = this.pointSelector.selectTargetAngles(
                this.predictionScheduler,
                player,
                entity,
                yawPreds[0].predictedPlayerPos,
                yawPreds[0].predictedTargetPos,
                pitchPreds[0].predictedPlayerPos,
                pitchPreds[0].predictedTargetPos,
                (double) curYaw,
                (double) curPitch,
                fallbackYaw,
                fallbackPitch,
                minPredDist,
                yawVel,
                pitchVel
            );
        } else {
            goal = new Vec2d(fallbackYaw, fallbackPitch);
            this.pointSelector.resetState(fallbackYaw, fallbackPitch);
        }

        this.cachedAimGoal = goal;
        this.remainingLookaheadTicks = this.predictionScheduler.lookaheadTicks;
        this.mouseSimulator.clearAccelerationCap();
        return goal;
    }

    public void initializeForNewTarget(double yaw, double pitch) {
        this.baseYaw = yaw;
        this.basePitch = pitch;
        this.actualYaw = yaw;
        this.actualPitch = pitch;
        this.mouseSimulator.setAcceleration(this.speedAtInitialRotation.sample() * 20.0, false);
        this.mouseSimulator.preDecelerationFactor = this.decelPre.sample();
        this.mouseSimulator.postDecelerationFactor = this.decelPost.sample();
        this.mouseSimulator.postHighSpeedDecelFactor = this.decelPostHighspeed.sample();
        this.mouseSimulator.highSpeedThresholdDeg = (double) this.highSpeedDeg.getValue();
        this.largeRotationSpeed = this.speedAtLargeRotation.sample() * 20.0;
        this.cachedAimGoal = null;
    }

    @Override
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
        currentYaw = MathHelper.wrapAngleTo180_float(currentYaw);
        this.predictionScheduler.movementFilter.player = player;
        this.pointSelector.player = player;

        boolean angleDesync = HitboxAngleUtil.getShortestAngularDistance((double) currentYaw, this.actualYaw) > 1.0
            || Math.abs(this.actualPitch - (double) currentPitch) > 1.0;
        boolean tickGap = this.lastUpdateTick + 1 != player.ticksExisted
            && (!AugustusEntityTracker.isRanMultipleTicks() || "Tick".equals(this.rotationUpdateModeSupplier.get()));

        if (this.lastTarget != entity || tickGap || angleDesync) {
            this.initializeForNewTarget((double) currentYaw, (double) currentPitch);
            this.pointSelector.resetState((double) currentYaw, (double) currentPitch);
            this.predictionScheduler.resetSnapshotTick(player.ticksExisted);
            double prevRepYaw = MathHelper.wrapAngleTo180_double((double) AugustusEntityTracker.getPrevReportedYaw());
            double lastRepYaw = MathHelper.wrapAngleTo180_double((double) AugustusEntityTracker.getLastReportedYaw());
            double lastRepPitch = (double) AugustusEntityTracker.getLastReportedPitch();
            double prevRepPitch = (double) AugustusEntityTracker.getPrevReportedPitch();
            this.mouseSimulator.currentVelocity = new Vec2d(
                EntityBoundsUtil.getShortestSignedAngleDelta(prevRepYaw, lastRepYaw) / 0.15 / 3.0,
                (lastRepPitch - prevRepPitch) / 0.15 / 3.0
            );
            this.mouseSimulator.resyncStepThreshold = -1;
        }

        this.lastTarget = entity;
        this.lastUpdateTick = player.ticksExisted;

        if (!Double.isFinite(this.actualYaw)) {
            this.actualYaw = (double) currentYaw;
        }
        if (!Double.isFinite(this.actualPitch)) {
            this.actualPitch = (double) currentPitch;
        }
        if (!Double.isFinite(this.baseYaw)) {
            this.baseYaw = this.actualYaw;
        }
        if (!Double.isFinite(this.basePitch)) {
            this.basePitch = this.actualPitch;
        }

        if (this.resyncChanceRecalcTicks == 0) {
            this.resyncAtGoalEnabled = Math.random() <= (double) this.resyncChanceAtGoal.getValue() / 100.0;
            this.resyncChanceRecalcTicks = this.resyncUpdateDelay.nextInt(true);
        } else if (this.resyncChanceRecalcTicks > 0) {
            this.resyncChanceRecalcTicks--;
        }

        if (this.noNoiseRecalcTicks == 0) {
            this.mouseSimulator.disableNoiseNearTarget = Math.random() <= (double) this.removeNoiseChance.getValue() / 100.0;
            this.noNoiseRecalcTicks = this.recalcRemoveNoise.nextInt(true);
        } else if (this.noNoiseRecalcTicks > 0) {
            this.noNoiseRecalcTicks--;
        }

        UNoise3PredictionEntry[] yawPreds = null;
        UNoise3PredictionEntry[] pitchPreds = null;
        Vec3 curPlayerPos = McGeometryHelper.getInterpolatedPos(player, 1.0F);
        Vec3 curTargetPos = McGeometryHelper.getInterpolatedPos(entity, 1.0F);

        this.predictionScheduler.updatePredictions(player, entity);
        if (this.predictionScheduler.yawPredictions == null
            || (!this.predictionScheduler.yawPredictions[0].tooClose && !this.predictionScheduler.yawPredictions[0].filtered)) {
            yawPreds = this.predictionScheduler.yawPredictions;
            pitchPreds = this.predictionScheduler.pitchPredictions;
        }

        if (yawPreds == null) {
            yawPreds = new UNoise3PredictionEntry[]{
                new UNoise3PredictionEntry(curPlayerPos, curTargetPos, 0.0, 0.0, this.pointSelector.lastOutputYaw, this.pointSelector.lastOutputYaw, 1),
                new UNoise3PredictionEntry(curPlayerPos, curTargetPos, 0.0, 0.0, this.pointSelector.lastOutputYaw, this.pointSelector.lastOutputYaw, 1)
            };
        }
        if (pitchPreds == null) {
            pitchPreds = new UNoise3PredictionEntry[]{
                new UNoise3PredictionEntry(curPlayerPos, curTargetPos, 0.0, 0.0, this.pointSelector.lastOutputPitch, this.pointSelector.lastOutputPitch, 1),
                new UNoise3PredictionEntry(curPlayerPos, curTargetPos, 0.0, 0.0, this.pointSelector.lastOutputPitch, this.pointSelector.lastOutputPitch, 1)
            };
        }

        Vec2d aimGoal = this.resolveAimGoal(entity, player, currentYaw, currentPitch, targetYaw, targetPitch, yawPreds, pitchPreds);
        MutableDoubleRef yawDiff = new MutableDoubleRef(EntityBoundsUtil.getShortestSignedAngleDelta(this.baseYaw, MathHelper.wrapAngleTo180_double(aimGoal.x)));
        MutableDoubleRef pitchDiff = new MutableDoubleRef(aimGoal.y - this.basePitch);
        double targetYawVel = (yawPreds[0].angularVelocity + yawPreds[1].angularVelocity) / 2.0;

        if (Math.sqrt(yawDiff.getValue() * yawDiff.getValue() + pitchDiff.getValue() * pitchDiff.getValue()) > (double) this.largeRotationDeg.getValue()) {
            this.mouseSimulator.setAcceleration(this.largeRotationSpeed, false);
        }

        if (!this.mouseSimulator.isAccelerationCapped()
            && this.predictionScheduler.lookaheadTicks > 0
            && this.remainingLookaheadTicks >= 0
            && this.isPredictionPointMode()) {
            double effAccel = this.mouseSimulator.getEffectiveAcceleration();
            double leadVel = (Math.signum(targetYawVel) != Math.signum(yawDiff.getValue()) && yawDiff.getValue() != 0.0)
                ? 0.0
                : Math.abs(targetYawVel);
            int targetSteps = this.remainingLookaheadTicks * 3 + 3;
            double solvedX = this.mouseSimulator.solveAccelerationForSteps(
                targetSteps,
                new MouseTrajectoryConfig(yawDiff.getValue() / 0.15, this.mouseSimulator.currentVelocity.x, leadVel / 0.15, effAccel, effAccel, effAccel)
            ).maxAcceleration;
            double solvedY = this.mouseSimulator.solveAccelerationForSteps(
                targetSteps,
                new MouseTrajectoryConfig(pitchDiff.getValue() / 0.15, this.mouseSimulator.currentVelocity.y, 0.0, effAccel, effAccel, effAccel)
            ).maxAcceleration;
            this.mouseSimulator.setAcceleration(Math.max(solvedX, solvedY), true);
        }

        MouseSimulationStepCallback cb = (substep, totalNoisyX, totalNoisyY) -> {
            this.tickResyncCooldown();
            this.processQueuedResync();
            if (this.resyncPending) {
                this.baseYaw = this.actualYaw;
                this.basePitch = this.actualPitch;
                yawDiff.setValue(EntityBoundsUtil.getShortestSignedAngleDelta(this.baseYaw, MathHelper.wrapAngleTo180_double(aimGoal.x)));
                pitchDiff.setValue(aimGoal.y - this.basePitch);
                this.resyncPending = false;
            }
        };

        MouseSimulationDelta delta = this.mouseSimulator.simulateTickSubsteps(yawDiff, pitchDiff, targetYawVel / 0.15, 3, cb);

        this.aimSpeed.stepLayers();
        this.speedAtLargeRotation.stepLayers();
        this.speedAtInitialRotation.stepLayers();
        this.decelPre.stepLayers();
        this.decelPost.stepLayers();
        this.decelPostHighspeed.stepLayers();

        this.baseYaw = MathHelper.wrapAngleTo180_double(this.baseYaw + delta.baseDelta.x * 0.15);
        this.basePitch = MathHelper.clamp_double(this.basePitch + delta.baseDelta.y * 0.15, -90.0, 90.0);
        this.actualYaw = MathHelper.wrapAngleTo180_double(this.actualYaw + delta.noisyDelta.x * 0.15);
        this.actualPitch = MathHelper.clamp_double(this.actualPitch + delta.noisyDelta.y * 0.15, -90.0, 90.0);

        return new Rotation((float) this.actualYaw, (float) this.actualPitch);
    }
}
