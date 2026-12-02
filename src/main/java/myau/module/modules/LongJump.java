package myau.module.modules;

import com.google.common.base.CaseFormat;
import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.KeyEvent;
import myau.event.events.KnockbackEvent;
import myau.event.events.PostTickEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.RightClickDelayEvent;
import myau.event.events.StrafeEvent;
import myau.event.events.TickEvent;
import myau.event.events.UpdateEvent;
import myau.management.RotationState;
import myau.mixin.IAccessorPlayerControllerMP;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.ModeProperty;
import myau.property.properties.PercentProperty;
import myau.util.ChatUtil;
import myau.util.MoveUtil;
import myau.util.PacketUtil;
import myau.util.RandomUtil;
import myau.util.RotationUtil;
import myau.util.TimerUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemFireball;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;

public class LongJump extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private final TimerUtil fireballTimer = new TimerUtil();
    private final TimerUtil jumpTimer = new TimerUtil();
    private boolean isJumping = false;
    private int tickCounter = 0;
    private int jumpModeStage = 0;
    private boolean readyToUseFireball = false;
    private boolean fireballLaunched = false;
    private int savedHotbarSlot = -1;
    public final ModeProperty mode = new ModeProperty("mode", 0, new String[]{"FIREBALL", "FIREBALL_MANUAL", "FIREBALL_HIGH", "FIREBALL_FLAT"});
    public final FloatProperty motion = new FloatProperty("motion", 1.0F, 1.0F, 20.0F);
    public final FloatProperty speedMotion = new FloatProperty("speed-motion", 1.0F, 1.0F, 20.0F);
    public final PercentProperty strafe = new PercentProperty("strafe", 0);
    public final BooleanProperty onyaw = new BooleanProperty("yaw", false);

    public LongJump() {
        super("LongJump", false, 0);
    }

    private int findFireballInHotbar() {
        if (mc.thePlayer == null) {
            return -1;
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack != null && stack.getItem() instanceof ItemFireball) {
                return i;
            }
        }
        return -1;
    }

    private double getMotionFactor() {
        return MoveUtil.getSpeedLevel() > 0
                ? (double) this.speedMotion.getValue()
                : (double) this.motion.getValue();
    }

    public boolean canStartJump() {
        int currentMode = this.mode.getValue();
        return currentMode == 0 || currentMode == 2 || currentMode == 3;
    }

    public boolean isAutoMode() {
        return this.canStartJump();
    }

    public boolean isManualMode() {
        return this.mode.getValue() == 1;
    }

    public boolean isLongJumpMode() {
        return this.isAutoMode() || this.isManualMode();
    }

    public boolean isFireballMode() {
        return this.isLongJumpMode();
    }

    public boolean isWaitingForFireball() {
        return !this.fireballTimer.hasTimeElapsed(1000L) && !this.isJumping;
    }

    public boolean isJumping() {
        return this.isJumping;
    }

    @EventTarget(priority = 100)
    public void onKnockback(KnockbackEvent event) {
        if (this.isEnabled() && !event.isCancelled()) {
            if ((this.isManualMode() || this.isAutoMode()) && this.isWaitingForFireball()) {
                event.setCancelled(true);
                this.isJumping = true;
                this.tickCounter = 0;
            }
        }
    }

    @EventTarget(priority = 100)
    public void onTick(TickEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.isAutoMode() && !this.fireballLaunched && this.readyToUseFireball) {
            int slot = this.findFireballInHotbar();
            if (slot != -1) {
                this.savedHotbarSlot = mc.thePlayer.inventory.currentItem;
                mc.thePlayer.inventory.currentItem = slot;
                ((IAccessorPlayerControllerMP) mc.playerController).callSyncCurrentPlayItem();
                PacketUtil.sendPacket(new C08PacketPlayerBlockPlacement(mc.thePlayer.getHeldItem()));
                this.fireballTimer.reset();
                this.fireballLaunched = true;
            }
        }
    }

    @EventTarget(priority = 100)
    public void onPostTick(PostTickEvent event) {
        if (this.savedHotbarSlot != -1) {
            mc.thePlayer.inventory.currentItem = this.savedHotbarSlot;
            this.savedHotbarSlot = -1;
        }
    }

    @EventTarget
    public void onUpdate(UpdateEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.isLongJumpMode() && this.isJumping) {
            this.tickCounter++;
            if (this.tickCounter == 1) {
                switch (this.mode.getValue()) {
                    case 0:
                    case 1:
                        this.jumpModeStage = 0;
                        break;
                    case 2:
                        this.jumpModeStage = 1;
                        break;
                    case 3:
                        this.jumpModeStage = MoveUtil.isForwardPressed() ? 2 : 1;
                        break;
                }
            }
            if (this.tickCounter == 2 && MoveUtil.isForwardPressed()) {
                MoveUtil.setSpeed(MoveUtil.getSpeed() * this.getMotionFactor());
            }
            if (this.tickCounter >= 1 && this.tickCounter <= 30) {
                switch (this.jumpModeStage) {
                    case 1:
                        if (this.tickCounter == 1) {
                            mc.thePlayer.motionY *= 0.75;
                        } else {
                            double motionY = mc.thePlayer.motionY / 0.98F + 0.055;
                            if (motionY > 0.0) {
                                mc.thePlayer.motionY = motionY;
                            }
                        }
                        break;
                    case 2:
                        if (this.tickCounter == 1) {
                            mc.thePlayer.motionY *= 0.75;
                        } else {
                            mc.thePlayer.motionY = 0.01 + (double) this.tickCounter * 0.003;
                        }
                        break;
                }
            }
            if (this.tickCounter >= 30) {
                this.isJumping = false;
                this.tickCounter = 0;
                this.jumpModeStage = 0;
                if (this.isAutoMode()) {
                    this.setEnabled(false);
                }
                return;
            }
        }
        if (this.isAutoMode() && !this.isJumping) {
            if (this.jumpTimer.hasTimeElapsed(1500L)) {
                this.setEnabled(false);
                return;
            }
            this.readyToUseFireball = true;
            float yaw = !this.onyaw.getValue()
                    ? mc.thePlayer.rotationYaw
                    : RotationUtil.quantizeAngle(mc.thePlayer.rotationYaw - 180.0F - RandomUtil.nextFloat(0.0F, 1.0F));
            float pitch = RotationUtil.quantizeAngle(89.0F + RandomUtil.nextFloat(-0.25F, 0.25F));
            event.setRotation(yaw, pitch, 4);
            event.setMoveYaw(yaw, 4);
        }
    }

    @EventTarget
    public void onRightClickDelay(RightClickDelayEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (RotationState.isRotated()
                && RotationState.getPriority() == 4.0F
                && MoveUtil.isForwardPressed()) {
            MoveUtil.fixStrafe(RotationState.getMoveYaw());
        }
    }

    @EventTarget
    public void onStrafe(StrafeEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.isLongJumpMode()
                && this.isJumping
                && this.tickCounter >= 5
                && this.tickCounter <= 30
                && this.strafe.getValue() > 0) {
            double speed = MoveUtil.getSpeed();
            MoveUtil.setSpeed(speed * (double) ((float) (100 - this.strafe.getValue()) / 100.0F), MoveUtil.getMoveYaw());
            MoveUtil.addSpeed(speed * (double) ((float) this.strafe.getValue() / 100.0F), MoveUtil.getDirectionYaw());
            MoveUtil.setSpeed(speed);
        }
    }

    @EventTarget
    public void onKey(KeyEvent event) {
        if (event.getKey() == mc.gameSettings.keyBindUseItem.getKeyCode()) {
            ItemStack stack = mc.thePlayer.inventory.getCurrentItem();
            if (stack != null && stack.getItem() instanceof ItemFireball) {
                this.fireballTimer.reset();
            }
        }
    }

    @EventTarget(priority = 50)
    public void onReceivePacket(ReceivePacketEvent event) {
        if (!this.isEnabled() || event.isCancelled()) {
            return;
        }
        if (event.getPacket() instanceof S08PacketPlayerPosLook) {
            this.isJumping = false;
            this.tickCounter = 0;
            this.jumpModeStage = 0;
            if (this.isAutoMode()) {
                this.setEnabled(false);
            }
        }
    }

    @Override
    public void onEnabled() {
        this.jumpTimer.reset();
        if (this.isAutoMode() && this.findFireballInHotbar() == -1) {
            this.setEnabled(false);
            ChatUtil.sendFormatted(String.format("%s%s: &cNo fireball found in your hotbar!&r", Myau.clientName, this.getName()));
        }
    }

    @Override
    public void onDisabled() {
        this.isJumping = false;
        this.tickCounter = 0;
        this.jumpModeStage = 0;
        this.readyToUseFireball = false;
        this.fireballLaunched = false;
    }

    @Override
    public String[] getSuffix() {
        String modeName = this.mode.getModeString();
        return modeName.contains("FIREBALL")
                ? new String[]{"Fireball"}
                : new String[]{CaseFormat.UPPER_UNDERSCORE.to(CaseFormat.UPPER_CAMEL, modeName)};
    }
}
