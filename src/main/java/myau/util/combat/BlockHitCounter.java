package myau.util.combat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import myau.mixin.IAccessorS19PacketEntityStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.DataWatcher.WatchableObject;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S09PacketHeldItemChange;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.potion.Potion;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

public final class BlockHitCounter {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final BlockDebugTracker tracker = new BlockDebugTracker(
        BlockUseTimeline.network()
    );
    private static final Map<Packet<?>, BlockHitCounter.Receipt> arrivals = new LinkedHashMap<>();
    private static final Map<Packet<?>, BlockHitCounter.Receipt> originalReceipts = new LinkedHashMap<>();
    private static final Map<Object, Boolean> applied = new LinkedHashMap<>();
    private static volatile long worldEpoch;
    private static volatile long statsEpoch;
    private static volatile BlockHitCounter.NetworkEstimate network = new BlockHitCounter.NetworkEstimate(
        -1, 0, 0L
    );
    private static long lastSnapshot;
    private static long lastFall = Long.MIN_VALUE;
    private static boolean heldSword;
    private static volatile boolean active;

    static {
        MinecraftForge.EVENT_BUS.register(new FallObservation());
    }

    private BlockHitCounter() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean enabled) {
        if (active != enabled) {
            active = false;
            resetForWorld(false);
            active = enabled;
        }
    }

    private static boolean relevant(Packet<?> p) {
        return p instanceof S0BPacketAnimation
            || p instanceof S19PacketEntityStatus
            || p instanceof S06PacketUpdateHealth
            || p instanceof S1CPacketEntityMetadata
            || p instanceof S27PacketExplosion
            || p instanceof S09PacketHeldItemChange
            || p instanceof S07PacketRespawn;
    }

    private static String signature(Packet<?> p) {
        try {
            if (p instanceof S19PacketEntityStatus) {
                return "hurt:" + ((IAccessorS19PacketEntityStatus) p).getEntityId() + ":" + ((S19PacketEntityStatus)p).getOpCode();
            }

            if (p instanceof S0BPacketAnimation) {
                return "swing:" + ((S0BPacketAnimation)p).getEntityID() + ":" + ((S0BPacketAnimation)p).getAnimationType();
            }

            if (p instanceof S06PacketUpdateHealth) {
                return "health:" + Float.floatToIntBits(((S06PacketUpdateHealth)p).getHealth());
            }

            if (p instanceof S1CPacketEntityMetadata) {
                S1CPacketEntityMetadata m = (S1CPacketEntityMetadata)p;
                String value = "none";
                if (m.func_149376_c() != null) {
                    for (WatchableObject w : m.func_149376_c()) {
                        if (w.getDataValueId() == 17) {
                            value = String.valueOf(w.getObject());
                        }
                    }
                }

                return "absorption:" + m.getEntityId() + ":" + value;
            }

            if (p instanceof S27PacketExplosion) {
                S27PacketExplosion e = (S27PacketExplosion)p;
                return "explosion:" + e.getX() + ":" + e.getY() + ":" + e.getZ() + ":" + e.getStrength();
            }

            if (p instanceof S09PacketHeldItemChange) {
                return "slot:" + ((S09PacketHeldItemChange)p).getHeldItemHotbarIndex();
            }
        } catch (Exception var5) {
        }

        return null;
    }

    public static void onNetworkPacket(Packet<?> packet) {
        onNetworkPacket(packet, System.nanoTime());
    }

    public static void onNetworkPacket(Packet<?> packet, long receivedAt) {
        if (active && relevant(packet)) {
            synchronized (arrivals) {
                if (!active) {
                    return;
                }
                BlockHitCounter.Receipt receipt = originalReceipts.get(packet);
                if (receipt == null) {
                    receipt = new BlockHitCounter.Receipt(receivedAt, packet);
                    originalReceipts.put(packet, receipt);
                }

                arrivals.put(packet, receipt);

                while (arrivals.size() > 512) {
                    arrivals.remove(arrivals.keySet().iterator().next());
                }

                while (originalReceipts.size() > 512) {
                    originalReceipts.remove(originalReceipts.keySet().iterator().next());
                }
            }
        }
    }

    public static void transferReceipt(Packet<?> original, Packet<?> replacement) {
        if (active && original != replacement && relevant(replacement)) {
            synchronized (arrivals) {
                BlockHitCounter.Receipt receipt = arrivals.remove(original);
                if (receipt != null) {
                    arrivals.put(replacement, receipt);
                    originalReceipts.put(replacement, receipt);

                    while (originalReceipts.size() > 512) {
                        originalReceipts.remove(originalReceipts.keySet().iterator().next());
                    }
                }
            }
        }
    }

    public static void onAppliedPacket(Packet<?> packet) {
        if (active && relevant(packet)) {
            BlockHitCounter.Receipt receipt;
            synchronized (arrivals) {
                receipt = arrivals.remove(packet);
                if (receipt == null) {
                    receipt = originalReceipts.get(packet);
                }

                if (applied.put(receipt == null ? packet : receipt, Boolean.TRUE) != null) {
                    return;
                }

                while (applied.size() > 512) {
                    applied.remove(applied.keySet().iterator().next());
                }
            }

            if (mc.thePlayer != null && mc.theWorld != null && (receipt == null || receipt.world == worldEpoch)) {
                long now = System.nanoTime();
                long time = receipt == null ? now : receipt.time;
                boolean trusted = receipt != null && receipt.signature != null && receipt.signature.equals(signature(packet));
                tracker.baselineHealth(mc.thePlayer.getHealth());
                if (packet instanceof S0BPacketAnimation) {
                    S0BPacketAnimation swing = (S0BPacketAnimation)packet;
                    Entity entity = mc.theWorld.getEntityByID(swing.getEntityID());
                    if (trusted && swing.getAnimationType() == 0 && entity instanceof EntityPlayer && entity != mc.thePlayer) {
                        tracker.swing(entity.getEntityId(), time);
                    }
                } else if (packet instanceof S06PacketUpdateHealth) {
                    tracker.health(time, ((S06PacketUpdateHealth)packet).getHealth(), trusted && receipt.stats == statsEpoch);
                    if (((S06PacketUpdateHealth)packet).getHealth() <= 0.0F) {
                        BlockUseTimeline.network().reset();
                    }
                } else if (packet instanceof S1CPacketEntityMetadata) {
                    S1CPacketEntityMetadata metadata = (S1CPacketEntityMetadata)packet;
                    if (metadata.getEntityId() == mc.thePlayer.getEntityId() && metadata.func_149376_c() != null) {
                        for (WatchableObject value : metadata.func_149376_c()) {
                            if (value.getDataValueId() == 17 && value.getObject() instanceof Number) {
                                tracker.absorption(time, ((Number)value.getObject()).floatValue(), trusted && receipt.stats == statsEpoch);
                            }
                        }
                    }
                } else if (packet instanceof S27PacketExplosion) {
                    S27PacketExplosion explosion = (S27PacketExplosion)packet;
                    double reach = Math.max(4.0, explosion.getStrength() * 2.0);
                    if (mc.thePlayer.getDistanceSq(explosion.getX(), explosion.getY(), explosion.getZ()) <= reach * reach) {
                        tracker.explosion(time);
                    }
                } else if (packet instanceof S09PacketHeldItemChange || packet instanceof S07PacketRespawn) {
                    BlockUseTimeline.network().reset();
                } else if (packet instanceof S19PacketEntityStatus) {
                    S19PacketEntityStatus hurt = (S19PacketEntityStatus)packet;
                    if (hurt.getOpCode() == 2 && hurt.getEntity(mc.theWorld) == mc.thePlayer && (receipt == null || receipt.stats == statsEpoch)) {
                        captureSnapshot(now);
                        tracker.hurt(time, now, receipt == null ? -1 : receipt.ping, receipt == null ? 250 : receipt.uncertainty, trusted);
                    }
                }
            }
        }
    }

    public static void onFall() {
        if (active) {
            lastFall = System.nanoTime();
        }
    }

    public static void tick() {
        if (active && mc.thePlayer != null && mc.theWorld != null) {
            long now = System.nanoTime();
            NetworkPlayerInfo info = mc.getNetHandler() == null ? null : mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
            int ping = info == null ? -1 : info.getResponseTime();
            BlockHitCounter.NetworkEstimate old = network;
            int uncertainty = 25;
            if (ping >= 0 && old.ping >= 0) {
                uncertainty += Math.min(200, Math.max(Math.abs(ping - old.ping), Math.max(0, old.uncertainty - 25) * 3 / 4));
            }

            network = new BlockHitCounter.NetworkEstimate(ping, uncertainty, now);
            tracker.baselineHealth(mc.thePlayer.getHealth());
            tracker.absorption(now, mc.thePlayer.getAbsorptionAmount(), false);
            boolean sword = mc.thePlayer.getHeldItem() != null && mc.thePlayer.getHeldItem().getItem() instanceof ItemSword;
            if (heldSword && !sword) {
                BlockUseTimeline.network().reset();
            }

            heldSword = sword;
            captureSnapshot(now);
            tracker.flush(now);
        }
    }

    private static void captureSnapshot(long now) {
        if (now - lastSnapshot >= 5000000L) {
            lastSnapshot = now;
            EntityPlayerSP self = mc.thePlayer;
            if (self.fallDistance > 2.0F) {
                lastFall = now;
            }

            boolean hazard = self.isBurning()
                || self.isInLava()
                || self.isPotionActive(Potion.poison)
                || self.isPotionActive(Potion.wither)
                || self.isInWater() && self.getAir() <= 0
                || self.isEntityInsideOpaqueBlock()
                || lastFall != Long.MIN_VALUE && now - lastFall < 175000000L;

            for (Entity entity : mc.theWorld.getEntitiesWithinAABBExcludingEntity(self, self.getEntityBoundingBox().expand(2.0, 2.0, 2.0))) {
                if ((entity instanceof EntityArrow || entity instanceof EntityThrowable || entity instanceof EntityFireball)
                    && entity.motionX * entity.motionX + entity.motionY * entity.motionY + entity.motionZ * entity.motionZ
                        > 0.005) {
                    hazard = true;
                }
            }

            ArrayList<Integer> ids = new ArrayList<>();

            for (EntityPlayer player : mc.theWorld.playerEntities) {
                if (player != self
                    && !player.isDead
                    && !(self.getDistanceSqToEntity(player) > 36.0)
                    && GuardThreatGeometry.threatens(self, player, 4.2, 1.0)) {
                    ids.add(player.getEntityId());
                }
            }

            int[] threats = new int[ids.size()];

            for (int i = 0; i < threats.length; i++) {
                threats[i] = ids.get(i);
            }

            tracker.snapshot(now, threats, hazard, self.isBlocking());
        }
    }

    public static void resetForWorld() {
        resetForWorld(true);
    }

    public static void resetForWorld(boolean resetCounts) {
        worldEpoch++;
        statsEpoch++;
        synchronized (arrivals) {
            arrivals.clear();
            originalReceipts.clear();
            applied.clear();
        }

        tracker.resetWorld(resetCounts);
        BlockUseTimeline.network().reset();
        network = new BlockHitCounter.NetworkEstimate(-1, 0, 0L);
        lastSnapshot = 0L;
        lastFall = Long.MIN_VALUE;
        heldSword = false;
    }

    public static void reset() {
        statsEpoch++;
        tracker.resetCounts();
    }

    public static int getTaken() {
        return tracker.melee();
    }

    public static int getBlocked() {
        return tracker.localBlocked();
    }

    public static int getEstimatedBlocked() {
        return tracker.blocked();
    }

    public static int getEstimatedTaken() {
        return tracker.blocked() + tracker.released();
    }

    public static int getUnknown() {
        return tracker.uncertain();
    }

    public static int getSourceUnknown() {
        return tracker.sourceUnknown();
    }

    public static int getExcluded() {
        return tracker.excluded();
    }

    public static int getReceived() {
        return tracker.received();
    }

    public static int getPending() {
        return tracker.pending();
    }

    public static String getLastReason() {
        return tracker.lastReason();
    }

    public static String[] getSummaryLines() {
        return tracker.summary();
    }

    public static final class FallObservation {
        @SubscribeEvent
        public void onFall(LivingFallEvent event) {
            if (event.entity == mc.thePlayer && event.distance > 2.5F) {
                BlockHitCounter.onFall();
            }
        }
    }

    private static final class NetworkEstimate {
        final int ping;
        final int uncertainty;
        final long sampledAt;

        NetworkEstimate(int ping, int uncertainty, long sampledAt) {
            this.ping = ping;
            this.uncertainty = uncertainty;
            this.sampledAt = sampledAt;
        }
    }

    private static final class Receipt {
        final long time;
        final long world;
        final long stats;
        final int ping;
        final int uncertainty;
        final String signature;

        Receipt(long time, Packet<?> packet) {
            this.time = time;
            this.world = BlockHitCounter.worldEpoch;
            this.stats = BlockHitCounter.statsEpoch;
            this.signature = BlockHitCounter.signature(packet);
            BlockHitCounter.NetworkEstimate n = BlockHitCounter.network;
            this.ping = time - n.sampledAt <= 2000000000L ? n.ping : -1;
            this.uncertainty = n.uncertainty;
        }
    }
}
