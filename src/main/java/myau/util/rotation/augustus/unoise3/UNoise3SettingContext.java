package myau.util.rotation.augustus.unoise3;

import java.util.function.BooleanSupplier;
import myau.util.rotation.augustus.settings.PropertyCollector;

public class UNoise3SettingContext {
    private final PropertyCollector collector;
    private final String prefix;
    private final BooleanSupplier visibility;
    private final UNoise3PointSelector pointSelector;

    public UNoise3SettingContext(PropertyCollector collector, String prefix, BooleanSupplier visibility) {
        this(collector, prefix, visibility, null);
    }

    public UNoise3SettingContext(
        PropertyCollector collector,
        String prefix,
        BooleanSupplier visibility,
        UNoise3PointSelector pointSelector
    ) {
        this.collector = collector;
        this.prefix = prefix;
        this.visibility = visibility != null ? visibility : () -> true;
        this.pointSelector = pointSelector;
    }

    public PropertyCollector getCollector() {
        return this.collector;
    }

    public String getPrefix() {
        return this.prefix;
    }

    public String key(String suffix) {
        if (this.prefix == null || this.prefix.isEmpty()) {
            return suffix;
        }
        return this.prefix + "-" + suffix;
    }

    public BooleanSupplier getVisibility() {
        return this.visibility;
    }

    public UNoise3PointSelector getPointSelector() {
        return this.pointSelector;
    }

    public UNoise3SettingContext child(String segment) {
        return new UNoise3SettingContext(this.collector, this.key(segment), this.visibility, this.pointSelector);
    }

    public UNoise3SettingContext child(String segment, BooleanSupplier extraVisibility) {
        return new UNoise3SettingContext(
            this.collector,
            this.key(segment),
            PropertyCollector.and(this.visibility, extraVisibility),
            this.pointSelector
        );
    }

    public UNoise3SettingContext withVisibility(BooleanSupplier newVisibility) {
        return new UNoise3SettingContext(this.collector, this.prefix, newVisibility, this.pointSelector);
    }

    public UNoise3SettingContext withExtraVisibility(BooleanSupplier extraVisibility) {
        return new UNoise3SettingContext(
            this.collector,
            this.prefix,
            PropertyCollector.and(this.visibility, extraVisibility),
            this.pointSelector
        );
    }

    public UNoise3SettingContext withPointSelector(UNoise3PointSelector selector) {
        return new UNoise3SettingContext(this.collector, this.prefix, this.visibility, selector);
    }
}
