package myau.util.rotation.augustus.unoise3;

import myau.property.properties.BooleanProperty;
import myau.property.properties.IntProperty;
import myau.util.rotation.augustus.math.StatisticalSampleBuffer;
import myau.util.rotation.augustus.settings.IntervalNoiseConfig;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;

public class RotationOvershootController {
    private final IntervalNoiseConfig missStrength;
    private final IntProperty bufferSize;
    private final RandomizedRangeConfig maxMissDegrees;
    private final RandomizedRangeConfig suppressionTime;
    private final BooleanProperty applyMissCalcCorrectly;
    public final BooleanProperty applyOvershootToMouseSpeed;

    private StatisticalSampleBuffer missDeltaBuffer;
    private int suppressionTicks = 0;

    public RotationOvershootController(UNoise3SettingContext parentCtx, String axisSuffix) {
        UNoise3SettingContext ctx = parentCtx.child(axisSuffix);
        PropertyCollector collector = ctx.getCollector();

        this.missStrength = new IntervalNoiseConfig(
            collector, ctx.key("miss-strength"), 0.0F, 0.0F, -1.0F, 1.0F, false, false, ctx.getVisibility()
        );
        this.missStrength.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 16.6F, false);
        this.missStrength.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 16.6F, false);
        this.missStrength.enableSharpness(1.0F);

        this.bufferSize = collector.addInt(ctx.key("buffer-size"), 10, 2, 30, ctx.getVisibility());
        this.maxMissDegrees = collector.addRandomizedFloatRange(ctx.key("max-miss-degrees"), 5.0F, 6.0F, 0.1F, 30.0F, true, ctx.getVisibility());
        this.suppressionTime = collector.addRandomizedIntRange(ctx.key("suppression-time"), 0, 0, 0, 40, true, ctx.getVisibility());
        this.applyMissCalcCorrectly = collector.addBoolean(ctx.key("apply-miss-calculation-correctly"), false, ctx.getVisibility());
        this.applyOvershootToMouseSpeed = collector.addBoolean(ctx.key("apply-overshoot-to-mouse-speed"), false, ctx.getVisibility());
    }

    public boolean shouldApplyToMouseSpeed() {
        return this.applyOvershootToMouseSpeed.getValue();
    }

    public double computeOvershootMultiplier(double delta) {
        this.missStrength.stepLayers();
        int targetBuf = Math.max(2, this.bufferSize.getValue());
        if (this.missDeltaBuffer == null || this.missDeltaBuffer.getMaxSize() != targetBuf) {
            this.missDeltaBuffer = new StatisticalSampleBuffer(targetBuf);
        }

        if (this.suppressionTicks > 0) {
            this.suppressionTicks--;
            return 1.0;
        }

        double mult = this.missStrength.sample() + 1.0;
        double err = (delta - mult * delta) * 0.15;
        this.missDeltaBuffer.add(err);
        double accum = this.applyMissCalcCorrectly.getValue()
            ? Math.abs(this.missDeltaBuffer.sum())
            : this.missDeltaBuffer.sum();
        if (accum >= this.maxMissDegrees.getLastValue()) {
            this.missDeltaBuffer.clear();
            this.maxMissDegrees.nextValue(true);
            this.suppressionTicks = this.suppressionTime.nextInt(true);
            if (this.suppressionTicks > 0) {
                return 1.0;
            }
        }
        return mult;
    }
}
