package myau.util.rotation.augustus.settings;

import java.util.function.BooleanSupplier;
import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.math.AugustusRandom;

public class RandomizedRangeConfig {
    private final RangeConfig range;
    private final BooleanProperty notInARow;
    private final boolean integerMode;
    private int lastIntValue;
    private double lastDoubleValue;

    private RandomizedRangeConfig(
        PropertyCollector collector,
        RangeConfig range,
        BooleanProperty notInARow,
        boolean integerMode
    ) {
        this.range = range;
        this.notInARow = notInARow;
        this.integerMode = integerMode;
        range.onChange(collector, this::nextValue);
        this.nextValue();
    }

    public static RandomizedRangeConfig createFloat(
        PropertyCollector collector,
        String baseName,
        float defMin,
        float defMax,
        float boundMin,
        float boundMax,
        boolean withNotInARow,
        BooleanSupplier visible
    ) {
        RangeConfig range = collector.addFloatRange(baseName, defMin, defMax, boundMin, boundMax, visible);
        BooleanProperty niar = withNotInARow ? collector.addBoolean(baseName + "-not-in-a-row", false, visible) : null;
        return new RandomizedRangeConfig(collector, range, niar, false);
    }

    public static RandomizedRangeConfig createInt(
        PropertyCollector collector,
        String baseName,
        int defMin,
        int defMax,
        int boundMin,
        int boundMax,
        boolean withNotInARow,
        BooleanSupplier visible
    ) {
        RangeConfig range = collector.addIntRange(baseName, defMin, defMax, boundMin, boundMax, visible);
        BooleanProperty niar = withNotInARow ? collector.addBoolean(baseName + "-not-in-a-row", false, visible) : null;
        return new RandomizedRangeConfig(collector, range, niar, true);
    }

    public double getMinValue() {
        return this.range.getMinValue();
    }

    public double getMaxValue() {
        return this.range.getMaxValue();
    }

    public double getMinValue(boolean clamped) {
        return this.range.getMinValue(clamped);
    }

    public double getMaxValue(boolean clamped) {
        return this.range.getMaxValue(clamped);
    }

    public double nextValue() {
        return this.nextValue(false);
    }

    public double nextValue(boolean clamped) {
        return this.integerMode ? (double) this.nextInt(clamped) : this.nextDouble(clamped);
    }

    public int nextInt() {
        return this.nextInt(false);
    }

    public int nextInt(boolean clamped) {
        int min = (int) this.range.getMinValue(clamped);
        int max = (int) this.range.getMaxValue(clamped);
        int value = AugustusRandom.nextInt(min, max);
        boolean avoidRepeat = this.notInARow != null && this.notInARow.getValue() && min != max && value == this.lastIntValue;
        for (int i = 0; i < 30 && avoidRepeat && value == this.lastIntValue; i++) {
            value = AugustusRandom.nextInt(min, max);
        }
        this.lastIntValue = value;
        return value;
    }

    public double nextDouble() {
        return this.nextDouble(false);
    }

    public double nextDouble(boolean clamped) {
        double min = this.range.getMinValue(clamped);
        double max = this.range.getMaxValue(clamped);
        double value = AugustusRandom.nextDouble(min, max);
        boolean avoidRepeat = this.notInARow != null && this.notInARow.getValue() && min != max && value == this.lastDoubleValue;
        for (int i = 0; i < 30 && avoidRepeat && value == this.lastDoubleValue; i++) {
            value = AugustusRandom.nextDouble(min, max);
        }
        this.lastDoubleValue = value;
        return value;
    }

    public int getLastIntValue() {
        return this.lastIntValue;
    }

    public double getLastValue() {
        return this.integerMode ? (double) this.lastIntValue : this.lastDoubleValue;
    }

    public void setLastValue(double value) {
        if (this.integerMode) {
            this.lastIntValue = (int) value;
        } else {
            this.lastDoubleValue = value;
        }
    }
}
