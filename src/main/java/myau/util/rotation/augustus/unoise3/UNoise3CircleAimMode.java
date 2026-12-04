package myau.util.rotation.augustus.unoise3;

import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.settings.IntervalNoiseConfig;
import myau.util.rotation.augustus.settings.NoiseLayerConfig;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.VarianceNoiseConfig;

public class UNoise3CircleAimMode extends UNoise3AimMode {
    private static final long SHARED_SEED = ThreadLocalRandom.current().nextLong();
    private static final ArrayList<UNoise3CircleAimMode> INSTANCES = new ArrayList<>();

    private double currentPhaseRadians = 0.0;
    public final IntervalNoiseConfig radius;
    public final IntervalNoiseConfig angleChange;
    public final VarianceNoiseConfig center;

    public UNoise3CircleAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "circle", "Circle", UNoise3AimConstraintType.SURFACE_LIMITER, vertical);
        INSTANCES.add(this);
        PropertyCollector collector = this.modeCtx.getCollector();

        this.radius = new IntervalNoiseConfig(
            collector, this.modeCtx.key("radius"), 0.15F, 0.4F, 0.01F, 0.5F, false, false, this.modeCtx.getVisibility()
        );
        this.radius.addDefaultLayer();

        this.angleChange = new IntervalNoiseConfig(
            collector, this.modeCtx.key("angle-rate-of-change"), 0.2F, 0.4F, 0.01F, 180.0F, false, false, this.modeCtx.getVisibility()
        );
        this.angleChange.addDefaultLayer();

        this.center = new VarianceNoiseConfig(
            collector, this.modeCtx.key("center"), false, this.modeCtx.getVisibility()
        ).withVariance(0.0F, 0.0F, 100.0F);
        this.center.addDefaultLayer();

        Random rand = new Random(SHARED_SEED);
        for (NoiseLayerConfig layer : this.radius.getLayers()) {
            layer.setPhaseOffset(rand.nextFloat() * 200.0F - 100.0F);
        }
        for (NoiseLayerConfig layer : this.angleChange.getLayers()) {
            layer.setPhaseOffset(rand.nextFloat() * 200.0F - 100.0F);
        }
        for (NoiseLayerConfig layer : this.center.getLayers()) {
            layer.setPhaseOffset(rand.nextFloat() * 200.0F - 100.0F);
        }
    }

    public static void clearInstances() {
        INSTANCES.clear();
    }

    public static void randomizeAllPhases() {
        float phasePos = (float) ThreadLocalRandom.current().nextDouble(-5.0, 5.0);
        float phaseRad = (float) ThreadLocalRandom.current().nextDouble(-Math.PI, Math.PI);
        for (UNoise3CircleAimMode mode : INSTANCES) {
            mode.radius.setPhasePosition(phasePos);
            mode.angleChange.setPhasePosition(phasePos);
            mode.center.setPhasePosition(phasePos);
            mode.currentPhaseRadians = (double) phaseRad;
        }
    }

    @Override
    public void stepNoise() {
        this.radius.stepLayers();
        this.angleChange.stepLayers();
        this.center.stepLayers();
        this.currentPhaseRadians += this.angleChange.sample() / 180.0 * Math.PI;
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double r = this.radius.sample();
        double offset = this.center.sampleWithVariance(0.0, 0.5);
        double wave = ctx.vertical ? Math.sin(this.currentPhaseRadians) * 0.5 + 0.5 : Math.cos(this.currentPhaseRadians) * 0.5 + 0.5;
        return HitboxAngleUtil.lerpRange(
            this.getEffectiveAngleBounds(ctx, true),
            MathStatisticsUtil.lerp(0.5 - r, 0.5 + r, wave) - offset
        );
    }
}
