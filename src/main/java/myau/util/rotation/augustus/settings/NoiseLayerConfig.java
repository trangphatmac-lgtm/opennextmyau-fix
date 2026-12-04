package myau.util.rotation.augustus.settings;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import myau.property.properties.FloatProperty;
import myau.property.properties.ModeProperty;
import myau.util.rotation.augustus.math.SimplexNoise;

public class NoiseLayerConfig {
    private static final String[] NOISE_TYPES = new String[]{"Noise", "Sinus"};

    private final ModeProperty type;
    private final FloatProperty strength;
    private final BooleanSupplier multiLayerCheck;
    private final boolean useDynamicIntervals;
    private final FloatProperty rateOfChange;
    private final FloatProperty frequency;
    private final IntervalNoiseConfig dynamicRateOfChange;
    private final IntervalNoiseConfig dynamicFrequency;

    private float stepDeltaMs;
    private float phaseOffset;
    private float phasePosition;

    public NoiseLayerConfig(
        PropertyCollector collector,
        String baseName,
        BooleanSupplier parentVisible,
        BooleanSupplier multiLayerCheck,
        boolean useDynamicIntervals,
        String defaultType,
        float defaultStrength,
        float defaultRateOfChange,
        float defaultFrequency,
        float stepDeltaMs
    ) {
        this.multiLayerCheck = multiLayerCheck;
        this.useDynamicIntervals = useDynamicIntervals;
        this.stepDeltaMs = stepDeltaMs;
        this.phaseOffset = (float) ThreadLocalRandom.current().nextDouble();
        this.phasePosition = 0.0F;

        int defaultTypeIdx = "Sinus".equalsIgnoreCase(defaultType) ? 1 : 0;
        this.type = collector.addMode(baseName + "-type", defaultTypeIdx, NOISE_TYPES, parentVisible);
        this.strength = collector.addFloat(
            baseName + "-strength",
            defaultStrength,
            0.0F,
            100.0F,
            PropertyCollector.and(parentVisible, multiLayerCheck)
        );

        BooleanSupplier isNoiseVisible = PropertyCollector.and(parentVisible, this::isNoiseMode);
        BooleanSupplier isSinusVisible = PropertyCollector.and(parentVisible, this::isSinusMode);

        if (useDynamicIntervals) {
            this.rateOfChange = null;
            this.frequency = null;
            this.dynamicRateOfChange = new IntervalNoiseConfig(
                collector,
                baseName + "-rate-of-change",
                defaultRateOfChange,
                defaultRateOfChange,
                0.1F,
                25.0F,
                false,
                false,
                isNoiseVisible
            );
            this.dynamicRateOfChange.enableSharpness(1.0F);
            this.dynamicRateOfChange.addDefaultLayer();

            this.dynamicFrequency = new IntervalNoiseConfig(
                collector,
                baseName + "-frequency",
                defaultFrequency,
                defaultFrequency,
                0.1F,
                25.0F,
                false,
                false,
                isSinusVisible
            );
            this.dynamicFrequency.enableSharpness(1.0F);
            this.dynamicFrequency.addDefaultLayer();
        } else {
            this.dynamicRateOfChange = null;
            this.dynamicFrequency = null;
            this.rateOfChange = collector.addFloat(baseName + "-rate-of-change", defaultRateOfChange, 0.1F, 25.0F, isNoiseVisible);
            this.frequency = collector.addFloat(baseName + "-frequency", defaultFrequency, 0.1F, 10.0F, isSinusVisible);
        }
    }

    public boolean isNoiseMode() {
        return this.type.getValue() == 0;
    }

    public boolean isSinusMode() {
        return this.type.getValue() == 1;
    }

    public float getPhaseOffset() {
        return this.phaseOffset;
    }

    public void setPhaseOffset(float phaseOffset) {
        this.phaseOffset = phaseOffset;
    }

    public void setPhasePosition(float phasePosition) {
        this.phasePosition = phasePosition;
    }

    public void setStepDeltaMs(float stepDeltaMs) {
        this.stepDeltaMs = stepDeltaMs;
    }

    public double getEffectiveStrength() {
        if (!this.multiLayerCheck.getAsBoolean()) {
            return 1.0;
        }
        return (double) this.strength.getValue();
    }

    public void step() {
        if (this.useDynamicIntervals) {
            if (this.isNoiseMode()) {
                this.dynamicRateOfChange.stepLayers();
                this.phasePosition += (float) this.dynamicRateOfChange.sample() * this.stepDeltaMs / 4000.0F;
            } else {
                this.dynamicFrequency.stepLayers();
                this.phasePosition += (float) this.dynamicFrequency.sample() * this.stepDeltaMs / 1000.0F;
            }
        } else if (this.isNoiseMode()) {
            this.phasePosition += this.rateOfChange.getValue() * this.stepDeltaMs / 4000.0F;
        } else {
            this.phasePosition += this.frequency.getValue() * (this.stepDeltaMs / 1000.0F);
            this.phasePosition %= 1.0F;
        }
    }

    public void advanceByMillis(long deltaMs) {
        if (this.useDynamicIntervals) {
            if (this.isNoiseMode()) {
                this.dynamicRateOfChange.stepLayers();
                this.phasePosition += (float) this.dynamicRateOfChange.sample() * (float) deltaMs / 4000.0F;
            } else {
                this.dynamicFrequency.stepLayers();
                this.phasePosition += (float) this.dynamicFrequency.sample() * (float) deltaMs / 1000.0F;
            }
        } else if (this.isNoiseMode()) {
            this.phasePosition += this.rateOfChange.getValue() * (float) deltaMs / 4000.0F;
        } else {
            this.phasePosition += this.frequency.getValue() * ((float) deltaMs / 1000.0F);
            this.phasePosition %= 1.0F;
        }
    }

    public double sampleAt(float offset) {
        if (this.isNoiseMode()) {
            return (double) SimplexNoise.noise(this.phasePosition, offset);
        }
        return Math.sin((double) (this.phasePosition * 2.0F) * Math.PI + (double) offset);
    }

    public double sample() {
        return this.sampleAt(this.phaseOffset);
    }
}
