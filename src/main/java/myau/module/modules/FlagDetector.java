package myau.module.modules;

import myau.event.EventTarget;
import myau.event.events.ReceivePacketEvent;
import myau.module.Module;
import myau.util.ChatUtil;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;

public class FlagDetector extends Module {
    public FlagDetector() {
        super("FlagDetector", false, 0, true);
    }

    @EventTarget
    public void onPacket(ReceivePacketEvent event) {
        if (!this.isEnabled()) {
            return;
        }

        if (event.getPacket() instanceof S08PacketPlayerPosLook) {
            ChatUtil.sendFormatted("&7[&cFlagDetector&7] &fServer flag detected (Lagback)!");
        }
    }
}
