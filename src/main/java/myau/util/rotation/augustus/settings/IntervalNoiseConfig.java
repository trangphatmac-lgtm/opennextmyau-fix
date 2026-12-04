package myau.util.rotation.augustus.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import myau.property.properties.FloatProperty;
import myau.util.rotation.augustus.math.MathStatisticsUtil;

public class IntervalNoiseConfig {
    private final PropertyCollector collector;
    private final String baseName;
    private final BooleanSupplier visible;
    private final boolean normalized;
    private final RangeConfig intervalRange;
    private final List<NoiseLayerConfig> layers = new ArrayList<>();
    private FloatProperty sharpness;

    public IntervalNoiseConfig(
        PropertyCollector collector,
        String baseName,
        float defMin,
        float defMax,
        float boundMin,
        float boundMax,
        boolean integerMode,
        boolean normalized,
        BooleanSupplier visible
    ) {
        this.collector = collector;
        this.baseName = baseName;
        this.visible = visible;
        this.normalized = normalized;
        if (integerMode) {
            this.intervalRange = collector.addIntRange(
                baseName,
                Math.round(defMin),
                Math.round(defMax),
                Math.round(boundMin),
                Math.round(boundMax),
                visible
            );
        } else {
            this.intervalRange = collector.addFloatRange(baseName, defMin, defMax, boundMin, boundMax, visible);
        }
    }

    public IntervalNoiseConfig enableSharpness(float defaultSharpness) {
        if (this.sharpness == null) {
            this.sharpness = this.collector.addFloat(this.baseName + "-sharpness", defaultSharpness, 0.5F, 10.0F, this.visible);
        }
        return this;
    }

    public IntervalNoiseConfig addDefaultLayer() {
        return this.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 50.0F, false);
    }

    public IntervalNoiseConfig addLayer(
        String defaultType,
        float defaultStrength,
        float defaultRateOfChange,
        float defaultFrequency,
        float stepDeltaMs,
        boolean useDynamicIntervals
    ) {
        int index = this.layers.size() + 1;
        NoiseLayerConfig layer = new NoiseLayerConfig(
            this.collector,
            this.baseName + "-layer-" + index,
            this.visible,
            () -> this.layers.size() > 1,
            useDynamicIntervals,
            defaultType,
            defaultStrength,
            defaultRateOfChange,
            defaultFrequency,
            stepDeltaMs
        );
        this.layers.add(layer);
        return this;
    }

    public RangeConfig getIntervalRange() {
        return this.intervalRange;
    }

    public List<NoiseLayerConfig> getLayers() {
        return this.layers;
    }

    public void stepLayers() {
        for (NoiseLayerConfig layer : this.layers) {
            layer.step();
        }
    }

    public void setPhasePosition(float phasePosition) {
        for (NoiseLayerConfig layer : this.layers) {
            layer.setPhasePosition(phasePosition);
        }
    }

    public double sample() {
        return this.sampleWithOffset(0.0F);
    }

    public double sampleWithOffset(float offset) {
        double weightedSum = 0.0;
        double weightTotal = 0.0;
        for (NoiseLayerConfig layer : this.layers) {
            double eff = layer.getEffectiveStrength();
            if (eff != 0.0) {
                weightedSum += layer.sampleAt(layer.getPhaseOffset() + offset) * eff;
                weightTotal += eff;
            }
        }
        if (weightTotal == 0.0) {
            return 0.0;
        }
        double t = weightedSum / weightTotal * 0.5 + 0.5;
        if (this.sharpness != null) {
            t = Math.pow(t, (double) this.sharpness.getValue());
        }
        double value = MathStatisticsUtil.lerp(this.intervalRange.getMinValue(true), this.intervalRange.getMaxValue(true), t);
        if (this.normalized) {
            value /= this.intervalRange.getMaximumBound();
        }
        return value;
    }
}
