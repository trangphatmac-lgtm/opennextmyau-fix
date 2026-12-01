package myau.module.modules.scaffold2;

import myau.mixin.IAccessorPlayerControllerMP;
import net.minecraft.client.Minecraft;

public final class SilentHotbar {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private Integer enforcedSlot = null;
    private int clientsideSlot = -1;
    private int ticksUntilReset = 0;
    private int ticksSinceEnforce = 0;

    public boolean isEnforced() {
        return this.enforcedSlot != null;
    }

    public int getClientsideSlot() {
        if (this.enforcedSlot != null && this.clientsideSlot >= 0 && this.clientsideSlot < 9) {
            return this.clientsideSlot;
        }
        return mc.thePlayer == null ? 0 : mc.thePlayer.inventory.currentItem;
    }

    public int getServerSlot() {
        if (this.enforcedSlot != null) {
            return this.enforcedSlot;
        }
        return mc.thePlayer == null ? 0 : mc.thePlayer.inventory.currentItem;
    }

    public void setClientsideSlot(int slot) {
        if (slot >= 0 && slot < 9) {
            this.clientsideSlot = slot;
        }
    }

    public boolean enforce(int slot, int resetDelayTicks) {
        if (slot < 0 || slot >= 9 || mc.thePlayer == null) {
            return false;
        }
        int realClientSlot = this.getClientsideSlot();
        this.clientsideSlot = realClientSlot;
        this.enforcedSlot = slot;
        this.ticksUntilReset = Math.max(0, resetDelayTicks);
        this.ticksSinceEnforce = 0;
        if (mc.thePlayer.inventory.currentItem != slot) {
            mc.thePlayer.inventory.currentItem = slot;
        }
        if (mc.playerController != null) {
            ((IAccessorPlayerControllerMP) mc.playerController).callSyncCurrentPlayItem();
        }
        return true;
    }

    public void release() {
        if (this.enforcedSlot != null) {
            int restore = this.clientsideSlot;
            this.enforcedSlot = null;
            this.ticksSinceEnforce = 0;
            if (mc.thePlayer != null && restore >= 0 && restore < 9) {
                mc.thePlayer.inventory.currentItem = restore;
            }
        }
    }

    public void onTickStart() {
        if (this.enforcedSlot != null) {
            if (this.ticksSinceEnforce >= this.ticksUntilReset) {
                this.release();
            } else {
                this.ticksSinceEnforce++;
                if (mc.thePlayer != null && mc.thePlayer.inventory.currentItem != this.enforcedSlot) {
                    this.clientsideSlot = mc.thePlayer.inventory.currentItem;
                    mc.thePlayer.inventory.currentItem = this.enforcedSlot;
                }
            }
        }
    }

    public void onWorldLoad() {
        this.enforcedSlot = null;
        this.clientsideSlot = -1;
        this.ticksSinceEnforce = 0;
    }
}
