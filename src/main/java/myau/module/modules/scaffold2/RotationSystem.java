package myau.module.modules.scaffold2;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.entity.Entity;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S2DPacketOpenWindow;
import net.minecraft.network.play.server.S2EPacketCloseWindow;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class RotationSystem {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private RotationSystem() {
    }

    public enum MovementCorrection {
        OFF,
        STRICT,
        SILENT,
        CHANGE_LOOK
    }

    public static double getGcd() {
        float f = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
        double base = (double) (f * f * f * 8.0F);
        return (float) (base * 0.15);
    }

    public static float angleDiff(float a, float b) {
        return MathHelper.wrapAngleTo180_float(a - b);
    }

    public static float alignYawToPlayer(EntityPlayerSP player, Rotation rot) {
        return rot.yaw + angleDiff(player.rotationYaw, rot.yaw);
    }

    public static void applyToPlayer(EntityPlayerSP player, Rotation rot, ScaffoldRotationManager mgr) {
        Rotation norm = rot.normalize(mgr);
        player.prevRotationPitch = player.rotationPitch;
        player.prevRotationYaw = player.rotationYaw;
        player.renderYawOffset = player.rotationYaw;
        player.prevRenderYawOffset = player.rotationYaw;
        player.rotationYaw = norm.yaw;
        player.rotationPitch = norm.pitch;
    }

    public static Rotation fromEntity(Entity entity) {
        return new Rotation(entity.rotationYaw, entity.rotationPitch, true);
    }

    public static Rotation fromEntityPrev(Entity entity) {
        return new Rotation(entity.prevRotationYaw, entity.prevRotationPitch, true);
    }

    public static final class RotationDelta {
        public final float deltaYaw;
        public final float deltaPitch;

        public RotationDelta(float deltaYaw, float deltaPitch) {
            this.deltaYaw = deltaYaw;
            this.deltaPitch = deltaPitch;
        }

        public float length() {
            return (float) Math.hypot(this.deltaYaw, this.deltaPitch);
        }
    }

    public static final class Rotation {
        public static final Rotation ZERO = new Rotation(0.0F, 0.0F);

        public final float yaw;
        public final float pitch;
        public final boolean normalized;

        public Rotation(float yaw, float pitch) {
            this(yaw, pitch, false);
        }

        public Rotation(float yaw, float pitch, boolean normalized) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.normalized = normalized;
        }

        public Vec3 toDirectionVec() {
            return VecMath.directionFromRotation(this.pitch, this.yaw);
        }

        public RotationDelta deltaTo(Rotation target) {
            return new RotationDelta(angleDiff(target.yaw, this.yaw), angleDiff(target.pitch, this.pitch));
        }

        public float angleTo(Rotation target) {
            return Math.min(this.deltaTo(target).length(), 180.0F);
        }

        public boolean isApprox(Rotation other) {
            return this.angleTo(other) <= 2.0F;
        }

        public Rotation add(float dPitch, float dYaw) {
            return new Rotation(this.yaw + dYaw, this.pitch + dPitch);
        }

        public Rotation lerp(Rotation target, float t) {
            return new Rotation(
                t * (target.yaw - this.yaw) + this.yaw,
                t * (target.pitch - this.pitch) + this.pitch
            );
        }

        public Rotation towards(Rotation target, float hSpeed, float vSpeed) {
            RotationDelta delta = this.deltaTo(target);
            float dist = delta.length();
            if (dist == 0.0F) {
                return this;
            }
            float maxYaw = Math.abs(delta.deltaYaw / dist) * hSpeed;
            float maxPitch = Math.abs(delta.deltaPitch / dist) * vSpeed;
            return this.add(
                VecMath.clamp(delta.deltaPitch, -maxPitch, maxPitch),
                VecMath.clamp(delta.deltaYaw, -maxYaw, maxYaw)
            );
        }

        public Rotation normalize(ScaffoldRotationManager mgr) {
            if (this.normalized) {
                return this;
            }
            double gcd = getGcd();
            Rotation ref = mgr != null ? mgr.getCurrentRotation() : null;
            if (ref == null) {
                ref = mc.thePlayer != null ? fromEntity(mc.thePlayer) : ZERO;
            }
            RotationDelta delta = ref.deltaTo(this);
            double dy = Math.round(delta.deltaYaw / gcd) * gcd;
            double dp = Math.round(delta.deltaPitch / gcd) * gcd;
            float nextYaw = ref.yaw + (float) dy;
            float nextPitch = MathHelper.clamp_float(ref.pitch + (float) dp, -90.0F, 90.0F);
            return new Rotation(nextYaw, nextPitch, true);
        }

        public static Rotation fromVector(Vec3 vec) {
            return fromDelta(vec.xCoord, vec.yCoord, vec.zCoord);
        }

        public static Rotation fromDelta(double dx, double dy, double dz) {
            return new Rotation(
                MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F),
                MathHelper.wrapAngleTo180_float((float) (-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))))
            );
        }

        public static Rotation lookingAt(Vec3 target, Vec3 from) {
            return fromVector(VecMath.sub(target, from));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Rotation)) {
                return false;
            }
            Rotation r = (Rotation) o;
            return Float.compare(r.yaw, this.yaw) == 0
                && Float.compare(r.pitch, this.pitch) == 0
                && this.normalized == r.normalized;
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.yaw, this.pitch, this.normalized);
        }
    }

    @FunctionalInterface
    public interface RotationModifier {
        Rotation apply(RotationPlan plan, Rotation current, Rotation target);
    }

    public static final class RotationPlan {
        public final Rotation targetRotation;
        public final List<RotationModifier> modifiers;
        public final int ticksUntilReset;
        public final float resetThreshold;
        public final boolean considerInventory;
        public final MovementCorrection movementCorrection;

        public RotationPlan(
            Rotation targetRotation,
            List<RotationModifier> modifiers,
            int ticksUntilReset,
            float resetThreshold,
            boolean considerInventory,
            MovementCorrection movementCorrection
        ) {
            this.targetRotation = targetRotation;
            this.modifiers = modifiers;
            this.ticksUntilReset = ticksUntilReset;
            this.resetThreshold = resetThreshold;
            this.considerInventory = considerInventory;
            this.movementCorrection = movementCorrection;
        }

        public Rotation nextRotation(Rotation current, boolean resetting) {
            Rotation target = resetting ? fromEntity(mc.thePlayer) : this.targetRotation;
            if (this.modifiers.isEmpty()) {
                return target;
            }
            Rotation out = target;
            for (RotationModifier modifier : this.modifiers) {
                out = modifier.apply(this, current, out);
            }
            return out;
        }
    }

    public static final class RotationJitter {
        private int lastStep = 0;

        public float apply(float yaw, double varianceDegrees) {
            if (varianceDegrees <= 0.0) {
                return yaw;
            }
            double gcd = getGcd();
            if (gcd <= 0.0) {
                return yaw;
            }
            int maxSteps = Math.max(1, (int) Math.floor(varianceDegrees / gcd));
            return (float) (yaw + this.nextStep(maxSteps) * gcd);
        }

        private int nextStep(int maxSteps) {
            if (maxSteps <= 1) {
                this.lastStep = this.lastStep > 0 ? -1 : 1;
                return this.lastStep;
            }
            int step;
            do {
                do {
                    step = ThreadLocalRandom.current().nextInt(-maxSteps, maxSteps + 1);
                } while (step == 0);
            } while (step == this.lastStep);
            this.lastStep = step;
            return step;
        }
    }

    public static final class InventoryOpenTracker {
        private boolean serverInventoryOpen = false;

        public boolean isInventoryOpen() {
            return mc.currentScreen instanceof GuiInventory || this.serverInventoryOpen;
        }

        public void onPacket(Packet<?> packet, boolean cancelled) {
            if (cancelled) {
                return;
            }
            if (packet instanceof C0EPacketClickWindow) {
                this.serverInventoryOpen = ((C0EPacketClickWindow) packet).getWindowId() == 0;
            } else if (packet instanceof C0DPacketCloseWindow
                || packet instanceof S2EPacketCloseWindow
                || packet instanceof S2DPacketOpenWindow) {
                this.serverInventoryOpen = false;
            }
        }

        public void reset() {
            this.serverInventoryOpen = false;
        }
    }

    public static final class SmootherConfig {
        public int smoothMode; // 0=Linear, 1=Acceleration, 2=Sigmoid
        public float linearHMin, linearHMax, linearVMin, linearVMax;
        public float accelYawMin, accelYawMax, accelPitchMin, accelPitchMax;
        public boolean accelErrorEnabled;
        public float accelErrorYaw, accelErrorPitch;
        public boolean constErrorEnabled;
        public float constErrorYaw, constErrorPitch;
        public boolean sigmoidDecelEnabled;
        public float sigmoidDecelSharpness, sigmoidDecelHalfDist;
        public float sigmoidHMin, sigmoidHMax, sigmoidVMin, sigmoidVMax;
        public float sigmoidSharpness, sigmoidHalfDist;
    }

    public static float randomFloat(float min, float max) {
        if (max <= min) {
            return min;
        }
        return (float) ThreadLocalRandom.current().nextDouble(min, max);
    }

    public static double randomDouble(double min, double max) {
        if (max <= min) {
            return min;
        }
        return ThreadLocalRandom.current().nextDouble(min, max);
    }

    public static int randomInt(int min, int max) {
        if (max <= min) {
            return min;
        }
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    private static float sigmoidFactor(float angleDist, float sharpness, float halfDist) {
        double x = angleDist / 120.0F;
        return VecMath.clamp((float) (1.0 / (1.0 + Math.exp(-sharpness * (x - halfDist)))), 0.0F, 180.0F);
    }

    private static float applyError(float val, float accelErr, float constErr) {
        float a = accelErr <= 0.0F ? 0.0F : (float) (-accelErr + Math.random() * (2.0F * accelErr));
        float c = constErr <= 0.0F ? 0.0F : (float) (-constErr + Math.random() * (2.0F * constErr));
        return val * a + c;
    }

    private static float clampAccelStep(float desiredDelta, float prevDelta, float minAccel, float maxAccel, float decelFactor) {
        return VecMath.clamp(angleDiff(desiredDelta, prevDelta), minAccel, maxAccel) * decelFactor;
    }

    public static RotationModifier createAngleSmoother(final SmootherConfig cfg, final ScaffoldRotationManager mgr) {
        return (plan, current, target) -> {
            switch (cfg.smoothMode) {
                case 1: { // Acceleration
                    Rotation prev = mgr.getPreviousRotation();
                    if (prev == null) {
                        prev = fromEntityPrev(mc.thePlayer);
                    }
                    RotationDelta prevDelta = prev.deltaTo(current);
                    RotationDelta desiredDelta = current.deltaTo(target);
                    float decel = cfg.sigmoidDecelEnabled
                        ? sigmoidFactor(desiredDelta.length(), cfg.sigmoidDecelSharpness, cfg.sigmoidDecelHalfDist)
                        : 1.0F;
                    float yawAccel = randomFloat(cfg.accelYawMin, cfg.accelYawMax);
                    float pitchAccel = randomFloat(cfg.accelPitchMin, cfg.accelPitchMax);
                    float dYaw = clampAccelStep(desiredDelta.deltaYaw, prevDelta.deltaYaw, -yawAccel, yawAccel, decel);
                    float dPitch = clampAccelStep(desiredDelta.deltaPitch, prevDelta.deltaPitch, -pitchAccel, pitchAccel, decel);
                    float yawErr = applyError(
                        dYaw,
                        cfg.accelErrorEnabled ? cfg.accelErrorYaw : 0.0F,
                        cfg.constErrorEnabled ? cfg.constErrorYaw : 0.0F
                    );
                    float pitchErr = applyError(
                        dPitch,
                        cfg.accelErrorEnabled ? cfg.accelErrorPitch : 0.0F,
                        cfg.constErrorEnabled ? cfg.constErrorPitch : 0.0F
                    );
                    return new Rotation(
                        current.yaw + prevDelta.deltaYaw + dYaw + yawErr,
                        current.pitch + prevDelta.deltaPitch + dPitch + pitchErr
                    );
                }
                case 2: { // Sigmoid
                    float dist = current.angleTo(target);
                    float h = plan != null ? randomFloat(cfg.sigmoidHMin, cfg.sigmoidHMax) : cfg.sigmoidHMin;
                    float v = plan != null ? randomFloat(cfg.sigmoidVMin, cfg.sigmoidVMax) : cfg.sigmoidVMin;
                    float sf = sigmoidFactor(dist, cfg.sigmoidSharpness, cfg.sigmoidHalfDist);
                    float hs = VecMath.clamp(sf * h, 0.0F, 180.0F);
                    float vs = VecMath.clamp(sf * v, 0.0F, 180.0F);
                    return current.towards(target, hs, vs);
                }
                default: { // Linear
                    float h = plan != null ? randomFloat(cfg.linearHMin, cfg.linearHMax) : cfg.linearHMin;
                    float v = plan != null ? randomFloat(cfg.linearVMin, cfg.linearVMax) : cfg.linearVMin;
                    return current.towards(target, h, v);
                }
            }
        };
    }

    public static int estimateTicksToTarget(SmootherConfig cfg, ScaffoldRotationManager mgr, Rotation from, Rotation to) {
        if (from == null || to == null) {
            return 0;
        }
        if (cfg.smoothMode == 1) {
            Rotation prev = mgr.getPreviousRotation();
            if (prev == null) {
                prev = fromEntityPrev(mc.thePlayer);
            }
            RotationDelta prevDelta = prev.deltaTo(from);
            RotationDelta desiredDelta = from.deltaTo(to);
            if (Math.abs(desiredDelta.deltaYaw) < 1.0E-5F && Math.abs(desiredDelta.deltaPitch) < 1.0E-5F) {
                return 0;
            }
            float decel = cfg.sigmoidDecelEnabled
                ? sigmoidFactor(desiredDelta.length(), cfg.sigmoidDecelSharpness, cfg.sigmoidDecelHalfDist)
                : 1.0F;
            float yawAccel = randomFloat(cfg.accelYawMin, cfg.accelYawMax);
            float pitchAccel = randomFloat(cfg.accelPitchMin, cfg.accelPitchMax);
            float dYaw = clampAccelStep(desiredDelta.deltaYaw, prevDelta.deltaYaw, -yawAccel, yawAccel, decel);
            float dPitch = clampAccelStep(desiredDelta.deltaPitch, prevDelta.deltaPitch, -pitchAccel, pitchAccel, decel);
            float stepX = prevDelta.deltaYaw + dYaw + applyError(
                dYaw,
                cfg.accelErrorEnabled ? cfg.accelErrorYaw : 0.0F,
                cfg.constErrorEnabled ? cfg.constErrorYaw : 0.0F
            );
            float stepY = prevDelta.deltaPitch + dPitch + applyError(
                dPitch,
                cfg.accelErrorEnabled ? cfg.accelErrorPitch : 0.0F,
                cfg.constErrorEnabled ? cfg.constErrorPitch : 0.0F
            );
            if ((Math.abs(stepX) < 1.0E-5F && Math.abs(stepY) < 1.0E-5F)
                || (Math.abs(desiredDelta.deltaYaw) < Math.abs(stepX) && Math.abs(desiredDelta.deltaPitch) < Math.abs(stepY))) {
                return 0;
            }
            double tx = Math.floor(Math.abs(desiredDelta.deltaYaw) / Math.abs(stepX));
            double ty = Math.floor(Math.abs(desiredDelta.deltaPitch) / Math.abs(stepY));
            return !Double.isNaN(tx) && !Double.isNaN(ty) ? (int) Math.max(tx, ty) : 0;
        }
        RotationModifier smoother = createAngleSmoother(cfg, mgr);
        int ticks = -1;
        Rotation cur = from;
        do {
            ticks++;
            cur = smoother.apply(null, cur, to);
        } while (!cur.isApprox(to) && ticks < 80);
        return ticks;
    }

    public static final class ScaffoldRotationManager {
        private final InventoryOpenTracker inventoryTracker = new InventoryOpenTracker();
        private Rotation serverRotation = Rotation.ZERO;
        private Rotation previousRotation = null;
        private Rotation currentRotation = null;
        private Rotation playerRotationSnapshot = null;
        private RotationPlan pendingPlan = null;
        private int pendingExpireTick = 0;
        private int tickCounter = 0;
        private RotationPlan activePlan = null;

        public InventoryOpenTracker getInventoryTracker() {
            return this.inventoryTracker;
        }

        public Rotation getServerRotation() {
            return this.serverRotation;
        }

        public Rotation getCurrentRotation() {
            return this.currentRotation;
        }

        public Rotation getPreviousRotation() {
            return this.previousRotation;
        }

        public RotationPlan getEffectivePlan() {
            RotationPlan p = this.getActivePendingPlan();
            return p != null ? p : this.activePlan;
        }

        public void setCurrentRotation(Rotation rot) {
            if (rot == null) {
                this.previousRotation = null;
            } else if (this.currentRotation != null) {
                this.previousRotation = this.currentRotation;
            } else {
                this.previousRotation = mc.thePlayer != null ? fromEntity(mc.thePlayer) : Rotation.ZERO;
            }
            this.currentRotation = rot;
        }

        public void requestRotation(RotationPlan plan) {
            int duration = plan.movementCorrection == MovementCorrection.CHANGE_LOOK ? 1 : plan.ticksUntilReset;
            this.pendingPlan = plan;
            this.pendingExpireTick = this.tickCounter + duration;
        }

        private RotationPlan getActivePendingPlan() {
            if (this.pendingPlan != null && this.pendingExpireTick <= this.tickCounter) {
                this.pendingPlan = null;
            }
            return this.pendingPlan;
        }

        public boolean canApplyPlan(RotationPlan plan) {
            if (!plan.considerInventory) {
                return true;
            }
            return !this.inventoryTracker.isInventoryOpen() && !(mc.currentScreen instanceof GuiContainer);
        }

        public void update() {
            if (mc.thePlayer == null || mc.theWorld == null) {
                return;
            }
            Rotation playerRot = fromEntity(mc.thePlayer);
            this.playerRotationSnapshot = playerRot;
            RotationPlan effective = this.getEffectivePlan();
            if (effective == null) {
                return;
            }
            RotationPlan pending = this.getActivePendingPlan();
            if (this.canApplyPlan(effective)) {
                Rotation cur = this.currentRotation != null ? this.currentRotation : playerRot;
                Rotation next = effective.nextRotation(cur, pending == null).normalize(this);
                float distToReal = next.angleTo(playerRot);
                if (pending == null && (effective.movementCorrection == MovementCorrection.CHANGE_LOOK
                    || effective.modifiers.isEmpty()
                    || distToReal <= effective.resetThreshold)) {
                    if (this.currentRotation != null) {
                        mc.thePlayer.rotationYaw = alignYawToPlayer(mc.thePlayer, this.currentRotation);
                        mc.thePlayer.renderArmYaw = mc.thePlayer.rotationYaw;
                        mc.thePlayer.prevRenderArmYaw = mc.thePlayer.rotationYaw;
                    }
                    this.setCurrentRotation(null);
                    this.activePlan = null;
                    this.tickCounter++;
                    return;
                }
                this.setCurrentRotation(next);
                this.activePlan = effective;
            }
            this.tickCounter++;
        }

        public void onRenderFrame(float partialTicks) {
            if (mc.thePlayer == null || mc.theWorld == null) {
                return;
            }
            RotationPlan effective = this.getEffectivePlan();
            if (effective != null && this.canApplyPlan(effective)
                && effective.movementCorrection == MovementCorrection.CHANGE_LOOK) {
                if (this.playerRotationSnapshot != null && this.currentRotation != null) {
                    Rotation lerped = this.playerRotationSnapshot.lerp(this.currentRotation, partialTicks);
                    applyToPlayer(mc.thePlayer, lerped, this);
                }
            }
        }

        public void onPacket(Packet<?> packet, boolean cancelled) {
            this.inventoryTracker.onPacket(packet, cancelled);
            Rotation updated = null;
            if (packet instanceof C03PacketPlayer) {
                C03PacketPlayer p = (C03PacketPlayer) packet;
                if (!p.getRotating()) {
                    return;
                }
                updated = new Rotation(p.getYaw(), p.getPitch(), true);
            } else if (packet instanceof S08PacketPlayerPosLook) {
                S08PacketPlayerPosLook p = (S08PacketPlayerPosLook) packet;
                updated = new Rotation(p.getYaw(), p.getPitch(), true);
            }
            if (updated != null && !cancelled) {
                this.serverRotation = updated;
            }
        }

        public void clearPending() {
            this.pendingPlan = null;
        }

        public void resetAll() {
            this.pendingPlan = null;
            this.activePlan = null;
            this.currentRotation = null;
            this.previousRotation = null;
            this.playerRotationSnapshot = null;
            this.inventoryTracker.reset();
        }
    }

    public static RotationPlan wrapWithModifier(RotationPlan plan, RotationModifier wrapper) {
        return new RotationPlan(
            plan.targetRotation,
            Collections.singletonList(wrapper),
            plan.ticksUntilReset,
            plan.resetThreshold,
            plan.considerInventory,
            plan.movementCorrection
        );
    }
}
