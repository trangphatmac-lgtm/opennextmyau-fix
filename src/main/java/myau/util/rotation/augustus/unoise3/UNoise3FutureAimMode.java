package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.settings.RandomizedRangeConfig;

public class UNoise3FutureAimMode extends UNoise3AimMode {
    private final RandomizedRangeConfig futureDelay;

    public UNoise3FutureAimMode(UNoise3SettingContext parentCtx) {
        super(parentCtx, "future", "Future", UNoise3AimConstraintType.POINT, true);
        this.futureDelay = this.modeCtx.getCollector().addRandomizedIntRange(
            this.modeCtx.key("delay"), 0, 0, 0, 3, true, this.modeCtx.getVisibility()
        );
    }

    public RandomizedRangeConfig getFutureDelay() {
        return this.futureDelay;
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        return this.isSurfaceRestrictionActive()
            ? this.clampToUnoccludedBounds(ctx, ctx.delayedFuturePitch)
            : ctx.delayedFuturePitch;
    }
}
