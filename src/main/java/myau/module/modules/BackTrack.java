package myau.module.modules;

import java.awt.Color;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.AttackEvent;
import myau.event.events.LoadWorldEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.Render3DEvent;
import myau.event.events.TickEvent;
import myau.mixin.IAccessorRenderManager;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.util.RenderUtil;
import myau.util.RotationUtil;
import myau.util.TeamUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.INetHandler;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S0FPacketSpawnMob;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityHeadLook;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class BackTrack extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final long COMBAT_LOCK_MS = 3000L;
    private static BackTrack instance;

    public final FloatProperty range;
    public final BooleanProperty adaptive;
    public final IntProperty normalDelay;
    public final IntProperty adaptiveDelay;
    public final BooleanProperty releaseOnHit;
    public final BooleanProperty interruptLagRange;
    public final BooleanProperty players;
    public final BooleanProperty teams;
    public final BooleanProperty botCheck;
    public final BooleanProperty esp;

    private final ConcurrentLinkedQueue<Packet<?>> incomingQueue = new ConcurrentLinkedQueue<>();

    private Vec3 trackedPosition = null;
    private EntityLivingBase target;
    private EntityLivingBase lastAttacked;
    private long lastAttackTime = 0L;
    private AxisAlignedBB realAABB;
    private long backtrackStartTime = 0L;
    private boolean lagRangeInterrupted = false;

    public BackTrack() {
        super("Backtrack", false, 0);
        instance = this;
        this.range = new FloatProperty("range", 3.5F, 1.0F, 8.0F);
        this.adaptive = new BooleanProperty("adaptive", true);
        this.normalDelay = new IntProperty("normal-delay", 100, 50, 1000, () -> !this.adaptive.getValue());
        this.adaptiveDelay = new IntProperty("adaptive-delay", 100, 50, 1000, this.adaptive::getValue);
        this.releaseOnHit = new BooleanProperty("release-on-hit", true);
        this.interruptLagRange = new BooleanProperty("interrupt-lagrange", true);
        this.players = new BooleanProperty("players", true);
        this.teams = new BooleanProperty("teams", true);
        this.botCheck = new BooleanProperty("bot-check", true);
        this.esp = new BooleanProperty("esp", true);
    }

    @Override
    public void onEnabled() {
        this.incomingQueue.clear();
        this.trackedPosition = null;
        this.realAABB = null;
        this.backtrackStartTime = 0L;
        this.target = null;
        this.lastAttacked = null;
        this.lastAttackTime = 0L;
        this.lagRangeInterrupted = false;
    }

    @Override
    public void onDisabled() {
        this.setLagRangeEnabled(true);
        this.releaseIncoming();
        this.incomingQueue.clear();
        this.trackedPosition = null;
        this.realAABB = null;
        this.target = null;
        this.lastAttacked = null;
        this.lastAttackTime = 0L;
    }

    private int currentMaxDelay() {
        return this.adaptive.getValue() ? this.adaptiveDelay.getValue() : this.normalDelay.getValue();
    }

    private LagRange getLagRange() {
        Module m = Myau.moduleManager.getModule(LagRange.class);
        return (m instanceof LagRange) ? (LagRange) m : null;
    }

    private void setLagRangeEnabled(boolean enabled) {
        if (!this.interruptLagRange.getValue()) {
            return;
        }
        LagRange lr = this.getLagRange();
        if (lr == null) {
            return;
        }
        if (enabled && this.lagRangeInterrupted) {
            this.lagRangeInterrupted = false;
            lr.setEnabled(true);
        } else if (!enabled && !this.lagRangeInterrupted && lr.isEnabled()) {
            this.lagRangeInterrupted = true;
            lr.setEnabled(false);
        }
    }

    private boolean isInCombat() {
        if (this.lastAttacked == null || this.lastAttacked != this.target || this.lastAttacked.isDead) {
            return false;
        }
        return System.currentTimeMillis() - this.lastAttackTime <= COMBAT_LOCK_MS;
    }

    private boolean canBacktrack() {
        if (this.target == null || this.target.isDead) {
            return false;
        }
        if (this.trackedPosition == null) {
            return false;
        }
        if (this.distanceTo(this.trackedPosition) > this.range.getValue()) {
            return false;
        }
        if (this.backtrackStartTime > 0 && System.currentTimeMillis() - this.backtrackStartTime > this.currentMaxDelay()) {
            return false;
        }
        double distReal = this.distanceTo(this.trackedPosition);
        double distCurrent = mc.thePlayer.getDistanceToEntity(this.target);
        return this.adaptive.getValue() ? distReal > distCurrent : distReal > distCurrent + 0.1;
    }

    private boolean shouldQueueIncoming(Packet<?> p) {
        if (p instanceof S12PacketEntityVelocity) {
            return false;
        }
        if (p instanceof S27PacketExplosion) {
            return false;
        }
        if (p instanceof S0FPacketSpawnMob) {
            return false;
        }
        if (p instanceof S14PacketEntity) {
            Entity e = ((S14PacketEntity) p).getEntity(mc.theWorld);
            return e != null && e == this.target;
        }
        if (p instanceof S18PacketEntityTeleport) {
            return ((S18PacketEntityTeleport) p).getEntityId() == this.target.getEntityId();
        }
        if (p instanceof S19PacketEntityHeadLook) {
            return ((S19PacketEntityHeadLook) p).getEntity(mc.theWorld) == this.target;
        }
        return false;
    }

    private void releaseIncoming() {
        if (mc.getNetHandler() == null) {
            return;
        }
        Packet<?> p;
        while ((p = this.incomingQueue.poll()) != null) {
            processPacketUnchecked(p);
        }
        this.backtrackStartTime = 0L;
    }

    @SuppressWarnings("unchecked")
    private static <T extends INetHandler> void processPacketUnchecked(Packet<T> packet) {
        packet.processPacket((T) Minecraft.getMinecraft().getNetHandler());
    }

    private void releaseAll() {
        this.releaseIncoming();
    }

    private void updateRealPosition(Packet<?> packet) {
        if (this.target == null) {
            return;
        }

        if (packet instanceof S14PacketEntity) {
            S14PacketEntity p = (S14PacketEntity) packet;
            Entity e = p.getEntity(mc.theWorld);
            if (e == null || e != this.target) {
                return;
            }

            Vec3 base = (this.trackedPosition != null)
                ? this.trackedPosition
                : new Vec3(this.target.posX, this.target.posY, this.target.posZ);

            double dx = p.func_149062_c() / 32.0;
            double dy = p.func_149061_d() / 32.0;
            double dz = p.func_149064_e() / 32.0;
            this.trackedPosition = base.addVector(dx, dy, dz);
        } else if (packet instanceof S18PacketEntityTeleport) {
            S18PacketEntityTeleport p = (S18PacketEntityTeleport) packet;
            if (p.getEntityId() != this.target.getEntityId()) {
                return;
            }

            this.trackedPosition = new Vec3(p.getX() / 32.0, p.getY() / 32.0, p.getZ() / 32.0);
        }

        if (this.trackedPosition != null) {
            double hw = this.target.width / 2.0;
            this.realAABB = new AxisAlignedBB(
                this.trackedPosition.xCoord - hw,
                this.trackedPosition.yCoord,
                this.trackedPosition.zCoord - hw,
                this.trackedPosition.xCoord + hw,
                this.trackedPosition.yCoord + this.target.height,
                this.trackedPosition.zCoord + hw
            );
        }
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        this.setLagRangeEnabled(true);
        this.incomingQueue.clear();
        this.trackedPosition = null;
        this.realAABB = null;
        this.backtrackStartTime = 0L;
        this.target = null;
        this.lastAttacked = null;
        this.lastAttackTime = 0L;
    }

    @EventTarget
    public void onAttack(AttackEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null) {
            return;
        }
        if (event.getTarget() instanceof EntityLivingBase) {
            this.lastAttacked = (EntityLivingBase) event.getTarget();
            this.lastAttackTime = System.currentTimeMillis();
        }
    }

    @EventTarget
    public void onReceivePacket(ReceivePacketEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        Module scaffold = Myau.moduleManager.getModule(Scaffold.class);
        Module scaffold2 = Myau.moduleManager.getModule(Scaffold2.class);
        if ((scaffold != null && scaffold.isEnabled()) || (scaffold2 != null && scaffold2.isEnabled())) {
            this.setLagRangeEnabled(true);
            this.releaseAll();
            this.incomingQueue.clear();
            return;
        }
        this.handleIncoming(event);
    }

    private void handleIncoming(ReceivePacketEvent event) {
        Packet<?> packet = event.getPacket();
        this.updateRealPosition(packet);
        if (this.target == null) {
            return;
        }
        if (this.canBacktrack() && this.shouldQueueIncoming(packet)) {
            if (this.backtrackStartTime == 0L) {
                this.backtrackStartTime = System.currentTimeMillis();
            }
            this.incomingQueue.add(packet);
            event.setCancelled(true);
        } else if (!this.canBacktrack() && !this.incomingQueue.isEmpty()) {
            this.releaseIncoming();
        }
    }

    @EventTarget(priority = -50)
    public void onTick(TickEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        this.tickPre();
    }

    private void tickPre() {
        EntityLivingBase newTarget = this.resolveTarget();
        if (newTarget != this.target) {
            this.setLagRangeEnabled(true);
            this.releaseAll();
            this.realAABB = null;
            this.trackedPosition = null;
        }
        this.target = newTarget;

        if (this.target == null) {
            this.setLagRangeEnabled(true);
            return;
        }

        if (this.trackedPosition == null) {
            this.trackedPosition = new Vec3(
                MathHelper.floor_double(this.target.posX * 32.0) / 32.0,
                MathHelper.floor_double(this.target.posY * 32.0) / 32.0,
                MathHelper.floor_double(this.target.posZ * 32.0) / 32.0
            );
            double hw = this.target.width / 2.0;
            this.realAABB = new AxisAlignedBB(
                this.trackedPosition.xCoord - hw,
                this.trackedPosition.yCoord,
                this.trackedPosition.zCoord - hw,
                this.trackedPosition.xCoord + hw,
                this.trackedPosition.yCoord + this.target.height,
                this.trackedPosition.zCoord + hw
            );
        }

        boolean shouldRelease = false;
        if (mc.thePlayer.hurtTime == mc.thePlayer.maxHurtTime && mc.thePlayer.maxHurtTime > 0) {
            shouldRelease = true;
        }
        if (this.distanceTo(this.trackedPosition) > this.range.getValue()) {
            shouldRelease = true;
        }
        if (this.backtrackStartTime > 0 && System.currentTimeMillis() - this.backtrackStartTime > this.currentMaxDelay()) {
            shouldRelease = true;
        }
        if (this.releaseOnHit.getValue() && this.target.hurtTime == 1) {
            shouldRelease = true;
        }

        if (shouldRelease) {
            this.setLagRangeEnabled(true);
            this.releaseAll();
            return;
        }

        if (this.isInCombat() && !this.incomingQueue.isEmpty()) {
            this.setLagRangeEnabled(false);
        } else if (!this.isInCombat() || this.incomingQueue.isEmpty()) {
            this.setLagRangeEnabled(true);
        }
    }

    @EventTarget(priority = 50)
    public void onRender3D(Render3DEvent event) {
        if (!this.isEnabled() || !this.esp.getValue()) {
            return;
        }
        if (this.target == null || this.realAABB == null) {
            return;
        }
        AxisAlignedBB visual = this.target.getEntityBoundingBox();
        double dx = this.realAABB.minX - visual.minX;
        double dy = this.realAABB.minY - visual.minY;
        double dz = this.realAABB.minZ - visual.minZ;
        if (Math.abs(dx) < 0.01 && Math.abs(dy) < 0.01 && Math.abs(dz) < 0.01) {
            return;
        }
        Color color = (this.target instanceof EntityPlayer)
            ? TeamUtil.getTeamColor((EntityPlayer) this.target, 1.0F)
            : new Color(255, 60, 60);
        IAccessorRenderManager rm = (IAccessorRenderManager) mc.getRenderManager();
        AxisAlignedBB aabb = new AxisAlignedBB(
            this.realAABB.minX - rm.getRenderPosX(),
            this.realAABB.minY - rm.getRenderPosY(),
            this.realAABB.minZ - rm.getRenderPosZ(),
            this.realAABB.maxX - rm.getRenderPosX(),
            this.realAABB.maxY - rm.getRenderPosY(),
            this.realAABB.maxZ - rm.getRenderPosZ()
        );
        RenderUtil.enableRenderState();
        RenderUtil.drawFilledBox(aabb, color.getRed(), color.getGreen(), color.getBlue());
        RenderUtil.disableRenderState();
    }

    private EntityLivingBase resolveTarget() {
        KillAura ka = (KillAura) Myau.moduleManager.modules.get(KillAura.class);
        if (ka != null && ka.isEnabled() && ka.getTarget() != null) {
            return ka.getTarget();
        }
        if (this.lastAttacked != null
            && !this.lastAttacked.isDead
            && System.currentTimeMillis() - this.lastAttackTime <= COMBAT_LOCK_MS
            && mc.thePlayer.getDistanceToEntity(this.lastAttacked) <= this.range.getValue() * 2.0F) {
            return this.lastAttacked;
        }
        ArrayList<EntityLivingBase> candidates = new ArrayList<>();
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) {
                continue;
            }
            EntityLivingBase e = (EntityLivingBase) entity;
            if (this.isValidTarget(e) && mc.thePlayer.getDistanceToEntity(e) <= this.range.getValue()) {
                candidates.add(e);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort((a, b) -> Float.compare(RotationUtil.angleToEntity(a), RotationUtil.angleToEntity(b)));
        return candidates.get(0);
    }

    private boolean isValidTarget(EntityLivingBase e) {
        if (!mc.theWorld.loadedEntityList.contains(e)) {
            return false;
        }
        if (e == mc.thePlayer || e == mc.thePlayer.ridingEntity) {
            return false;
        }
        if (e == mc.getRenderViewEntity() || e == mc.getRenderViewEntity().ridingEntity) {
            return false;
        }
        if (e.deathTime > 0) {
            return false;
        }
        if (e instanceof EntityPlayer) {
            if (!this.players.getValue()) {
                return false;
            }
            EntityPlayer p = (EntityPlayer) e;
            if (TeamUtil.isFriend(p)) {
                return false;
            }
            if (this.teams.getValue() && TeamUtil.isSameTeam(p)) {
                return false;
            }
            if (this.botCheck.getValue() && TeamUtil.isBot(p)) {
                return false;
            }
            return true;
        }
        return false;
    }

    private double distanceTo(Vec3 v) {
        return mc.thePlayer.getDistance(v.xCoord, v.yCoord, v.zCoord);
    }

    public static boolean runWithNearestTrackedDistance(Entity entity, Supplier<Boolean> action) {
        if (instance == null || !instance.isEnabled()) {
            return action.get();
        }
        return action.get();
    }

    @Override
    public String[] getSuffix() {
        return new String[]{this.currentMaxDelay() + "ms"};
    }
}
