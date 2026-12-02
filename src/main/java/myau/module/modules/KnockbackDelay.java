package myau.module.modules;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.LoadWorldEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.UpdateEvent;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.IntProperty;
import myau.util.ItemUtil;
import myau.util.PacketUtil;
import myau.util.RandomUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.network.Packet;
import net.minecraft.network.play.INetHandlerPlayClient;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.util.MovingObjectPosition;

public class KnockbackDelay extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public final IntProperty airDelay = new IntProperty("AirDelay", 90, 0, 1000);
    public final IntProperty groundDelay = new IntProperty("GroundDelay", 0, 0, 1000);
    public final IntProperty chance = new IntProperty("Chance", 100, 0, 100);
    public final BooleanProperty realtimeDamage = new BooleanProperty("RealtimeDamage", true);
    public final BooleanProperty requireTarget = new BooleanProperty("RequireTarget", false);
    public final BooleanProperty onlySwords = new BooleanProperty("OnlySwords", false);

    private final Queue<TimedPacket> packets = new ConcurrentLinkedQueue<>();
    private boolean blink;

    public KnockbackDelay() {
        super("KnockbackDelay", false, 0);
    }

    @Override
    public String[] getSuffix() {
        return new String[]{this.airDelay.getValue() + " - " + this.groundDelay.getValue()};
    }

    @Override
    public void onDisabled() {
        this.reset();
    }

    @EventTarget
    public void onUpdate(UpdateEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        if (mc.isSingleplayer() || mc.thePlayer.ticksExisted < 20) {
            return;
        }

        if (mc.currentScreen != null) {
            this.reset();
            return;
        }

        if (!this.shouldActivate()) {
            this.reset();
            return;
        }

        int delay = mc.thePlayer.onGround ? this.groundDelay.getValue() : this.airDelay.getValue();

        if (!this.packets.isEmpty()) {
            this.handle(delay);
        }

        if (mc.thePlayer.hurtTime > 0) {
            this.blink = true;
        } else if (this.packets.isEmpty()) {
            this.blink = false;
        }
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        this.reset();
    }

    @EventTarget(priority = 100)
    public void onReceivePacket(ReceivePacketEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        if (mc.isSingleplayer() || mc.thePlayer.ticksExisted < 20 || event.isCancelled()) {
            return;
        }

        Packet<?> packet = event.getPacket();
        if (PacketUtil.isWorldRenderPacket(packet)) {
            return;
        }

        if (packet instanceof S07PacketRespawn) {
            this.reset();
            return;
        }

        if (this.realtimeDamage.getValue() && packet instanceof S19PacketEntityStatus) {
            S19PacketEntityStatus statusPacket = (S19PacketEntityStatus) packet;
            if (statusPacket.getOpCode() == 2 && statusPacket.getEntity(mc.theWorld) == mc.thePlayer) {
                return;
            }
        }

        if (!this.blink && this.isPlayerKnockbackPacket(packet) && this.shouldActivate()) {
            this.blink = true;
        }

        if (this.blink) {
            event.setCancelled(true);
            this.packets.add(new TimedPacket(packet, System.currentTimeMillis()));
        }
    }

    private boolean isPlayerKnockbackPacket(Packet<?> packet) {
        if (packet instanceof S12PacketEntityVelocity) {
            return ((S12PacketEntityVelocity) packet).getEntityID() == mc.thePlayer.getEntityId();
        }

        if (packet instanceof S27PacketExplosion) {
            S27PacketExplosion explosion = (S27PacketExplosion) packet;
            return explosion.func_149149_c() != 0.0F || explosion.func_149144_d() != 0.0F || explosion.func_149147_e() != 0.0F;
        }

        return false;
    }

    private boolean shouldActivate() {
        if (RandomUtil.nextInt(0, 100) > this.chance.getValue()) {
            return false;
        }

        if (this.requireTarget.getValue() && this.findTarget() == null) {
            return false;
        }

        if (this.onlySwords.getValue() && !ItemUtil.isHoldingSword()) {
            return false;
        }

        return true;
    }

    private void reset() {
        if (!this.blink) {
            return;
        }
        this.blink = false;
        this.flush();
    }

    private void handle(int delay) {
        while (!this.packets.isEmpty()) {
            TimedPacket wrapper = this.packets.peek();
            if (wrapper != null && wrapper.elapsed(delay)) {
                this.packets.poll();
                this.processPacketSilent(wrapper.packet);
            } else {
                break;
            }
        }
    }

    private void flush() {
        TimedPacket wrapper;
        while ((wrapper = this.packets.poll()) != null) {
            this.processPacketSilent(wrapper.packet);
        }
    }

    @SuppressWarnings("unchecked")
    private void processPacketSilent(Packet<?> packet) {
        try {
            if (mc.getNetHandler() != null) {
                ((Packet<INetHandlerPlayClient>) packet).processPacket(mc.getNetHandler());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private Entity findTarget() {
        KillAura ka = (KillAura) Myau.moduleManager.modules.get(KillAura.class);
        if (ka != null && ka.isEnabled() && ka.getTarget() != null) {
            return ka.getTarget();
        }

        if (mc.pointedEntity != null) {
            return mc.pointedEntity;
        }

        if (mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            return mc.objectMouseOver.entityHit;
        }

        return null;
    }

    private static class TimedPacket {
        private final Packet<?> packet;
        private final long time;

        public TimedPacket(Packet<?> packet, long time) {
            this.packet = packet;
            this.time = time;
        }

        public boolean elapsed(int delayMs) {
            return System.currentTimeMillis() - this.time >= delayMs;
        }
    }
}
