package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.settings.RandomizedRangeConfig;

public class UNoise3NoobAimMode extends UNoise3AimMode {
    private final RandomizedRangeConfig delay;

    public UNoise3NoobAimMode(UNoise3SettingContext parentCtx) {
        super(parentCtx, "noob", "Noob", UNoise3AimConstraintType.POINT, true);
        this.delay = this.modeCtx.getCollector().addRandomizedIntRange(
            this.modeCtx.key("delay"), 0, 0, 0, 3, true, this.modeCtx.getVisibility()
        );
    }

    public RandomizedRangeConfig getDelay() {
        return this.delay;
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        return this.isSurfaceRestrictionActive()
            ? this.clampToUnoccludedBounds(ctx, ctx.delayedNoobPitch)
            : ctx.delayedNoobPitch;
    }
}
