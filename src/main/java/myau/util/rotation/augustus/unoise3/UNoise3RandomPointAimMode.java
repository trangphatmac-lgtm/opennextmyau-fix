package myau.util.rotation.augustus.unoise3;

import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.math.MathStatisticsUtil;

public class UNoise3RandomPointAimMode extends UNoise3AimMode {
    private final BooleanProperty synchronize;
    private final UNoise3RandomForceTicker localTicker;
    private final UNoise3RandomForceTicker globalTicker;

    private int nextUpdateTick = 0;
    private double prevPointRatio = 0.5;
    private double targetPointRatio = 0.5;

    public UNoise3RandomPointAimMode(UNoise3SettingContext parentCtx, UNoise3RandomForceTicker globalTicker, boolean vertical) {
        super(parentCtx, "random-point", "Randompoint", UNoise3AimConstraintType.SURFACE_LIMITER, vertical);
        this.globalTicker = globalTicker;
        this.synchronize = this.modeCtx.getCollector().addBoolean(this.modeCtx.key("synchronize-with-global-ticker"), false, this.modeCtx.getVisibility());
        this.localTicker = new UNoise3RandomForceTicker();
        this.localTicker.initSettings(this.modeCtx, () -> !this.synchronize.getValue());
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        this.localTicker.tick();
        UNoise3RandomForceTicker ticker = this.synchronize.getValue() ? this.globalTicker : this.localTicker;
        int playerTick = mc.thePlayer != null ? mc.thePlayer.ticksExisted : 0;
        if (this.nextUpdateTick <= ticker.lastRegenTick || this.nextUpdateTick > playerTick) {
            this.prevPointRatio = this.targetPointRatio;
            this.targetPointRatio = Math.random();
            this.nextUpdateTick = ticker.lastRegenTick + 1;
        }
        double t = Math.min((double) ticker.elapsedTicks / (double) Math.max(1, ticker.interpolationDuration), 1.0);
        return HitboxAngleUtil.lerpRange(
            this.getEffectiveAngleBounds(ctx, true),
            MathStatisticsUtil.lerp(this.prevPointRatio, this.targetPointRatio, t)
        );
    }
}
