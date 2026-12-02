package myau.module.modules;

import java.util.concurrent.ConcurrentLinkedQueue;
import myau.event.EventTarget;
import myau.event.events.LoadWorldEvent;
import myau.event.events.SendPacketEvent;
import myau.event.events.UpdateEvent;
import myau.module.Module;
import myau.property.properties.IntProperty;
import myau.util.PacketUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Packet;

public class FakeLag extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public final IntProperty delay = new IntProperty("delay-ms", 200, 50, 5000);

    private final ConcurrentLinkedQueue<PacketData> packetQueue = new ConcurrentLinkedQueue<>();
    private boolean isDispatching = false;

    public FakeLag() {
        super("FakeLag", false, 0);
    }

    @Override
    public void onEnabled() {
        this.packetQueue.clear();
        this.isDispatching = false;
    }

    @Override
    public void onDisabled() {
        this.isDispatching = true;
        try {
            while (!this.packetQueue.isEmpty()) {
                PacketData data = this.packetQueue.poll();
                if (data != null && mc.getNetHandler() != null) {
                    PacketUtil.sendPacket(data.packet);
                }
            }
        } finally {
            this.isDispatching = false;
        }
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        this.packetQueue.clear();
        this.isDispatching = false;
    }

    @EventTarget
    public void onSendPacket(SendPacketEvent event) {
        if (!this.isEnabled() || this.isDispatching || event.isCancelled()) {
            return;
        }

        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        Packet<?> packet = event.getPacket();
        event.setCancelled(true);
        this.packetQueue.add(new PacketData(packet, System.currentTimeMillis()));
    }

    @EventTarget
    public void onUpdate(UpdateEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.getNetHandler() == null) {
            return;
        }

        long currentTime = System.currentTimeMillis();
        long delayTime = this.delay.getValue();

        if (this.packetQueue.isEmpty()) {
            return;
        }

        while (!this.packetQueue.isEmpty()) {
            PacketData data = this.packetQueue.peek();
            if (data != null && currentTime - data.timestamp >= delayTime) {
                this.packetQueue.poll();
                this.isDispatching = true;
                try {
                    PacketUtil.sendPacket(data.packet);
                } finally {
                    this.isDispatching = false;
                }
            } else {
                break;
            }
        }
    }

    private static class PacketData {
        private final Packet<?> packet;
        private final long timestamp;

        public PacketData(Packet<?> packet, long timestamp) {
            this.packet = packet;
            this.timestamp = timestamp;
        }
    }
}
