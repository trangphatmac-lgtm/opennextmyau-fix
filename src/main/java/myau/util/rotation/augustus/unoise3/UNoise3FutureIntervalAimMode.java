package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.settings.VarianceNoiseConfig;

public class UNoise3FutureIntervalAimMode extends UNoise3AimMode {
    private final RandomizedRangeConfig futureIntervalDelay;
    private final VarianceNoiseConfig noise;

    public UNoise3FutureIntervalAimMode(UNoise3SettingContext parentCtx) {
        super(parentCtx, "future-interval", "Future Interval", UNoise3AimConstraintType.POINT, true);
        this.futureIntervalDelay = this.modeCtx.getCollector().addRandomizedIntRange(
            this.modeCtx.key("delay"), 0, 0, 0, 3, true, this.modeCtx.getVisibility()
        );
        this.noise = new VarianceNoiseConfig(this.modeCtx.getCollector(), this.modeCtx.key("noise"), true, this.modeCtx.getVisibility())
            .withVariance(100.0F, 0.0F, 100.0F);
        this.noise.addDefaultLayer();
    }

    public RandomizedRangeConfig getFutureIntervalDelay() {
        return this.futureIntervalDelay;
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double angle = HitboxAngleUtil.lerpRange(ctx.delayedFuturePitchBounds, this.noise.sampleWithVariance(0.5, 0.5));
        return this.isSurfaceRestrictionActive() ? this.clampToUnoccludedBounds(ctx, angle) : angle;
    }

    @Override
    public void stepNoise() {
        this.noise.stepLayers();
    }
}
