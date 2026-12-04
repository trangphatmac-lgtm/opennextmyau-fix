package myau.util.rotation.augustus.unoise3;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.math.MutableDoubleRef;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.settings.VarianceNoiseConfig;
import net.minecraft.util.MathHelper;

public class UNoise3MouseSimulator {
    private static final int MAX_BINARY_SEARCH_ITERS = 100;
    private static final double MIN_SEARCH_ACCEL = 0.001;
    private static final double BINARY_SEARCH_EPSILON = 1.0E-9;
    private static final double SUBSTEPS_PER_TICK = 3.0;

    public Runnable onGoalReached;
    public Runnable onResyncTriggered;
    public double postDecelerationFactor = 1.0;
    public double preDecelerationFactor = 1.0;
    public double postHighSpeedDecelFactor = 1.0;
    public double highSpeedThresholdDeg = 10.0;
    public boolean disableNoiseNearTarget = false;
    public double degreesPerStep = 0.15;
    public int resyncStepThreshold = -1;
    public Vec2d currentVelocity = new Vec2d(0.0, 0.0);

    private double baseAcceleration = 3.0;
    private double cappedAcceleration = 3.0;
    private boolean accelerationCapped = false;
    private double prevYawVelocity = 0.0;
    private double lastYawVelocity = 0.0;
    private double prevPitchVelocity = 0.0;
    private double lastPitchVelocity = 0.0;
    private double currentResyncRate = 0.5;
    private final float verticalDisturbanceOffset = (float) ThreadLocalRandom.current().nextDouble(-200.0, 200.0);

    private final VarianceNoiseConfig disturbance;
    private final RotationOvershootController horizontalOvershoot;
    private final RotationOvershootController verticalOvershoot;
    private final RandomizedRangeConfig resyncRate;
    private final BooleanProperty additionalSmoothing;
    private final RandomizedRangeConfig horizontalSmoothingValue;
    private final RandomizedRangeConfig verticalSmoothingValue;

