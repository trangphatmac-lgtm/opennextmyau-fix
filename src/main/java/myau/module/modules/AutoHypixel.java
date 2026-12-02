package myau.module.modules;

import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.TickEvent;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.util.ChatUtil;
import myau.util.KeyBindUtil;
import myau.util.PacketUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C16PacketClientStatus;
import net.minecraft.potion.Potion;

public class AutoHypixel extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public final BooleanProperty hypixelinv = new BooleanProperty("InvDisabler", true);
    public final BooleanProperty policiesaccept = new BooleanProperty("AutoPolicies", true);
    public final BooleanProperty policiesacceptsilent = new BooleanProperty("Silent", false, this.policiesaccept::getValue);

    private boolean policiesacceptboolean;

    public AutoHypixel() {
        super("AutoHypixel", false, 0, false);
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        if (this.hypixelinv.getValue() && mc.currentScreen instanceof GuiInventory) {
            boolean moving = KeyBindUtil.isKeyDown(mc.gameSettings.keyBindForward.getKeyCode())
                    || KeyBindUtil.isKeyDown(mc.gameSettings.keyBindBack.getKeyCode())
                    || KeyBindUtil.isKeyDown(mc.gameSettings.keyBindLeft.getKeyCode())
                    || KeyBindUtil.isKeyDown(mc.gameSettings.keyBindRight.getKeyCode());
            if (mc.thePlayer.isPotionActive(Potion.moveSpeed)) {
                if (mc.thePlayer.ticksExisted % 4 == 0 && moving) {
                    PacketUtil.sendPacket(new C0DPacketCloseWindow(mc.thePlayer.inventoryContainer.windowId));
                } else if (mc.thePlayer.ticksExisted % 4 == 1 && moving) {
                    PacketUtil.sendPacket(new C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT));
                }
            } else {
                if (mc.thePlayer.ticksExisted % 3 == 0 && moving) {
                    PacketUtil.sendPacket(new C0DPacketCloseWindow(mc.thePlayer.inventoryContainer.windowId));
                } else if (mc.thePlayer.ticksExisted % 3 == 1 && moving) {
                    PacketUtil.sendPacket(new C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT));
                }
            }
        }

        if (this.policiesaccept.getValue()
                && mc.getCurrentServerData() != null
                && mc.getCurrentServerData().serverIP != null
                && mc.getCurrentServerData().serverIP.toLowerCase().contains("hypixel")) {
            if (mc.currentScreen instanceof GuiScreenBook) {
                if (!this.policiesacceptboolean) {
                    PacketUtil.sendPacket(new C01PacketChatMessage("/policies accept"));
                    ChatUtil.sendFormatted(String.format("%s&rAutoPolicies", Myau.clientName));
                    if (this.policiesacceptsilent.getValue()) {
                        mc.displayGuiScreen(null);
                    }
                    this.policiesacceptboolean = true;
                }
            } else {
                this.policiesacceptboolean = false;
            }
        }
    }
}
