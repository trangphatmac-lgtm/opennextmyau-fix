package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.settings.VarianceNoiseConfig;

public class UNoise3NoiseAimMode extends UNoise3AimMode {
    private final VarianceNoiseConfig noise;

    public UNoise3NoiseAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "noise", "Noise", UNoise3AimConstraintType.SURFACE_LIMITER, vertical);
        this.noise = new VarianceNoiseConfig(this.modeCtx.getCollector(), this.modeCtx.key("value"), true, this.modeCtx.getVisibility())
            .withVariance(100.0F, 1.0F, 100.0F);
        this.noise.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 50.0F, true);
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double sample = this.noise.sampleWithVariance(0.5, 0.5);
        return HitboxAngleUtil.lerpRange(this.getEffectiveAngleBounds(ctx, true), sample);
    }

    @Override
    public void stepNoise() {
        this.noise.stepLayers();
    }
}
