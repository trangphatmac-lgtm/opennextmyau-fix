package myau.module.modules;

import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.TickEvent;
import myau.mixin.IAccessorKeyBinding;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.PercentProperty;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Items;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;

public class AutoGapple extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final int EAT_DURATION_TICKS = 32;

    public final PercentProperty healthPercentage = new PercentProperty("Health-Percent", 50);
    public final BooleanProperty eatInCombat = new BooleanProperty("Eat-In-Combat", false);

    private boolean isEating = false;
    private int eatTickCount = 0;
    private int originalHotbarSlot = -1;

    public AutoGapple() {
        super("Gapple", false, 0, false);
    }

    @Override
    public void onEnabled() {
        this.isEating = false;
        this.eatTickCount = 0;
        this.originalHotbarSlot = -1;
        super.onEnabled();
    }

    @Override
    public void onDisabled() {
        if (this.isEating) {
            ((IAccessorKeyBinding) mc.gameSettings.keyBindUseItem).setPressed(false);
        }
        this.isEating = false;
        this.eatTickCount = 0;
        this.originalHotbarSlot = -1;
        super.onDisabled();
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        if (this.isEating) {
            ItemStack heldItem = mc.thePlayer.getHeldItem();
            if (heldItem == null || heldItem.getItem() != Items.golden_apple) {
                ((IAccessorKeyBinding) mc.gameSettings.keyBindUseItem).setPressed(false);
                this.isEating = false;

                if (this.originalHotbarSlot != -1 && mc.thePlayer.inventory.currentItem != this.originalHotbarSlot) {
                    mc.thePlayer.inventory.currentItem = this.originalHotbarSlot;
                    mc.playerController.updateController();
                }
                this.originalHotbarSlot = -1;
                this.eatTickCount = 0;
                return;
            }

            this.eatTickCount++;

            if (this.eatTickCount >= EAT_DURATION_TICKS) {
                ((IAccessorKeyBinding) mc.gameSettings.keyBindUseItem).setPressed(false);
                this.isEating = false;

                if (this.originalHotbarSlot != -1 && mc.thePlayer.inventory.currentItem != this.originalHotbarSlot) {
                    mc.thePlayer.inventory.currentItem = this.originalHotbarSlot;
                    mc.playerController.updateController();
                }
                this.originalHotbarSlot = -1;
                this.eatTickCount = 0;
            }
            return;
        }

        if (!this.eatInCombat.getValue() && Myau.packetStateTracker.isInCombat()) {
            return;
        }

        float currentHealth = mc.thePlayer.getHealth();
        float maxHealth = mc.thePlayer.getMaxHealth();
        float healthPercent = (currentHealth / maxHealth) * 100.0F;

        if (healthPercent <= this.healthPercentage.getValue().floatValue()) {
            int gappleSlot = this.findGappleInHotbar();
            if (gappleSlot != -1) {
                this.originalHotbarSlot = mc.thePlayer.inventory.currentItem;
                mc.thePlayer.inventory.currentItem = gappleSlot;
                mc.playerController.updateController();

                ((IAccessorKeyBinding) mc.gameSettings.keyBindUseItem).setPressed(true);
                this.isEating = true;
                this.eatTickCount = 0;
            }
        }
    }

    private int findGappleInHotbar() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            if (stack != null && stack.getItem() instanceof ItemFood) {
                if (stack.getItem() == Items.golden_apple) {
                    return i;
                }
            }
        }
        return -1;
    }
}
