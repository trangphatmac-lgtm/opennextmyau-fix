package myau.util.rotation.augustus.settings;

import java.util.function.BooleanSupplier;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import net.minecraft.util.MathHelper;

public class RangeConfig {
    private final boolean integerMode;
    private final FloatProperty minFloat;
    private final FloatProperty maxFloat;
    private final IntProperty minInt;
    private final IntProperty maxInt;
    private final double minBound;
    private final double maxBound;
    private boolean syncing = false;

    private RangeConfig(
        PropertyCollector collector,
        FloatProperty minFloat,
        FloatProperty maxFloat,
        IntProperty minInt,
        IntProperty maxInt,
        double minBound,
        double maxBound
    ) {
        this.integerMode = minInt != null;
        this.minFloat = minFloat;
        this.maxFloat = maxFloat;
        this.minInt = minInt;
        this.maxInt = maxInt;
        this.minBound = minBound;
        this.maxBound = maxBound;

        String minName = this.integerMode ? minInt.getName() : minFloat.getName();
        String maxName = this.integerMode ? maxInt.getName() : maxFloat.getName();
        collector.onChanged(minName, () -> {
            if (!this.syncing && this.getRawMin() > this.getRawMax()) {
                this.syncing = true;
                this.setMaxValue(this.getRawMin());
                this.syncing = false;
            }
        });
        collector.onChanged(maxName, () -> {
            if (!this.syncing && this.getRawMin() > this.getRawMax()) {
                this.syncing = true;
                this.setMinValue(this.getRawMax());
                this.syncing = false;
            }
        });
    }

    public static RangeConfig createFloat(
        PropertyCollector collector,
        String minName,
        String maxName,
        float defMin,
        float defMax,
        float boundMin,
        float boundMax,
        BooleanSupplier visible
    ) {
        FloatProperty minProp = collector.addFloat(minName, defMin, boundMin, boundMax, visible);
        FloatProperty maxProp = collector.addFloat(maxName, defMax, boundMin, boundMax, visible);
        return new RangeConfig(collector, minProp, maxProp, null, null, (double) boundMin, (double) boundMax);
    }

    public static RangeConfig createInt(
        PropertyCollector collector,
        String minName,
        String maxName,
        int defMin,
        int defMax,
        int boundMin,
        int boundMax,
        BooleanSupplier visible
    ) {
        IntProperty minProp = collector.addInt(minName, defMin, boundMin, boundMax, visible);
        IntProperty maxProp = collector.addInt(maxName, defMax, boundMin, boundMax, visible);
        return new RangeConfig(collector, null, null, minProp, maxProp, (double) boundMin, (double) boundMax);
    }

    public boolean isIntegerMode() {
        return this.integerMode;
    }

    public double getRawMin() {
        return this.integerMode ? (double) this.minInt.getValue() : (double) this.minFloat.getValue();
    }

    public double getRawMax() {
        return this.integerMode ? (double) this.maxInt.getValue() : (double) this.maxFloat.getValue();
    }

    public double getMinValue() {
        return this.getMinValue(false);
    }

    public double getMaxValue() {
        return this.getMaxValue(false);
    }

    public double getMinValue(boolean clamped) {
        double v = Math.min(this.getRawMin(), this.getRawMax());
        return clamped ? MathHelper.clamp_double(v, this.minBound, this.maxBound) : v;
    }

    public double getMaxValue(boolean clamped) {
        double v = Math.max(this.getRawMin(), this.getRawMax());
        return clamped ? MathHelper.clamp_double(v, this.minBound, this.maxBound) : v;
    }

    public double getMinimumBound() {
        return this.minBound;
    }

    public double getMaximumBound() {
        return this.maxBound;
    }

    public void setMinValue(double value) {
        double clamped = MathHelper.clamp_double(value, this.minBound, this.maxBound);
        if (this.integerMode) {
            this.minInt.setValue((int) Math.round(clamped));
        } else {
            this.minFloat.setValue((float) clamped);
        }
    }

    public void setMaxValue(double value) {
        double clamped = MathHelper.clamp_double(value, this.minBound, this.maxBound);
        if (this.integerMode) {
            this.maxInt.setValue((int) Math.round(clamped));
        } else {
            this.maxFloat.setValue((float) clamped);
        }
    }

    public void onChange(PropertyCollector collector, Runnable callback) {
        String minName = this.integerMode ? this.minInt.getName() : this.minFloat.getName();
        String maxName = this.integerMode ? this.maxInt.getName() : this.maxFloat.getName();
        collector.onChanged(minName, callback);
        collector.onChanged(maxName, callback);
    }
}
