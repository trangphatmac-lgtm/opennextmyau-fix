package myau.util.rotation.augustus.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import myau.property.properties.FloatProperty;

public class VarianceNoiseConfig {
    private final PropertyCollector collector;
    private final String baseName;
    private final BooleanSupplier visible;
    private final boolean normalized;
    private final List<NoiseLayerConfig> layers = new ArrayList<>();
    private FloatProperty strengthSetting;
    private FloatProperty varianceSetting;
    private double varianceMaxBound = 100.0;

    public VarianceNoiseConfig(
        PropertyCollector collector,
        String baseName,
        boolean normalized,
        BooleanSupplier visible
    ) {
        this.collector = collector;
        this.baseName = baseName;
        this.normalized = normalized;
        this.visible = visible;
    }

    public VarianceNoiseConfig withStrength(float defVal, float minVal, float maxVal) {
        this.strengthSetting = this.collector.addFloat(this.baseName + "-strength", defVal, minVal, maxVal, this.visible);
        return this;
    }

    public VarianceNoiseConfig withVariance(float defVal, float minVal, float maxVal) {
        this.varianceSetting = this.collector.addFloat(this.baseName + "-variance", defVal, minVal, maxVal, this.visible);
        this.varianceMaxBound = (double) maxVal;
        return this;
    }

    public VarianceNoiseConfig addDefaultLayer() {
        return this.addLayer("Sinus", 0.0F, 1.0F, 1.0F, 50.0F, false);
    }

    public VarianceNoiseConfig addLayer(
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
        return this.sampleWithOffset(this.normalized, 0.0F);
    }

    public double sample(boolean rawNormalized) {
        return this.sampleWithOffset(rawNormalized, 0.0F);
    }

    public double sampleUnitRange() {
        return this.sample(true) * 0.5 + 0.5;
    }

    public double sampleCentered(double center, double halfSpan) {
        return this.sample(true) * halfSpan + center;
    }

    public double sampleWithVariance(double center, double halfSpan) {
        double varScale = this.varianceSetting != null ? (double) this.varianceSetting.getValue() / this.varianceMaxBound : 1.0;
        return (this.sample(true) * halfSpan) * varScale + center;
    }

    public double sampleWithOffset(boolean rawNormalized, float offset) {
        if (this.strengthSetting == null && !rawNormalized) {
            return 0.0;
        }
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
            weightTotal = 1.0;
        }
        double value = weightedSum / weightTotal;
        if (!rawNormalized && this.strengthSetting != null) {
            value *= (double) this.strengthSetting.getValue();
        }
        return value;
    }
}