    public UNoise3MouseSimulator(UNoise3SettingContext ctx) {
        PropertyCollector collector = ctx.getCollector();
        BooleanSupplier vis = ctx.getVisibility();

        this.disturbance = new VarianceNoiseConfig(collector, ctx.key("disturbance"), false, vis)
            .withStrength(0.2F, 0.0F, 0.5F);
        this.disturbance.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 16.6F, false);
        this.disturbance.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 16.6F, false);
        this.disturbance.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 16.6F, false);

        UNoise3SettingContext osCtx = ctx.child("overshoot");
        this.horizontalOvershoot = new RotationOvershootController(osCtx, "horizontal");
        this.verticalOvershoot = new RotationOvershootController(osCtx, "vertical");

        this.resyncRate = collector.addRandomizedFloatRange(ctx.key("resync-rate"), 0.4F, 0.6F, 0.0F, 1.0F, true, vis);
        this.additionalSmoothing = collector.addBoolean(ctx.key("additional-smoothing"), false, vis);
        BooleanSupplier smoothVis = PropertyCollector.and(vis, this.additionalSmoothing::getValue);
        this.horizontalSmoothingValue = collector.addRandomizedIntRange(ctx.key("horizontal-smoothing"), 50, 50, 0, 100, true, smoothVis);
        this.verticalSmoothingValue = collector.addRandomizedIntRange(ctx.key("vertical-smoothing"), 50, 50, 0, 100, true, smoothVis);
    }

    public ArrayList<MouseSimulationStep> simulateSimpleAxis(double distance, double curVel, double maxAccel, double reverseDecel) {
        MouseTrajectoryConfig cfg = new MouseTrajectoryConfig();
        cfg.targetDistance = distance;
        cfg.targetVelocity = 0.0;
        cfg.maxAcceleration = maxAccel;
        cfg.deceleration = maxAccel;
        cfg.reverseDeceleration = reverseDecel;
        cfg.currentVelocity = curVel;
        return this.simulateTrajectory(cfg);
    }

    public MouseSimulationDelta simulateSingleSubstep(double yawDist, double pitchDist, double targetYawVel, int remainingSubsteps) {
        if (Math.signum(targetYawVel) != Math.signum(yawDist) && yawDist != 0.0) {
            targetYawVel = 0.0;
        } else {
            targetYawVel = Math.abs(targetYawVel);
        }

        double accelY = this.baseAcceleration;
        double accelX = this.baseAcceleration;
        ArrayList<MouseSimulationStep> pitchSteps = this.simulateSimpleAxis(pitchDist, this.currentVelocity.y, accelY, accelY);
        int pitchCount = pitchSteps.size();
        MouseSimulationStep zeroStep = new MouseSimulationStep(0.0, 0.0, 0.0);

        MouseTrajectoryConfig matchedYawCfg = this.solveAccelerationForSteps(
            pitchCount,
            new MouseTrajectoryConfig(yawDist, this.currentVelocity.x, targetYawVel, accelX, accelX, accelX)
        );
        ArrayList<MouseSimulationStep> yawSteps = this.simulateTrajectory(matchedYawCfg);
        ArrayList<MouseSimulationStep> finalPitchSteps = pitchSteps;

        if (yawSteps.size() > pitchCount || matchedYawCfg.maxAcceleration > accelX) {
            yawSteps = this.simulateTrajectory(new MouseTrajectoryConfig(yawDist, this.currentVelocity.x, targetYawVel, accelX, accelX, accelX));
            finalPitchSteps = this.simulateTrajectory(
                this.solveAccelerationForSteps(
                    yawSteps.size(),
                    new MouseTrajectoryConfig(pitchDist, this.currentVelocity.y, 0.0, accelY, accelY, accelY)
                )
            );
        }

        if (this.resyncStepThreshold >= yawSteps.size() || this.resyncStepThreshold >= finalPitchSteps.size()) {
            if (this.onResyncTriggered != null) {
                this.onResyncTriggered.run();
            }
            this.resyncStepThreshold = -1;
        }

        if (this.resyncStepThreshold == -1) {
            this.resyncStepThreshold = (int) ((double) Math.max(yawSteps.size(), finalPitchSteps.size()) * this.currentResyncRate);
            this.currentResyncRate = this.resyncRate.nextValue(true);
        }

        MouseSimulationStep yawFirst = this.getStepOrFallback(yawSteps, 0, zeroStep);
        MouseSimulationStep pitchFirst = this.getStepOrFallback(finalPitchSteps, 0, zeroStep);
        double vx = yawFirst.velocity;
        double vy = pitchFirst.velocity;

        if (this.additionalSmoothing.getValue()) {
            if (Math.abs(this.prevYawVelocity) > Math.abs(this.lastYawVelocity)
                && Math.abs(vx) > Math.abs(this.lastYawVelocity)
                && Math.signum(this.prevYawVelocity) == Math.signum(this.lastYawVelocity)
                && Math.signum(this.lastYawVelocity) == Math.signum(vx)) {
                vx = MathStatisticsUtil.lerp(this.lastYawVelocity, vx, 1.0 - this.horizontalSmoothingValue.nextValue(true) / 100.0);
            }
            if (Math.abs(this.prevPitchVelocity) > Math.abs(this.lastPitchVelocity)
                && Math.abs(vy) > Math.abs(this.lastPitchVelocity)
                && Math.signum(this.prevPitchVelocity) == Math.signum(this.lastPitchVelocity)
                && Math.signum(this.lastPitchVelocity) == Math.signum(vy)) {
                vy = MathStatisticsUtil.lerp(this.lastPitchVelocity, vy, 1.0 - this.verticalSmoothingValue.nextValue(true) / 100.0);
            }
        }

        this.prevYawVelocity = this.lastYawVelocity;
        this.prevPitchVelocity = this.lastPitchVelocity;
        this.lastYawVelocity = vx;
        this.lastPitchVelocity = vy;

        this.disturbance.stepLayers();
        double disturbX = this.disturbance.sample();
        double disturbY = this.disturbance.sampleWithOffset(false, this.verticalDisturbanceOffset);

        Vec2d baseDelta = new Vec2d(yawFirst.position, pitchFirst.position);
        double osX = this.horizontalOvershoot.computeOvershootMultiplier(baseDelta.x);
        double osY = this.verticalOvershoot.computeOvershootMultiplier(baseDelta.y);
        if (this.horizontalOvershoot.shouldApplyToMouseSpeed()) {
            vx = (vx - this.currentVelocity.x) * osX + this.currentVelocity.x;
        }
        if (this.verticalOvershoot.shouldApplyToMouseSpeed()) {
            vy = (vy - this.currentVelocity.y) * osY + this.currentVelocity.y;
        }

        boolean reached = yawSteps.size() < 2 && finalPitchSteps.size() < 2;
        if (remainingSubsteps >= yawSteps.size() && remainingSubsteps >= finalPitchSteps.size() && this.disableNoiseNearTarget) {
            disturbY = 0.0;
            disturbX = 0.0;
            osY = 1.0;
            osX = 1.0;
        }

        Vec2d noisyDelta = new Vec2d(baseDelta.x * osX + baseDelta.y * disturbX, baseDelta.y * osY + baseDelta.x * disturbY);
        this.currentVelocity = new Vec2d(vx, vy);
        return new MouseSimulationDelta(noisyDelta, baseDelta, reached);
    }

    public double getEffectiveAcceleration() {
        return this.accelerationCapped ? Math.min(this.baseAcceleration, this.cappedAcceleration) : this.baseAcceleration;
    }

    public MouseTrajectoryConfig solveAccelerationForSteps(int targetSteps, MouseTrajectoryConfig baseCfg) {
        double low = MIN_SEARCH_ACCEL;
        double high = baseCfg.maxAcceleration;

        for (int i = 0; i < MAX_BINARY_SEARCH_ITERS; i++) {
            double mid = 0.5 * (low + high);
            MouseTrajectoryConfig test = baseCfg.copy();
            test.maxAcceleration = test.deceleration = mid;
            int steps = this.simulateTrajectory(test).size();
            if (steps < targetSteps) {
                high = mid;
            } else if (steps <= targetSteps) {
                MouseTrajectoryConfig exact = baseCfg.copy();
                exact.maxAcceleration = exact.deceleration = mid;
                return exact;
            } else {
                low = mid;
            }
            if (Math.abs(high - low) < BINARY_SEARCH_EPSILON) {
                break;
            }
        }

        MouseTrajectoryConfig result = baseCfg.copy();
        result.maxAcceleration = result.deceleration = 0.5 * (low + high);
        return result;
    }

    public void clearAccelerationCap() {
        this.accelerationCapped = false;
    }

    public void setAcceleration(double accel, boolean capped) {
        if (capped) {
            this.cappedAcceleration = accel;
            this.accelerationCapped = true;
        } else {
            this.baseAcceleration = accel;
        }
    }

    public boolean isAccelerationCapped() {
        return this.accelerationCapped;
    }

    public MouseSimulationDelta simulateTickSubsteps(
        MutableDoubleRef yawDiffDeg,
        MutableDoubleRef pitchDiffDeg,
        double targetYawVel,
        int substeps,
        MouseSimulationStepCallback callback
    ) {
        Vec2d totalNoisy = new Vec2d(0.0, 0.0);
        Vec2d totalBase = new Vec2d(0.0, 0.0);
        boolean goalReached = false;

        for (int i = 0; i < substeps; i++) {
            MouseSimulationDelta delta = this.simulateSingleSubstep(
                yawDiffDeg.getValue() / this.degreesPerStep - totalBase.x,
                pitchDiffDeg.getValue() / this.degreesPerStep - totalBase.y,
                targetYawVel,
                substeps - i
            );
            totalNoisy = totalNoisy.add(delta.noisyDelta);
            totalBase = totalBase.add(delta.baseDelta);
            goalReached |= delta.reachedGoal;
            if (callback != null) {
                callback.onStep(i, totalNoisy.x, totalNoisy.y);
            }
        }

        if (goalReached) {
            if (this.onGoalReached != null) {
                this.onGoalReached.run();
            }
            this.resyncStepThreshold = -1;
        }

        return new MouseSimulationDelta(totalNoisy, totalBase);
    }

    public ArrayList<MouseSimulationStep> simulateTrajectory(MouseTrajectoryConfig cfg) {
        ArrayList<MouseSimulationStep> steps = new ArrayList<>();
        double pos = 0.0;
        double origDist = cfg.targetDistance;
        double remDist = origDist;

        for (int i = 0; i < 1000 && remDist != 0.0; i++) {
            double desiredDeltaV = (cfg.targetVelocity + Math.sqrt(2.0 * cfg.deceleration * this.preDecelerationFactor * Math.abs(remDist)))
                * Math.signum(remDist) - cfg.currentVelocity;
            double maxAccel = cfg.maxAcceleration;
            if (Math.signum(remDist) != Math.signum(cfg.currentVelocity)) {
                double postDecel = this.postDecelerationFactor;
                if (Math.abs(cfg.currentVelocity) > this.highSpeedThresholdDeg / this.degreesPerStep / SUBSTEPS_PER_TICK) {
                    postDecel = this.postHighSpeedDecelFactor;
                }
                maxAccel = cfg.reverseDeceleration * postDecel;
            } else if (Math.signum(desiredDeltaV) != Math.signum(remDist)) {
                maxAccel = Double.POSITIVE_INFINITY;
            }

            double appliedAccel = MathHelper.clamp_double(desiredDeltaV, -maxAccel, maxAccel);
            cfg.currentVelocity += appliedAccel * cfg.stepSize;
            remDist -= cfg.currentVelocity * cfg.stepSize;
            pos += cfg.currentVelocity * cfg.stepSize;
            if (Math.signum(remDist) != Math.signum(cfg.targetDistance)) {
                cfg.currentVelocity = cfg.targetVelocity * Math.signum(cfg.targetDistance);
                remDist = 0.0;
                pos = origDist;
            }

            steps.add(new MouseSimulationStep(cfg.currentVelocity, pos, appliedAccel));
            double halfWrap = 180.0 / this.degreesPerStep;
            if (Math.abs(remDist) > halfWrap) {
                remDist = (Math.abs(remDist) - halfWrap) * -Math.signum(remDist);
            }
        }
        return steps;
    }

    private MouseSimulationStep getStepOrFallback(ArrayList<MouseSimulationStep> steps, int idx, MouseSimulationStep fallback) {
        if (steps.isEmpty() || idx < 0) {
            return fallback;
        }
        return idx >= steps.size() ? steps.get(steps.size() - 1) : steps.get(idx);
    }
}
