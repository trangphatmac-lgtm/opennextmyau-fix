package myau.util.rotation.augustus.unoise3;

import java.util.function.BooleanSupplier;
import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import net.minecraft.client.Minecraft;

public class UNoise3RandomForceTicker {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public int interpolationDuration = 1;
    public int elapsedTicks = 0;
    public int lastRegenTick = 0;
    private int ticksUntilRegen = 0;

    private RandomizedRangeConfig regenDelaySetting;
    private BooleanProperty syncInterpolationSetting;
    private RandomizedRangeConfig interpolationDurationSetting;

    public void initSettings(UNoise3SettingContext ctx, BooleanSupplier extraVisible) {
        PropertyCollector collector = ctx.getCollector();
        BooleanSupplier vis = PropertyCollector.and(ctx.getVisibility(), extraVisible);
        this.regenDelaySetting = collector.addRandomizedIntRange(ctx.key("regeneration-delay"), 1, 5, 1, 20, false, vis);
        this.syncInterpolationSetting = collector.addBoolean(ctx.key("synchronize-interpolation"), false, vis);
        this.interpolationDurationSetting = collector.addRandomizedIntRange(
            ctx.key("interpolation-duration"),
            1,
            5,
            1,
            20,
            false,
            PropertyCollector.and(vis, () -> !this.syncInterpolationSetting.getValue())
        );
    }

    public void tick() {
        if (this.ticksUntilRegen == 0) {
            this.lastRegenTick = mc != null && mc.thePlayer != null ? mc.thePlayer.ticksExisted : 0;
            this.ticksUntilRegen = Math.max(1, this.regenDelaySetting.nextInt(true));
            this.elapsedTicks = 0;
            this.interpolationDuration = Math.max(1, this.interpolationDurationSetting.nextInt(true));
            if (this.syncInterpolationSetting.getValue()) {
                this.interpolationDuration = this.ticksUntilRegen;
            }
        }
        this.ticksUntilRegen--;
        this.elapsedTicks++;
    }
}
