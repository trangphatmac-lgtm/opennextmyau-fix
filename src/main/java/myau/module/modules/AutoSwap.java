package myau.module.modules;

import java.util.Arrays;
import java.util.List;
import myau.event.EventTarget;
import myau.event.events.TickEvent;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

public class AutoSwap extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private Item lastItem;
    private int lastSlot = -1;

    public final BooleanProperty blocks = new BooleanProperty("blocks", true);
    public final BooleanProperty projectiles = new BooleanProperty("projectiles", true);
    public final BooleanProperty pearls = new BooleanProperty("pearls", true);
    public final BooleanProperty swords = new BooleanProperty("swords", true);
    public final BooleanProperty tools = new BooleanProperty("tools", true);
    public final BooleanProperty resources = new BooleanProperty("resources", true);

    private final List<String> ALLOWED_BLOCKS = Arrays.asList(
            "stone", "grass", "dirt", "planks", "wool", "wood", "glass",
            "leaves", "clay", "cloth", "cobblestone", "sand", "gravel", "netherrack"
    );
    private final List<String> PROJECTILES = Arrays.asList("egg", "snowball", "ender_pearl", "fireball");
    private final List<String> PEARLS = Arrays.asList("pearl", "ender_pearl");
    private final List<String> SWORDS = Arrays.asList("sword", "axe");
    private final List<String> TOOLS = Arrays.asList("rod", "pickaxe", "axe", "shovel", "hoe", "flint_and_steel");
    private final List<String> RESOURCES = Arrays.asList("265", "266", "388", "264", "diamond", "gold", "iron", "emerald");

    public AutoSwap() {
        super("AutoSwap", false, 0);
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!this.isEnabled()) {
            return;
        }

        if (mc.theWorld == null || mc.thePlayer == null) {
            return;
        }

        if (mc.currentScreen != null) {
            return;
        }

        int slot = mc.thePlayer.inventory.currentItem;
        ItemStack held = mc.thePlayer.inventory.getStackInSlot(slot);

        if (this.lastItem != null && slot == this.lastSlot && (held == null || held.stackSize < 1)) {
            this.swapItem(this.lastItem);
        }

        this.lastItem = held != null ? held.getItem() : null;
        this.lastSlot = slot;
    }

    private void swapItem(Item lastItem) {
        if (lastItem == null) {
            return;
        }

        String lastId = lastItem.getUnlocalizedName().toLowerCase();
        boolean isBlock = lastItem instanceof ItemBlock;
        int current = mc.thePlayer.inventory.currentItem;
        List<String> category = null;

        if (!isBlock) {
            if (this.projectiles.getValue() && this.containsAny(lastId, PROJECTILES) && !lastId.contains("leggings")) {
                category = PROJECTILES;
            } else if (this.pearls.getValue() && this.containsAny(lastId, PEARLS)) {
                category = PEARLS;
            } else if (this.swords.getValue() && this.containsAny(lastId, SWORDS)) {
                category = SWORDS;
            } else if (this.tools.getValue() && this.containsAny(lastId, TOOLS)) {
                category = TOOLS;
            } else if (this.resources.getValue() && this.containsAny(lastId, RESOURCES)) {
                category = RESOURCES;
            }
        }

        for (int offset = 1; offset <= 9; ++offset) {
            int i = (current + offset) % 9;
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);

            if (stack != null && stack.stackSize >= 1) {
                Item item = stack.getItem();
                String id = item.getUnlocalizedName().toLowerCase();

                if (item == lastItem) {
                    mc.thePlayer.inventory.currentItem = i;
                    return;
                }

                if (isBlock && this.blocks.getValue() && this.isValidBlock(stack)) {
                    mc.thePlayer.inventory.currentItem = i;
                    return;
                }

                if (category != null) {
                    if (this.containsAny(id, category) && !id.contains("leggings")) {
                        mc.thePlayer.inventory.currentItem = i;
                        return;
                    }
                }
            }
        }
    }

    private boolean isValidBlock(ItemStack stack) {
        if (!this.blocks.getValue()) {
            return false;
        }

        if (!(stack.getItem() instanceof ItemBlock)) {
            return false;
        }

        String id = stack.getItem().getUnlocalizedName().toLowerCase();
        return this.containsAny(id, ALLOWED_BLOCKS);
    }

    private boolean containsAny(String str, List<String> items) {
        for (String item : items) {
            if (str.contains(item)) {
                return true;
            }
        }
        return false;
    }
}
