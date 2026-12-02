package myau.module.modules;

import java.awt.Color;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import myau.event.EventTarget;
import myau.event.events.AttackEvent;
import myau.event.events.LoadWorldEvent;
import myau.event.events.PostTickEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.Render3DEvent;
import myau.event.events.SendPacketEvent;
import myau.event.events.TickEvent;
import myau.mixin.IAccessorMinecraft;
import myau.mixin.IAccessorRenderManager;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.property.properties.ModeProperty;
import myau.util.ChatUtil;
import myau.util.PacketUtil;
import myau.util.RandomUtil;
import myau.util.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.INetHandlerPlayClient;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C12PacketUpdateSign;
import net.minecraft.network.play.client.C19PacketResourcePackStatus;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;

public class TimerRange extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public final ModeProperty timerBoostMode = new ModeProperty("mode", 2, new String[]{"NORMAL", "SMART", "MODERN"});
    public final IntProperty ticksValue = new IntProperty("ticks", 10, 1, 20);

    public final FloatProperty timerBoostValue = new FloatProperty("timer-boost", 1.5F, 0.01F, 35.0F);
    public final FloatProperty boostDelayMin = new FloatProperty("boost-delay-min", 0.5F, 0.1F, 1.0F);
    public final FloatProperty boostDelayMax = new FloatProperty("boost-delay-max", 0.55F, 0.1F, 1.0F);

    public final FloatProperty timerChargedValue = new FloatProperty("timer-charged", 0.45F, 0.05F, 5.0F);
    public final FloatProperty chargedDelayMin = new FloatProperty("charged-delay-min", 0.75F, 0.1F, 1.0F);
    public final FloatProperty chargedDelayMax = new FloatProperty("charged-delay-max", 0.9F, 0.1F, 1.0F);

    public final FloatProperty rangeValue = new FloatProperty("range", 3.5F, 1.0F, 5.0F, () -> this.timerBoostMode.getValue() == 0);
    public final IntProperty cooldownTickValue = new IntProperty("cooldown-tick", 10, 1, 50, () -> this.timerBoostMode.getValue() == 0);

    public final FloatProperty minRange = new FloatProperty("min-range", 2.5F, 2.0F, 8.0F, () -> this.timerBoostMode.getValue() != 0);
    public final FloatProperty maxRange = new FloatProperty("max-range", 3.0F, 2.0F, 8.0F, () -> this.timerBoostMode.getValue() != 0);
    public final FloatProperty scanRange = new FloatProperty("scan-range", 8.0F, 2.0F, 12.0F, () -> this.timerBoostMode.getValue() != 0);

    public final IntProperty minTickDelay = new IntProperty("min-tick-delay", 30, 1, 200, () -> this.timerBoostMode.getValue() != 0);
    public final IntProperty maxTickDelay = new IntProperty("max-tick-delay", 60, 1, 200, () -> this.timerBoostMode.getValue() != 0);

    public final BooleanProperty blink = new BooleanProperty("blink", false);
    public final IntProperty predictClientMovement = new IntProperty("predict-client-movement", 2, 0, 5);
    public final FloatProperty predictEnemyPosition = new FloatProperty("predict-enemy-position", 1.5F, -1.0F, 2.0F);
    public final FloatProperty maxAngleDifference = new FloatProperty("max-angle-difference", 5.0F, 5.0F, 90.0F, () -> this.timerBoostMode.getValue() == 2);

    public final ModeProperty markMode = new ModeProperty("mark", 0, new String[]{"OFF", "BOX", "PLATFORM"}, () -> this.timerBoostMode.getValue() == 2);
    public final BooleanProperty outline = new BooleanProperty("outline", false, () -> this.timerBoostMode.getValue() == 2 && this.markMode.getValue() == 1);

    public final BooleanProperty onWeb = new BooleanProperty("on-web", false);
    public final BooleanProperty onLiquid = new BooleanProperty("on-liquid", false);
    public final BooleanProperty onForwardOnly = new BooleanProperty("on-forward-only", true);
    public final BooleanProperty resetOnLagBack = new BooleanProperty("reset-on-lagback", false);
    public final BooleanProperty resetOnKnockback = new BooleanProperty("reset-on-knockback", false);
    public final BooleanProperty chatDebug = new BooleanProperty("chat-debug", true, () -> this.resetOnLagBack.getValue() || this.resetOnKnockback.getValue());

    private int playerTicks = 0;
    private int smartTick = 0;
    private int cooldownTick = 0;
    private float randomRange = 0.0F;

    private final Queue<Packet<?>> packetsReceived = new ConcurrentLinkedQueue<>();
    private boolean blinked = false;
    private boolean shouldReset = false;
    private boolean confirmTick = false;
    private boolean confirmStop = false;
    private boolean confirmAttack = false;

    public TimerRange() {
        super("TimerRange", false, 0);
    }

    @Override
    public void onDisabled() {
        this.shouldResetTimer();
        this.unblink();
        this.smartTick = 0;
        this.cooldownTick = 0;
        this.playerTicks = 0;
        this.shouldReset = false;
        this.blinked = false;
        this.confirmTick = false;
        this.confirmStop = false;
        this.confirmAttack = false;
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        if (this.blink.getValue()) {
            this.packetsReceived.clear();
            this.blinked = false;
        }
    }

    @EventTarget
    public void onAttack(AttackEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null) {
            return;
        }

        if (!(event.getTarget() instanceof EntityLivingBase) && this.playerTicks >= 1) {
            this.shouldResetTimer();
            return;
        } else {
            this.confirmAttack = true;
        }

        if (!(event.getTarget() instanceof EntityLivingBase)) {
            return;
        }
        EntityLivingBase targetEntity = (EntityLivingBase) event.getTarget();

        float entityDistance = mc.thePlayer.getDistanceToEntity(targetEntity);
        int randomTickDelay = RandomUtil.nextInt(this.minTickDelay.getValue(), this.maxTickDelay.getValue());

        boolean shouldReturn = BackTrack.runWithNearestTrackedDistance(targetEntity, () -> !this.updateDistance(targetEntity));

        if (shouldReturn || (mc.thePlayer.isInWater() && !this.onLiquid.getValue()) || (mc.thePlayer.isInLava() && !this.onLiquid.getValue())) {
            return;
        }

        this.smartTick++;
        this.cooldownTick++;

        boolean shouldSlowed = false;
        if (this.timerBoostMode.getValue() == 0) {
            shouldSlowed = this.cooldownTick >= this.cooldownTickValue.getValue() && entityDistance <= this.rangeValue.getValue();
        } else if (this.timerBoostMode.getValue() == 1) {
            shouldSlowed = this.smartTick >= randomTickDelay && entityDistance <= this.randomRange;
        }

        if (shouldSlowed && this.confirmAttack) {
            if (this.updateDistance(targetEntity)) {
                this.confirmAttack = false;
                this.playerTicks = this.ticksValue.getValue();
                this.cooldownTick = 0;
                this.smartTick = 0;
            }
        } else {
            this.shouldResetTimer();
        }
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!this.isEnabled()) {
            return;
        }

        float timerBoost = RandomUtil.nextFloat(this.boostDelayMin.getValue(), this.boostDelayMax.getValue());
        float charged = RandomUtil.nextFloat(this.chargedDelayMin.getValue(), this.chargedDelayMax.getValue());

        if (mc.thePlayer != null && mc.theWorld != null) {
            this.randomRange = RandomUtil.nextFloat(this.minRange.getValue(), this.maxRange.getValue());
        }

        if (this.playerTicks <= 0 || this.confirmStop) {
            this.shouldResetTimer();
            if (this.blink.getValue() && this.blinked) {
                this.unblink();
                this.blinked = false;
            }
        } else {
            double tickProgress = (double) this.playerTicks / (double) this.ticksValue.getValue();
            float playerSpeed = 1.0F;
            if (tickProgress < timerBoost) {
                playerSpeed = this.timerBoostValue.getValue();
            } else if (tickProgress < charged) {
                playerSpeed = this.timerChargedValue.getValue();
            }

            float speedAdjustment = playerSpeed >= 0 ? playerSpeed : 1.0F + this.ticksValue.getValue() - this.playerTicks;

            this.setTimerSpeed(Math.max(speedAdjustment, 0.0F));
            this.playerTicks--;
        }

        if (this.timerBoostMode.getValue() != 2 || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        EntityLivingBase nearbyEntity = this.getNearestEntityInRange();
        if (nearbyEntity == null) {
            return;
        }

        int randomTickDelay = RandomUtil.nextInt(this.minTickDelay.getValue(), this.maxTickDelay.getValue());

        boolean shouldReturn2 = BackTrack.runWithNearestTrackedDistance(nearbyEntity, () -> !this.updateDistance(nearbyEntity));

        if (shouldReturn2 || (mc.thePlayer.isInWater() && !this.onLiquid.getValue()) || (mc.thePlayer.isInLava() && !this.onLiquid.getValue())) {
            return;
        }

        if (this.isPlayerMoving()) {
            this.smartTick++;
            if (this.smartTick >= randomTickDelay) {
                this.confirmTick = true;
                this.smartTick = 0;
            }
        } else {
            this.smartTick = 0;
        }

        if (this.isPlayerMoving() && !this.confirmStop) {
            if (this.isLookingOnEntities(nearbyEntity, this.maxAngleDifference.getValue())) {
                float entityDistance = mc.thePlayer.getDistanceToEntity(nearbyEntity);
                if (this.confirmTick && entityDistance >= this.randomRange && entityDistance <= this.maxRange.getValue()) {
                    if (this.updateDistance(nearbyEntity)) {
                        this.playerTicks = this.ticksValue.getValue();
                        this.confirmTick = false;
                    }
                }
            } else {
                this.shouldResetTimer();
            }
        } else {
            this.shouldResetTimer();
        }
    }

    @EventTarget
    @SuppressWarnings("unchecked")
    public void onPostTick(PostTickEvent event) {
        if (!this.isEnabled() || !this.blink.getValue()) {
            return;
        }
        if (!this.packetsReceived.isEmpty()) {
            for (Packet<?> p : this.packetsReceived) {
                try {
                    PacketUtil.handlePacket((Packet<INetHandlerPlayClient>) p);
                } catch (Exception ignored) {
                }
            }
            this.packetsReceived.clear();
        }
    }

    @EventTarget
    public void onReceivePacket(ReceivePacketEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.thePlayer.isDead) {
            return;
        }
        Packet<?> packet = event.getPacket();

        if (this.blink.getValue()) {
            if (this.playerTicks > 0 && !this.blinked) {
                this.blinked = true;
            }

            if (this.blinked) {
                if (packet instanceof S08PacketPlayerPosLook || packet instanceof S27PacketExplosion || packet instanceof S06PacketUpdateHealth) {
                    if (packet instanceof S27PacketExplosion) {
                        S27PacketExplosion expl = (S27PacketExplosion) packet;
                        if (expl.func_149149_c() != 0.0F || expl.func_149144_d() != 0.0F || expl.func_149147_e() != 0.0F) {
                            this.unblink();
                            return;
                        }
                    } else if (packet instanceof S06PacketUpdateHealth) {
                        if (((S06PacketUpdateHealth) packet).getHealth() < mc.thePlayer.getHealth()) {
                            this.unblink();
                            return;
                        }
                    } else {
                        this.unblink();
                        return;
                    }
                }

                event.setCancelled(true);
                this.packetsReceived.add(packet);
            }
        }

        if (this.resetOnLagBack.getValue() && packet instanceof S08PacketPlayerPosLook) {
            this.shouldResetTimer();
            if (this.shouldReset) {
                if (this.chatDebug.getValue()) {
                    ChatUtil.sendFormatted("\u00a7c[TimerRange] \u00a7fLagback Received | AnimationTimer Reset");
                }
                this.shouldReset = false;
            }
        }

        if (this.resetOnKnockback.getValue() && packet instanceof S12PacketEntityVelocity) {
            if (((S12PacketEntityVelocity) packet).getEntityID() == mc.thePlayer.getEntityId()) {
                this.shouldResetTimer();
                if (this.shouldReset) {
                    if (this.chatDebug.getValue()) {
                        ChatUtil.sendFormatted("\u00a7c[TimerRange] \u00a7fKnockback Received | AnimationTimer Reset");
                    }
                    this.shouldReset = false;
                }
            }
        }
    }

    @EventTarget
    public void onSendPacket(SendPacketEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.thePlayer.isDead) {
            return;
        }
        if (this.blink.getValue()) {
            if (this.playerTicks > 0 && !this.blinked) {
                this.blinked = true;
            }

            if (this.blinked) {
                Packet<?> packet = event.getPacket();
                if (packet instanceof C07PacketPlayerDigging || packet instanceof C12PacketUpdateSign || packet instanceof C19PacketResourcePackStatus) {
                    this.unblink();
                }
            }
        }
    }

    @EventTarget
    public void onRender3D(Render3DEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.getRenderManager() == null || this.timerBoostMode.getValue() != 2 || this.markMode.getValue() == 0) {
            return;
        }

        EntityLivingBase nearbyEntity = this.getNearestEntityInRange();
        if (nearbyEntity != null && mc.thePlayer.getDistanceToEntity(nearbyEntity) <= this.scanRange.getValue()) {
            Color color = this.isLookingOnEntities(nearbyEntity, this.maxAngleDifference.getValue())
                ? new Color(37, 126, 255, 70)
                : new Color(210, 60, 60, 70);

            float partialTicks = event.getPartialTicks();
            IAccessorRenderManager rm = (IAccessorRenderManager) mc.getRenderManager();
            double x = nearbyEntity.lastTickPosX + (nearbyEntity.posX - nearbyEntity.lastTickPosX) * partialTicks - rm.getRenderPosX();
            double y = nearbyEntity.lastTickPosY + (nearbyEntity.posY - nearbyEntity.lastTickPosY) * partialTicks - rm.getRenderPosY();
            double z = nearbyEntity.lastTickPosZ + (nearbyEntity.posZ - nearbyEntity.lastTickPosZ) * partialTicks - rm.getRenderPosZ();

            float width = nearbyEntity.width / 2.0F;
            float height = nearbyEntity.height;

            RenderUtil.enableRenderState();
            if (this.markMode.getValue() == 1) {
                AxisAlignedBB aabb = new AxisAlignedBB(x - width, y, z - width, x + width, y + height, z + width);
                RenderUtil.drawBoundingBox(aabb, color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha(), 1.8F);
            } else if (this.markMode.getValue() == 2) {
                AxisAlignedBB aabb = new AxisAlignedBB(x - width, y, z - width, x + width, y + 0.1D, z + width);
                RenderUtil.drawBoundingBox(aabb, color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha(), 1.8F);
            }
            RenderUtil.disableRenderState();
        }
    }

    @SuppressWarnings("unchecked")
    private void unblink() {
        if (!this.packetsReceived.isEmpty()) {
            for (Packet<?> p : this.packetsReceived) {
                try {
                    PacketUtil.handlePacket((Packet<INetHandlerPlayClient>) p);
                } catch (Exception ignored) {
                }
            }
            this.packetsReceived.clear();
        }
        this.blinked = false;
    }

    private boolean isPlayerMoving() {
        if (!this.onForwardOnly.getValue()) {
            return mc.thePlayer.moveForward != 0.0F || mc.thePlayer.moveStrafing != 0.0F;
        } else {
            return mc.thePlayer.moveForward != 0.0F && mc.thePlayer.moveStrafing == 0.0F;
        }
    }

    private EntityLivingBase getNearestEntityInRange() {
        if (mc.theWorld == null || mc.thePlayer == null) {
            return null;
        }
        EntityLivingBase nearest = null;
        double minDst = Double.MAX_VALUE;

        for (Entity e : mc.theWorld.loadedEntityList) {
            if (e instanceof EntityPlayer && e != mc.thePlayer && !e.isDead) {
                double dst = mc.thePlayer.getDistanceToEntity(e);
                double maxCheck = this.timerBoostMode.getValue() == 0 ? this.rangeValue.getValue() : (this.scanRange.getValue() + this.randomRange);
                if (dst <= maxCheck && dst < minDst) {
                    nearest = (EntityLivingBase) e;
                    minDst = dst;
                }
            }
        }
        return nearest;
    }

    private void shouldResetTimer() {
        EntityLivingBase nearest = this.getNearestEntityInRange();
        if (nearest == null || nearest.isDead) {
            if (!this.shouldReset) {
                this.setTimerSpeed(1.0F);
                this.shouldReset = true;
            }
        } else {
            if (!this.shouldReset && this.getTimerSpeed() != 1.0F) {
                this.setTimerSpeed(1.0F);
                this.shouldReset = true;
            } else {
                this.shouldReset = false;
            }
        }
    }

    private boolean updateDistance(Entity entity) {
        if (mc.thePlayer == null) {
            return false;
        }

        double predX = (entity.posX - entity.prevPosX) * (2 + this.predictEnemyPosition.getValue());
        double predY = (entity.posY - entity.prevPosY) * (2 + this.predictEnemyPosition.getValue());
        double predZ = (entity.posZ - entity.prevPosZ) * (2 + this.predictEnemyPosition.getValue());

        AxisAlignedBB boundingBox = entity.getEntityBoundingBox().offset(predX, predY, predZ);

        double clientX = mc.thePlayer.posX + (mc.thePlayer.motionX * this.predictClientMovement.getValue());
        double clientY = mc.thePlayer.posY + (mc.thePlayer.motionY * this.predictClientMovement.getValue());
        double clientZ = mc.thePlayer.posZ + (mc.thePlayer.motionZ * this.predictClientMovement.getValue());

        double dstX = Math.max(boundingBox.minX - clientX, Math.max(0, clientX - boundingBox.maxX));
        double dstY = Math.max(boundingBox.minY - clientY, Math.max(0, clientY - boundingBox.maxY));
        double dstZ = Math.max(boundingBox.minZ - clientZ, Math.max(0, clientZ - boundingBox.maxZ));

        double distance = Math.sqrt(dstX * dstX + dstY * dstY + dstZ * dstZ);
        double maxCheck = this.timerBoostMode.getValue() == 0 ? this.rangeValue.getValue() : this.randomRange;

        return distance <= maxCheck;
    }

    private boolean isLookingOnEntities(Entity entity, float maxAngleDiff) {
        if (entity == null || mc.thePlayer == null) {
            return false;
        }
        double diffX = entity.posX - mc.thePlayer.posX;
        double diffZ = entity.posZ - mc.thePlayer.posZ;
        float yaw = (float) (Math.atan2(diffZ, diffX) * 180.0 / Math.PI) - 90.0F;
        float yawDiff = Math.abs(MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw - yaw));
        return yawDiff <= maxAngleDiff;
    }

    private void setTimerSpeed(float speed) {
        ((IAccessorMinecraft) mc).getTimer().timerSpeed = speed;
    }

    private float getTimerSpeed() {
        return ((IAccessorMinecraft) mc).getTimer().timerSpeed;
    }
}
