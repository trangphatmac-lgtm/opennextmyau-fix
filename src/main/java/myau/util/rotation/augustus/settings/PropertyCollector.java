package myau.util.rotation.augustus.settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import myau.property.Property;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.property.properties.ModeProperty;

public class PropertyCollector {
    private final List<Property<?>> properties = new ArrayList<>();
    private final Set<String> normalizedNames = new HashSet<>();
    private final Map<String, Runnable> changeCallbacks = new HashMap<>();

    public <P extends Property<?>> P register(P property) {
        String norm = normalize(property.getName());
        if (!this.normalizedNames.add(norm)) {
            throw new IllegalStateException("Duplicate KillAura property name: " + property.getName());
        }
        this.properties.add(property);
        return property;
    }

    public void onChanged(String propertyName, Runnable callback) {
        String norm = normalize(propertyName);
        Runnable existing = this.changeCallbacks.get(norm);
        if (existing == null) {
            this.changeCallbacks.put(norm, callback);
        } else {
            this.changeCallbacks.put(norm, () -> {
                existing.run();
                callback.run();
            });
        }
    }

    public void notifyChanged(String propertyName) {
        Runnable callback = this.changeCallbacks.get(normalize(propertyName));
        if (callback != null) {
            callback.run();
        }
    }

    public BooleanProperty addBoolean(String name, boolean defaultValue, BooleanSupplier visible) {
        return this.register(new BooleanProperty(name, defaultValue, visible));
    }

    public FloatProperty addFloat(String name, float defaultValue, float min, float max, BooleanSupplier visible) {
        return this.register(new FloatProperty(name, defaultValue, min, max, visible));
    }

    public IntProperty addInt(String name, int defaultValue, int min, int max, BooleanSupplier visible) {
        return this.register(new IntProperty(name, defaultValue, min, max, visible));
    }

    public ModeProperty addMode(String name, int defaultIndex, String[] modes, BooleanSupplier visible) {
        return this.register(new ModeProperty(name, defaultIndex, modes, visible));
    }

    public RangeConfig addFloatRange(
        String baseName,
        float defMin,
        float defMax,
        float boundMin,
        float boundMax,
        BooleanSupplier visible
    ) {
        return RangeConfig.createFloat(this, baseName + "-min", baseName + "-max", defMin, defMax, boundMin, boundMax, visible);
    }

    public RangeConfig addNamedFloatRange(
        String minName,
        String maxName,
        float defMin,
        float defMax,
        float boundMin,
        float boundMax,
        BooleanSupplier visible
    ) {
        return RangeConfig.createFloat(this, minName, maxName, defMin, defMax, boundMin, boundMax, visible);
    }

    public RangeConfig addIntRange(
        String baseName,
        int defMin,
        int defMax,
        int boundMin,
        int boundMax,
        BooleanSupplier visible
    ) {
        return RangeConfig.createInt(this, baseName + "-min", baseName + "-max", defMin, defMax, boundMin, boundMax, visible);
    }

    public RandomizedRangeConfig addRandomizedFloatRange(
        String baseName,
        float defMin,
        float defMax,
        float boundMin,
        float boundMax,
        boolean withNotInARow,
        BooleanSupplier visible
    ) {
        return RandomizedRangeConfig.createFloat(this, baseName, defMin, defMax, boundMin, boundMax, withNotInARow, visible);
    }

    public RandomizedRangeConfig addRandomizedIntRange(
        String baseName,
        int defMin,
        int defMax,
        int boundMin,
        int boundMax,
        boolean withNotInARow,
        BooleanSupplier visible
    ) {
        return RandomizedRangeConfig.createInt(this, baseName, defMin, defMax, boundMin, boundMax, withNotInARow, visible);
    }

    public List<Property<?>> getProperties() {
        return this.properties;
    }

    public static BooleanSupplier and(BooleanSupplier a, BooleanSupplier b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return () -> a.getAsBoolean() && b.getAsBoolean();
    }

    private static String normalize(String name) {
        return name.replace("-", "").toLowerCase(Locale.ROOT);
    }
}
