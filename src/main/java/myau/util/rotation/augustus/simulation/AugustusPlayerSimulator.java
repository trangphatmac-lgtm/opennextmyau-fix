package myau.util.rotation.augustus.simulation;

import java.util.ArrayList;
import java.util.List;
import myau.Myau;
import myau.mixin.IAccessorEntityLivingBase;
import myau.mixin.IAccessorEntityPlayer;
import myau.module.modules.KeepSprint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EnumCreatureAttribute;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class AugustusPlayerSimulator {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public static final class MoveInputState {
        public final float moveStrafe;
        public final float moveForward;
        public final boolean jump;
        public final boolean sneak;

        public MoveInputState(float moveStrafe, float moveForward, boolean jump, boolean sneak) {
            this.moveStrafe = moveStrafe;
            this.moveForward = moveForward;
            this.jump = jump;
            this.sneak = sneak;
        }

        public static MoveInputState fromPlayer(EntityPlayerSP player) {
            return new MoveInputState(
                player.movementInput.moveStrafe,
                player.movementInput.moveForward,
                player.movementInput.jump,
                player.movementInput.sneak
            );
        }
    }

    private AugustusPlayerSimulator() {
    }

    public static double[] predictPlayerPosition(int ticks, EntityPlayerSP player) {
        return predictPlayerPosition(ticks, player, player.rotationYaw, false);
    }

    public static double[] predictPlayerPosition(int ticks, EntityPlayerSP player, float yaw, boolean ignoreSneak) {
        return predictPlayerPosition(ticks, player, player.posX, player.posY, player.posZ, yaw, MoveInputState.fromPlayer(player), ignoreSneak);
    }

    public static double[] predictPlayerPosition(
        int ticks,
        EntityPlayerSP player,
        double startX,
        double startY,
        double startZ,
        float yaw,
        MoveInputState input,
        boolean ignoreSneak
    ) {
        EntityMovementPredictor.SimState state = new EntityMovementPredictor.SimState(
            startX,
            startY,
            startZ,
            player.motionX,
            player.motionY,
            player.motionZ,
            player.onGround,
            player.getEntityBoundingBox()
        );
        double prevX = player.prevPosX;
        double prevY = player.prevPosY;
        double prevZ = player.prevPosZ;
        int jumpTicks = ((IAccessorEntityLivingBase) player).getJumpTicks();
        boolean sprinting = player.isSprinting();

        for (int i = 0; i <= ticks; i++) {
            prevX = state.x;
            prevY = state.y;
            prevZ = state.z;
            jumpTicks = stepLivePlayerTick(player, state, input.moveStrafe, input.moveForward, input.jump, player.isSneaking() && !ignoreSneak, sprinting, yaw, jumpTicks);
        }

        return new double[]{
            state.x,
            state.y,
            state.z,
            prevX,
            prevY,
            prevZ,
            state.vx,
            state.vy,
            state.vz,
            state.onGround ? 1.0 : 0.0
        };
    }

    public static ArrayList<Vec3> predictPlayerTrajectory(
        int ticks,
        EntityPlayerSP player,
        double startX,
        double startY,
        double startZ,
        MoveInputState input
    ) {
        return predictPlayerTrajectory(ticks, player, startX, startY, startZ, player.motionY, input);
    }

    public static ArrayList<Vec3> predictPlayerTrajectory(
        int ticks,
        EntityPlayerSP player,
        double startX,
        double startY,
        double startZ,
        double initialMotionY,
        MoveInputState input
    ) {
        ArrayList<Vec3> out = new ArrayList<>();
        EntityMovementPredictor.SimState state = new EntityMovementPredictor.SimState(
            startX,
            startY,
            startZ,
            player.motionX,
            initialMotionY,
            player.motionZ,
            player.onGround,
            player.getEntityBoundingBox()
        );
        int jumpTicks = ((IAccessorEntityLivingBase) player).getJumpTicks();
        boolean sprinting = player.isSprinting();
        float yaw = player.rotationYaw;

        for (int i = 0; i <= ticks; i++) {
            jumpTicks = stepLivePlayerTick(player, state, input.moveStrafe, input.moveForward, input.jump, player.isSneaking(), sprinting, yaw, jumpTicks);
            out.add(new Vec3(state.x, state.y, state.z));
        }
        return out;
    }

    public static double[] simulatePlayerSnapshotsFinal(
        EntityPlayerSP player,
        List<PlayerTickSnapshot> snapshots,
        int ticks,
        boolean ignoreSneak
    ) {
        if (snapshots == null || snapshots.isEmpty()) {
            return new double[]{player.posX, player.posY, player.posZ};
        }
        PlayerTickSnapshot first = snapshots.get(0);
        AxisAlignedBB box = first.boundingBox != null ? first.boundingBox : player.getEntityBoundingBox();
        EntityMovementPredictor.SimState state = new EntityMovementPredictor.SimState(
            first.position.xCoord,
            first.position.yCoord,
            first.position.zCoord,
            first.motion.xCoord,
            first.motion.yCoord,
            first.motion.zCoord,
            first.onGround,
            box
        );
        for (int i = 0; i <= ticks; i++) {
            PlayerTickSnapshot snap = snapshots.get(Math.min(snapshots.size() - 1, i));
            stepSnapshotTick(player, state, snap, ignoreSneak);
        }
        return new double[]{state.x, state.y, state.z};
    }

    public static ArrayList<double[]> simulatePlayerSnapshotsHistory(
        EntityPlayerSP player,
        List<PlayerTickSnapshot> snapshots,
        PlayerTickSnapshot initial,
        int ticks,
        boolean ignoreSneak
    ) {
        ArrayList<double[]> out = new ArrayList<>();
        if (initial == null) {
            out.add(new double[]{player.posX, player.posY, player.posZ});
            return out;
        }
        AxisAlignedBB box = initial.boundingBox != null ? initial.boundingBox : player.getEntityBoundingBox();
        EntityMovementPredictor.SimState state = new EntityMovementPredictor.SimState(
            initial.position.xCoord,
            initial.position.yCoord,
            initial.position.zCoord,
            initial.motion.xCoord,
            initial.motion.yCoord,
            initial.motion.zCoord,
            initial.onGround,
            box
        );
        PlayerTickSnapshot current = initial;
        for (int i = 0; i <= ticks; i++) {
            if (snapshots != null && !snapshots.isEmpty()) {
                current = snapshots.get(Math.min(snapshots.size() - 1, i));
            }
            stepSnapshotTick(player, state, current, ignoreSneak);
            out.add(new double[]{state.x, state.y, state.z});
        }
        return out;
    }

    public static Vec3 predictNextTickWithAttack(boolean simulateAttack, Entity target, float yaw) {
        EntityPlayerSP player = mc.thePlayer;
        if (player == null) {
            return new Vec3(0.0, 0.0, 0.0);
        }
        EntityMovementPredictor.SimState state = new EntityMovementPredictor.SimState(
            player.posX,
            player.posY,
            player.posZ,
            player.motionX,
            player.motionY,
            player.motionZ,
            player.onGround,
            player.getEntityBoundingBox()
        );
        boolean sprinting = player.isSprinting();
        if (simulateAttack && target != null) {
            float damage = (float) player.getEntityAttribute(SharedMonsterAttributes.attackDamage).getAttributeValue();
            float enchant = target instanceof EntityLivingBase
                ? EnchantmentHelper.getModifierForCreature(player.getHeldItem(), ((EntityLivingBase) target).getCreatureAttribute())
                : EnchantmentHelper.getModifierForCreature(player.getHeldItem(), EnumCreatureAttribute.UNDEFINED);
            if ((damage > 0.0F || enchant > 0.0F) && !target.isEntityInvulnerable(DamageSource.causePlayerDamage(player))) {
                int kb = EnchantmentHelper.getKnockbackModifier(player);
                if (sprinting) {
                    kb++;
                }
                if (kb > 0) {
                    boolean keepSprint = Myau.moduleManager != null
                        && Myau.moduleManager.modules.get(KeepSprint.class) != null
                        && Myau.moduleManager.modules.get(KeepSprint.class).isEnabled();
                    if (!keepSprint) {
                        state.vx *= 0.6;
                        state.vz *= 0.6;
                        sprinting = false;
                    }
                }
            }
        }
        int jumpTicks = ((IAccessorEntityLivingBase) player).getJumpTicks();
        stepLivePlayerTick(
            player,
            state,
            player.movementInput.moveStrafe,
            player.movementInput.moveForward,
            player.movementInput.jump,
            player.isSneaking(),
            sprinting,
            yaw,
            jumpTicks
        );
        return new Vec3(state.x, state.y, state.z);
    }

    private static int stepLivePlayerTick(
        EntityPlayerSP player,
        EntityMovementPredictor.SimState state,
        float moveStrafe,
        float moveForward,
        boolean jump,
        boolean clampSneak,
        boolean sprinting,
        float yaw,
        int jumpTicks
    ) {
        if (player.isUsingItem() && !player.isRiding()) {
            moveStrafe *= 0.2F;
            moveForward *= 0.2F;
        }
        if (jumpTicks > 0) {
            jumpTicks--;
        }
        if (Math.abs(state.vx) < EntityMovementPredictor.MOTION_ZERO_THRESHOLD) {
            state.vx = 0.0;
        }
        if (Math.abs(state.vy) < EntityMovementPredictor.MOTION_ZERO_THRESHOLD) {
            state.vy = 0.0;
        }
        if (Math.abs(state.vz) < EntityMovementPredictor.MOTION_ZERO_THRESHOLD) {
            state.vz = 0.0;
        }

        if (jump) {
            if (state.onGround && jumpTicks == 0) {
                state.vy = (double) ((IAccessorEntityLivingBase) player).callGetJumpUpwardsMotion();
                if (player.isPotionActive(Potion.jump)) {
                    state.vy += (double) ((float) (player.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 0.1F);
                }
                if (sprinting) {
                    float rad = yaw * 0.017453292F;
                    state.vx -= (double) (MathHelper.sin(rad) * 0.2F);
                    state.vz += (double) (MathHelper.cos(rad) * 0.2F);
                }
                jumpTicks = 10;
            }
        } else {
            jumpTicks = 0;
        }

        moveStrafe *= 0.98F;
        moveForward *= 0.98F;

        float slipperiness = 0.91F;
        if (state.onGround) {
            slipperiness = player.worldObj.getBlockState(
                new BlockPos(MathHelper.floor_double(state.x), MathHelper.floor_double(state.y) - 1, MathHelper.floor_double(state.z))
            ).getBlock().slipperiness * 0.91F;
        }

        float frictionFactor = 0.16277136F / (slipperiness * slipperiness * slipperiness);
        float moveFactor = state.onGround ? player.getAIMoveSpeed() * frictionFactor : player.jumpMovementFactor;
        applyMoveFlying(state, moveStrafe, moveForward, moveFactor, yaw);

        float drag = 0.91F;
        if (state.onGround) {
            drag = mc.theWorld.getBlockState(
                new BlockPos(MathHelper.floor_double(state.x), MathHelper.floor_double(state.y) - 1, MathHelper.floor_double(state.z))
            ).getBlock().slipperiness * 0.91F;
        }

        EntityMovementPredictor.moveWithCollisions(player, state, state.onGround && clampSneak, player.stepHeight);
        EntityMovementPredictor.applyGravityAndDrag(player, state, drag);
        return jumpTicks;
    }

    private static void stepSnapshotTick(
        EntityPlayerSP player,
        EntityMovementPredictor.SimState state,
        PlayerTickSnapshot snap,
        boolean ignoreSneak
    ) {
        float moveStrafe = snap.moveStrafe;
        float moveForward = snap.moveForward;
        if (player.isUsingItem() && !player.isRiding()) {
            moveStrafe *= 0.2F;
            moveForward *= 0.2F;
        }
        if (Math.abs(state.vx) < EntityMovementPredictor.MOTION_ZERO_THRESHOLD) {
            state.vx = 0.0;
        }
        if (Math.abs(state.vy) < EntityMovementPredictor.MOTION_ZERO_THRESHOLD) {
            state.vy = 0.0;
        }
        if (Math.abs(state.vz) < EntityMovementPredictor.MOTION_ZERO_THRESHOLD) {
            state.vz = 0.0;
        }
        if (snap.jumping && state.onGround) {
            state.vy = (double) ((IAccessorEntityLivingBase) player).callGetJumpUpwardsMotion();
            if (player.isPotionActive(Potion.jump)) {
                state.vy += (double) ((float) (player.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 0.1F);
            }
            if (snap.sprinting) {
                float rad = snap.yaw * 0.017453292F;
                state.vx -= (double) (MathHelper.sin(rad) * 0.2F);
                state.vz += (double) (MathHelper.cos(rad) * 0.2F);
            }
        }
        moveStrafe *= 0.98F;
        moveForward *= 0.98F;

        float slipperiness = 0.91F;
        if (state.onGround) {
            slipperiness = player.worldObj.getBlockState(
                new BlockPos(MathHelper.floor_double(state.x), MathHelper.floor_double(state.y) - 1, MathHelper.floor_double(state.z))
            ).getBlock().slipperiness * 0.91F;
        }
        float frictionFactor = 0.16277136F / (slipperiness * slipperiness * slipperiness);
        float moveFactor;
        if (state.onGround) {
            moveFactor = snap.aiMoveSpeed * frictionFactor;
        } else {
            float speedInAir = ((IAccessorEntityPlayer) player).getSpeedInAir();
            moveFactor = snap.sprinting ? (float) ((double) speedInAir + (double) speedInAir * 0.3) : speedInAir;
        }
        applyMoveFlying(state, moveStrafe, moveForward, moveFactor, snap.yaw);

        float drag = 0.91F;
        if (state.onGround) {
            drag = mc.theWorld.getBlockState(
                new BlockPos(MathHelper.floor_double(state.x), MathHelper.floor_double(state.y) - 1, MathHelper.floor_double(state.z))
            ).getBlock().slipperiness * 0.91F;
        }
        EntityMovementPredictor.moveWithCollisions(player, state, state.onGround && snap.sneaking && !ignoreSneak, player.stepHeight);
        EntityMovementPredictor.applyGravityAndDrag(player, state, drag);
    }

    private static void applyMoveFlying(
        EntityMovementPredictor.SimState state,
        float strafe,
        float forward,
        float friction,
        float yaw
    ) {
        float distSq = strafe * strafe + forward * forward;
        if (distSq >= 1.0E-4F) {
            float dist = MathHelper.sqrt_float(distSq);
            if (dist < 1.0F) {
                dist = 1.0F;
            }
            float scale = friction / dist;
            strafe *= scale;
            forward *= scale;
            float sinYaw = MathHelper.sin(yaw * 3.1415927F / 180.0F);
            float cosYaw = MathHelper.cos(yaw * 3.1415927F / 180.0F);
            state.vx += (double) (strafe * cosYaw - forward * sinYaw);
            state.vz += (double) (forward * cosYaw + strafe * sinYaw);
        }
    }
}
