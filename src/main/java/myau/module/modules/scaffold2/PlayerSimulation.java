package myau.module.modules.scaffold2;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import myau.Myau;
import myau.module.modules.Timer;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

public final class PlayerSimulation {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private static int airTicks = 0;
    private static int groundTicks = 0;
    private static float untransformedForward = 0.0F;
    private static float untransformedStrafe = 0.0F;

    private static SimulationCache localCache = null;

    private PlayerSimulation() {
    }

    public static void onTickUpdate() {
        if (mc.thePlayer == null) {
            airTicks = 0;
            groundTicks = 0;
        } else if (mc.thePlayer.onGround) {
            airTicks = 0;
            groundTicks++;
        } else {
            groundTicks = 0;
            airTicks++;
        }
    }

    public static void onWorldLoad() {
        airTicks = 0;
        groundTicks = 0;
        localCache = null;
    }

    public static void setUntransformedInput(float forward, float strafe) {
        untransformedForward = forward;
        untransformedStrafe = strafe;
    }

    public static MoveInput.DirectionalInput getUntransformedInput() {
        if (mc.thePlayer == null || mc.thePlayer.movementInput == null) {
            return MoveInput.NONE;
        }
        return new MoveInput.DirectionalInput(untransformedForward, untransformedStrafe);
    }

    public static int getAirTicks() {
        return airTicks;
    }

    public static int getGroundTicks() {
        return groundTicks;
    }

    public static boolean isMovingInput(EntityPlayerSP player) {
        return player != null && player.movementInput != null
            && (player.movementInput.moveForward != 0.0F || player.movementInput.moveStrafe != 0.0F);
    }

    public static Vec3 getPosition(Entity entity) {
        return new Vec3(entity.posX, entity.posY, entity.posZ);
    }

    public static Vec3 getVelocity(Entity entity) {
        return new Vec3(entity.motionX, entity.motionY, entity.motionZ);
    }

    public static Vec3 getEffectiveVelocity(EntityPlayerSP player) {
        if (player == null) {
            return VecMath.ZERO;
        }
        if (player == mc.thePlayer && Myau.moduleManager != null) {
            Timer timer = (Timer) Myau.moduleManager.modules.get(Timer.class);
            if (timer != null && timer.isMotionFrozen()) {
                return new Vec3(timer.getSavedMotionX(), timer.getSavedMotionY(), timer.getSavedMotionZ());
            }
        }
        return getVelocity(player);
    }

    public static void setVelocity(Entity entity, Vec3 vel) {
        entity.motionX = vel.xCoord;
        entity.motionY = vel.yCoord;
        entity.motionZ = vel.zCoord;
    }

    public static double getHorizontalSpeed(Entity entity) {
        return Math.sqrt(entity.motionX * entity.motionX + entity.motionZ * entity.motionZ);
    }

    public static AxisAlignedBB playerBoxAt(Vec3 pos) {
        double hw = 0.3F;
        return new AxisAlignedBB(
            pos.xCoord - hw, pos.yCoord, pos.zCoord - hw,
            pos.xCoord + hw, pos.yCoord + 1.8F, pos.zCoord + hw
        );
    }

    public static float getDirectionYaw(float baseYaw, MoveInput.DirectionalInput input) {
        float yaw = baseYaw;
        float strafeWeight;
        if (input.backwards && !input.forwards) {
            yaw += 180.0F;
            strafeWeight = -0.5F;
        } else if (input.forwards && !input.backwards) {
            strafeWeight = 0.5F;
        } else {
            strafeWeight = 1.0F;
        }
        if (input.left && !input.right) {
            yaw -= 90.0F * strafeWeight;
        }
        if (input.right && !input.left) {
            yaw += 90.0F * strafeWeight;
        }
        return yaw;
    }

    public static float getDirectionYaw(EntityPlayerSP player, MoveInput.DirectionalInput input) {
        return getDirectionYaw(player.rotationYaw, input);
    }

    public static float getCurrentDirectionYaw(EntityPlayerSP player) {
        return getDirectionYaw(player.rotationYaw, getUntransformedInput());
    }

    public static Vec3 movementInputToVelocity(Vec3 input, float speed, float yaw) {
        double lenSq = VecMath.lengthSqr(input);
        if (lenSq < 1.0E-7) {
            return VecMath.ZERO;
        }
        Vec3 scaled = VecMath.scale(lenSq > 1.0 ? input.normalize() : input, speed);
        float sin = MathHelper.sin(yaw * (float) Math.PI / 180.0F);
        float cos = MathHelper.cos(yaw * (float) Math.PI / 180.0F);
        return new Vec3(
            scaled.xCoord * cos - scaled.zCoord * sin,
            scaled.yCoord,
            scaled.zCoord * cos + scaled.xCoord * sin
        );
    }

    public static Vec3 withStrafe(Vec3 vel, double speed) {
        return withStrafe(vel, speed, 1.0, getUntransformedInput());
    }

    public static Vec3 withStrafe(Vec3 vel, double speed, double strength, MoveInput.DirectionalInput input) {
        MoveInput.DirectionalInput used = input == null ? getUntransformedInput() : input;
        return withStrafe(vel, speed, strength, used, getDirectionYaw(mc.thePlayer, used));
    }

    public static Vec3 withStrafe(Vec3 vel, double speed, double strength, MoveInput.DirectionalInput input, float yaw) {
        if (input != null && !input.isMoving()) {
            return new Vec3(0.0, vel.yCoord, 0.0);
        }
        double keep = 1.0 - strength;
        double vx = vel.xCoord * keep;
        double vz = vel.zCoord * keep;
        double rad = Math.toRadians(yaw);
        double mag = speed * strength;
        vx -= Math.sin(rad) * mag;
        vz += Math.cos(rad) * mag;
        return new Vec3(vx, vel.yCoord, vz);
    }

    public static boolean isOverAir(EntityPlayer player, Vec3 pos) {
        AxisAlignedBB box = playerBoxAt(pos)
            .expand(-0.05, 0.0, -0.05)
            .offset(0.0, -player.stepHeight, 0.0);
        return mc.theWorld.getCollidingBoundingBoxes(player, box).isEmpty();
    }

    public static boolean isCloseToEdge(EntityPlayerSP player, double distance) {
        return isCloseToEdge(player, getUntransformedInput(), distance, getPosition(player));
    }

    public static boolean isCloseToEdge(EntityPlayerSP player) {
        return isCloseToEdge(player, getUntransformedInput(), 0.1, getPosition(player));
    }

    public static boolean isCloseToEdge(EntityPlayerSP player, MoveInput.DirectionalInput input, double distance) {
        return isCloseToEdge(player, input, distance, getPosition(player));
    }

    public static boolean isCloseToEdge(EntityPlayerSP player, MoveInput.DirectionalInput input, double distance, Vec3 pos) {
        SimulatedInput simInput = SimulatedInput.fromCurrentPlayer(input, false);
        simInput.keys = new MoveInput.PlayerKeys(
            simInput.keys.forward,
            simInput.keys.backward,
            simInput.keys.left,
            simInput.keys.right,
            false,
            false,
            simInput.keys.sprint
        );
        SimulatedPlayer sim = SimulatedPlayer.fromPlayer(mc.thePlayer, simInput, getEffectiveVelocity(mc.thePlayer));
        sim.setPos(pos);
        sim.tick();

        Vec3 vel = sim.getVelocity();
        Vec3 dir;
        if (VecMath.horizontalDistanceSqr(vel) > 9.0E-6) {
            dir = VecMath.withY(vel, 0.0).normalize();
        } else {
            float yaw = getDirectionYaw(player, input);
            dir = VecMath.directionFromRotation(0.0F, yaw);
        }

        Vec3 probeStart = VecMath.add(pos, 0.0, -0.1, 0.0);
        if (MoveInput.findEdgePoint(probeStart, VecMath.fma(probeStart, distance, dir)) != null) {
            return true;
        }
        Vec3 nextPos = VecMath.add(sim.getPos(), VecMath.withY(vel, 0.0));
        return isOverAir(player, pos) || isOverAir(player, nextPos);
    }

    public static final class ClutchPrediction {
        public final Vec3 predictedEyePos;
        public final Vec3 predictedFeetPos;
        public final double eyeDistanceToTarget;
        public final boolean eyeTooFar;
        public final boolean feetBelowTarget;

        public ClutchPrediction(
            Vec3 predictedEyePos,
            Vec3 predictedFeetPos,
            double eyeDistanceToTarget,
            boolean eyeTooFar,
            boolean feetBelowTarget
        ) {
            this.predictedEyePos = predictedEyePos;
            this.predictedFeetPos = predictedFeetPos;
            this.eyeDistanceToTarget = eyeDistanceToTarget;
            this.eyeTooFar = eyeTooFar;
            this.feetBelowTarget = feetBelowTarget;
        }

        public boolean isDanger() {
            return this.eyeTooFar || this.feetBelowTarget;
        }
    }

    private static SimulatedPlayer createUnclippedSimulation(EntityPlayerSP player) {
        MoveInput.DirectionalInput input = getUntransformedInput();
        SimulatedInput simInput = SimulatedInput.fromCurrentPlayer(input, false);
        simInput.keys = new MoveInput.PlayerKeys(
            simInput.keys.forward,
            simInput.keys.backward,
            simInput.keys.left,
            simInput.keys.right,
            false,
            false,
            simInput.keys.sprint
        );
        Vec3 effectiveVel = getEffectiveVelocity(player);
        SimulatedPlayer sim = SimulatedPlayer.fromPlayer(player, simInput, effectiveVel);
        if (sim.onGround && (effectiveVel.yCoord > 0.05 || isOverAir(player, getPosition(player)))) {
            sim.onGround = false;
        }
        return sim;
    }

    public static Vec3 predictPosition(EntityPlayerSP player, int ticks) {
        if (player == null) {
            return VecMath.ZERO;
        }
        int steps = Math.max(0, ticks);
        if (steps == 0) {
            return getPosition(player);
        }
        SimulatedPlayer sim = createUnclippedSimulation(player);
        for (int i = 0; i < steps; i++) {
            sim.tick();
        }
        return sim.getPos();
    }

    public static Vec3 predictEyePosition(EntityPlayerSP player, int ticks) {
        if (player == null) {
            return VecMath.ZERO;
        }
        Vec3 feet = predictPosition(player, ticks);
        return VecMath.add(feet, 0.0, player.getEyeHeight(), 0.0);
    }

    public static boolean isEyeTooFarAfterTicks(EntityPlayerSP player, int eyeTicks, Vec3 targetPoint, double maxReach) {
        if (player == null || targetPoint == null) {
            return true;
        }
        Vec3 predictedEyePos = predictEyePosition(player, eyeTicks);
        return VecMath.distanceToSqr(predictedEyePos, targetPoint) >= maxReach * maxReach;
    }

    public static boolean isEyeTooFarAfterTicks(EntityPlayerSP player, int eyeTicks, BlockPos supportPos, double maxReach) {
        if (supportPos == null) {
            return true;
        }
        return isEyeTooFarAfterTicks(player, eyeTicks, VecMath.atCenterOf(supportPos), maxReach);
    }

    public static boolean isFeetBelowHeightAfterTicks(EntityPlayerSP player, int heightTicks, double minY) {
        if (player == null) {
            return true;
        }
        return predictPosition(player, heightTicks).yCoord < minY;
    }

    public static ClutchPrediction predictClutch(
        EntityPlayerSP player,
        int eyeTicks,
        int heightTicks,
        BlockPos supportPos,
        double maxReach
    ) {
        if (player == null) {
            return new ClutchPrediction(VecMath.ZERO, VecMath.ZERO, Double.POSITIVE_INFINITY, true, true);
        }
        int clampedEyeTicks = Math.max(0, eyeTicks);
        int clampedHeightTicks = Math.max(0, heightTicks);
        int maxTicks = Math.max(clampedEyeTicks, clampedHeightTicks);

        Vec3 eyeFeetPos = getPosition(player);
        Vec3 heightFeetPos = eyeFeetPos;
        if (maxTicks > 0) {
            SimulatedPlayer sim = createUnclippedSimulation(player);
            for (int tick = 1; tick <= maxTicks; tick++) {
                sim.tick();
                if (tick == clampedEyeTicks) {
                    eyeFeetPos = sim.getPos();
                }
                if (tick == clampedHeightTicks) {
                    heightFeetPos = sim.getPos();
                }
            }
        }
        Vec3 predictedEyePos = VecMath.add(eyeFeetPos, 0.0, player.getEyeHeight(), 0.0);
        if (supportPos == null) {
            return new ClutchPrediction(predictedEyePos, heightFeetPos, Double.POSITIVE_INFINITY, true, true);
        }
        Vec3 supportCenter = VecMath.atCenterOf(supportPos);
        double eyeDistSq = VecMath.distanceToSqr(predictedEyePos, supportCenter);
        boolean tooFar = eyeDistSq >= maxReach * maxReach;
        boolean belowSupport = heightFeetPos.yCoord < supportPos.getY();
        return new ClutchPrediction(predictedEyePos, heightFeetPos, Math.sqrt(eyeDistSq), tooFar, belowSupport);
    }

    public static boolean isPredictedClutchDanger(
        EntityPlayerSP player,
        int eyeTicks,
        int heightTicks,
        BlockPos supportPos,
        double maxReach
    ) {
        return predictClutch(player, eyeTicks, heightTicks, supportPos, maxReach).isDanger();
    }

    public static boolean isGroundBeyondDistance(EntityPlayerSP player, double maxGroundDistance) {
        if (player == null || mc.theWorld == null) {
            return false;
        }
        AxisAlignedBB box = player.getEntityBoundingBox();
        int minX = MathHelper.floor_double(box.minX + 1.0E-6);
        int maxX = MathHelper.floor_double(box.maxX - 1.0E-6);
        int minZ = MathHelper.floor_double(box.minZ + 1.0E-6);
        int maxZ = MathHelper.floor_double(box.maxZ - 1.0E-6);
        int startY = MathHelper.floor_double(box.minY - 1.0E-6);

        for (int y = startY; y >= 0 && box.minY - (y + 1.0) <= maxGroundDistance; y--) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    IBlockState state = mc.theWorld.getBlockState(pos);
                    Block block = state.getBlock();
                    if (!block.isReplaceable(mc.theWorld, pos)
                        && !block.getMaterial().isLiquid()
                        && block.getMaterial().blocksMovement()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public static void resetCache(MoveInput.DirectionalInput input, boolean safeWalkActive) {
        localCache = null;
        updateCache(input, false, safeWalkActive);
    }

    public static void updateCache(MoveInput.DirectionalInput input, boolean onlyIfChanged, boolean safeWalkActive) {
        if (mc.thePlayer == null) {
            return;
        }
        if (!onlyIfChanged || localCache == null || !localCache.getPlayer().getInput().directionalInput.equals(input)) {
            SimulatedPlayer sim = SimulatedPlayer.fromPlayer(
                mc.thePlayer,
                SimulatedInput.fromCurrentPlayer(input, safeWalkActive),
                getVelocity(mc.thePlayer)
            );
            localCache = new SimulationCache(sim);
        }
    }

    public static SimulationCache getLocalCache(boolean safeWalkActive) {
        if (localCache != null) {
            return localCache;
        }
        SimulatedPlayer sim = SimulatedPlayer.fromPlayer(
            mc.thePlayer,
            SimulatedInput.fromCurrentPlayer(getUntransformedInput(), safeWalkActive),
            getVelocity(mc.thePlayer)
        );
        localCache = new SimulationCache(sim);
        return localCache;
    }

    public static final class SimulationSnapshot {
        public final Vec3 pos;
        public final double fallDistance;
        public final Vec3 velocity;
        public final boolean onGround;
        public final boolean clipLedged;

        public SimulationSnapshot(SimulatedPlayer sim) {
            this.pos = sim.getPos();
            this.fallDistance = sim.getFallDistance();
            this.velocity = sim.getVelocity();
            this.onGround = sim.isOnGround();
            this.clipLedged = sim.isClipLedged();
        }
    }

    public static final class SimulationCache {
        private final List<SimulationSnapshot> snapshots = new ArrayList<>();
        private final SimulatedPlayer player;
        private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        private int simulatedTicks = 0;

        public SimulationCache(SimulatedPlayer player) {
            this.player = player;
            this.snapshots.add(new SimulationSnapshot(player));
        }

        public SimulatedPlayer getPlayer() {
            return this.player;
        }

        public void simulateTo(int ticks) {
            if (ticks < 0) {
                throw new IllegalStateException("ticks may not be negative");
            }
            if (this.simulatedTicks < ticks) {
                this.lock.writeLock().lock();
                try {
                    while (this.simulatedTicks < ticks) {
                        this.player.tick();
                        this.snapshots.add(new SimulationSnapshot(this.player));
                        this.simulatedTicks++;
                    }
                } finally {
                    this.lock.writeLock().unlock();
                }
            }
        }

        public SimulationSnapshot getSnapshot(int tick) {
            this.simulateTo(tick);
            this.lock.readLock().lock();
            try {
                return this.snapshots.get(tick);
            } finally {
                this.lock.readLock().unlock();
            }
        }
    }

    public static final class SimulatedInput {
        public final MoveInput.DirectionalInput directionalInput;
        public MoveInput.PlayerKeys keys;
        private boolean sprinting;
        private boolean ignoreSafeWalk;
        private boolean safeWalk;
        private float moveStrafe;
        private float moveForward;

        public SimulatedInput(
            MoveInput.DirectionalInput directionalInput,
            boolean jump,
            boolean sprint,
            boolean sneak,
            boolean ignoreSafeWalk
        ) {
            this.directionalInput = directionalInput;
            this.sprinting = sprint;
            this.ignoreSafeWalk = ignoreSafeWalk;
            this.keys = new MoveInput.PlayerKeys(
                directionalInput.forwards,
                directionalInput.backwards,
                directionalInput.left,
                directionalInput.right,
                jump,
                sneak,
                sprint
            );
        }

        public static SimulatedInput fromCurrentPlayer(MoveInput.DirectionalInput input, boolean safeWalkActive) {
            boolean jump = mc.thePlayer.movementInput != null && mc.thePlayer.movementInput.jump;
            SimulatedInput si = new SimulatedInput(
                input,
                jump,
                mc.thePlayer.isSprinting(),
                mc.thePlayer.isSneaking(),
                false
            );
            si.safeWalk = safeWalkActive;
            return si;
        }

        public void update() {
            float fwd = this.keys.forward != this.keys.backward ? (this.keys.forward ? 1.0F : -1.0F) : 0.0F;
            float str = this.keys.left == this.keys.right ? 0.0F : (this.keys.left ? 1.0F : -1.0F);
            if (this.keys.shift) {
                str = (float) (str * 0.3);
                fwd = (float) (fwd * 0.3);
            }
            this.moveStrafe = str;
            this.moveForward = fwd;
        }
    }

    public static final class SimulatedPlayer {
        private final EntityPlayer player;
        private SimulatedInput input;
        private Vec3 pos;
        private Vec3 velocity;
        private AxisAlignedBB boundingBox;
        private float yaw;
        private float pitch;
        private boolean sprinting;
        private double fallDistance;
        private int jumpingCooldown;
        private boolean isJumping;
        private boolean onGround;
        private boolean horizontalCollision;
        private boolean verticalCollision;
        private boolean clipLedged;
        private int tickCount;

        public SimulatedPlayer(
            EntityPlayer player,
            SimulatedInput input,
            Vec3 pos,
            Vec3 velocity,
            AxisAlignedBB boundingBox,
            float yaw,
            float pitch,
            boolean sprinting,
            double fallDistance,
            int jumpingCooldown,
            boolean isJumping,
            boolean onGround,
            boolean horizontalCollision,
            boolean verticalCollision
        ) {
            this.player = player;
            this.input = input;
            this.pos = pos;
            this.velocity = velocity;
            this.boundingBox = boundingBox;
            this.yaw = yaw;
            this.pitch = pitch;
            this.sprinting = sprinting;
            this.fallDistance = fallDistance;
            this.jumpingCooldown = jumpingCooldown;
            this.isJumping = isJumping;
            this.onGround = onGround;
            this.horizontalCollision = horizontalCollision;
            this.verticalCollision = verticalCollision;
        }

        public static SimulatedPlayer fromPlayer(EntityPlayer player, SimulatedInput input, Vec3 velocity) {
            boolean jumping = player instanceof EntityPlayerSP
                && ((EntityPlayerSP) player).movementInput != null
                && ((EntityPlayerSP) player).movementInput.jump;
            return new SimulatedPlayer(
                player,
                input,
                getPosition(player),
                velocity,
                player.getEntityBoundingBox(),
                player.rotationYaw,
                player.rotationPitch,
                player.isSprinting(),
                player.fallDistance,
                0,
                jumping,
                player.onGround,
                player.isCollidedHorizontally,
                player.isCollidedVertically
            );
        }

        public SimulatedInput getInput() {
            return this.input;
        }

        public Vec3 getPos() {
            return this.pos;
        }

        public void setPos(Vec3 pos) {
            this.pos = pos;
            this.boundingBox = playerBoxAt(pos);
        }

        public Vec3 getVelocity() {
            return this.velocity;
        }

        public double getFallDistance() {
            return this.fallDistance;
        }

        public boolean isOnGround() {
            return this.onGround;
        }

        public boolean isClipLedged() {
            return this.clipLedged;
        }

        private World getWorld() {
            return this.player.worldObj;
        }

        private IBlockState getBlockState(BlockPos bp) {
            return this.getWorld().getBlockState(bp);
        }

        private IBlockState getBlockUnderFeet() {
            return this.getBlockState(new BlockPos(
                MathHelper.floor_double(this.pos.xCoord),
                MathHelper.floor_double(this.boundingBox.minY) - 1,
                MathHelper.floor_double(this.pos.zCoord)
            ));
        }

        private boolean isSpaceEmpty(AxisAlignedBB bb) {
            return this.getWorld().getCollidingBoundingBoxes(this.player, bb).isEmpty();
        }

        private boolean isInWater() {
            return this.getWorld().isMaterialInBB(
                this.boundingBox.expand(0.0, -0.4F, 0.0).contract(0.001, 0.001, 0.001),
                Material.water
            );
        }

        private boolean isInLava() {
            return this.getWorld().isMaterialInBB(
                this.boundingBox.expand(-0.1F, -0.4F, -0.1F),
                Material.lava
            );
        }

        private boolean isOnLadder() {
            Block b = this.getBlockState(new BlockPos(
                MathHelper.floor_double(this.pos.xCoord),
                MathHelper.floor_double(this.boundingBox.minY),
                MathHelper.floor_double(this.pos.zCoord)
            )).getBlock();
            return b == Blocks.ladder || b == Blocks.vine;
        }

        private boolean isInWeb() {
            return this.getBlockState(VecMath.toBlockPos(this.pos)).getBlock() == Blocks.web;
        }

        private boolean shouldClipAtLedge() {
            return !this.input.ignoreSafeWalk && (this.input.keys.shift || this.input.safeWalk);
        }

        private boolean isOffsetPositionInLiquid(double dx, double dy, double dz) {
            AxisAlignedBB bb = this.boundingBox.offset(dx, dy, dz);
            return this.isSpaceEmpty(bb) && !this.getWorld().isAnyLiquid(bb);
        }

        public void tick() {
            this.clipLedged = false;
            if (this.pos.yCoord <= -70.0) {
                return;
            }
            this.input.update();
            if (this.jumpingCooldown > 0) {
                this.jumpingCooldown--;
            }
            this.isJumping = this.input.keys.jump;
            double vx = Math.abs(this.velocity.xCoord) < 0.005 ? 0.0 : this.velocity.xCoord;
            double vy = Math.abs(this.velocity.yCoord) < 0.005 ? 0.0 : this.velocity.yCoord;
            double vz = Math.abs(this.velocity.zCoord) < 0.005 ? 0.0 : this.velocity.zCoord;
            this.velocity = new Vec3(vx, vy, vz);

            if (this.isJumping) {
                if (this.isInWater() || this.isInLava()) {
                    this.velocity = VecMath.add(this.velocity, 0.0, 0.04F, 0.0);
                } else if (this.onGround && this.jumpingCooldown == 0) {
                    this.jump();
                    this.jumpingCooldown = 10;
                }
            } else {
                this.jumpingCooldown = 0;
            }

            double str = this.input.moveStrafe * 0.98;
            double fwd = this.input.moveForward * 0.98;
            this.travel(new Vec3(str, 0.0, fwd));
            this.tickCount++;
        }

        private void jump() {
            this.velocity = VecMath.withY(this.velocity, 0.42F);
            PotionEffect jumpEffect = this.player.getActivePotionEffect(Potion.jump);
            if (jumpEffect != null) {
                this.velocity = VecMath.add(this.velocity, 0.0, (jumpEffect.getAmplifier() + 1) * 0.1F, 0.0);
            }
            if (this.sprinting) {
                float rad = this.yaw * (float) (Math.PI / 180.0);
                this.velocity = VecMath.add(this.velocity, -MathHelper.sin(rad) * 0.2F, 0.0, MathHelper.cos(rad) * 0.2F);
            }
        }

        private void updateVelocity(float speed, Vec3 movementInput) {
            this.velocity = VecMath.add(this.velocity, movementInputToVelocity(movementInput, speed, this.yaw));
        }

        private Vec3 applyClimbingSpeed(Vec3 vel) {
            if (!this.isOnLadder()) {
                return vel;
            }
            this.fallDistance = 0.0;
            double x = MathHelper.clamp_double(vel.xCoord, -0.15F, 0.15F);
            double z = MathHelper.clamp_double(vel.zCoord, -0.15F, 0.15F);
            double y = Math.max(vel.yCoord, -0.15F);
            if (y < 0.0 && this.input.keys.shift) {
                y = 0.0;
            }
            return new Vec3(x, y, z);
        }

        private void travel(Vec3 movementInput) {
            boolean flying = this.player.capabilities.isFlying;
            double oldY = this.velocity.yCoord;
            if (this.isInWater() && !flying) {
                double startY = this.pos.yCoord;
                float drag = 0.8F;
                float accel = 0.02F;
                float depthStrider = EnchantmentHelper.getDepthStriderModifier(this.player);
                if (depthStrider > 3.0F) {
                    depthStrider = 3.0F;
                }
                if (!this.onGround) {
                    depthStrider *= 0.5F;
                }
                if (depthStrider > 0.0F) {
                    drag += (0.54600006F - drag) * depthStrider / 3.0F;
                    accel += (this.player.getAIMoveSpeed() - accel) * depthStrider / 3.0F;
                }
                this.updateVelocity(accel, movementInput);
                this.move(this.velocity);
                this.velocity = VecMath.add(VecMath.multiply(this.velocity, drag, 0.8F, drag), 0.0, -0.02, 0.0);
                if (this.horizontalCollision && this.isOffsetPositionInLiquid(
                    this.velocity.xCoord, this.velocity.yCoord + 0.6F - this.pos.yCoord + startY, this.velocity.zCoord)) {
                    this.velocity = VecMath.withY(this.velocity, 0.3F);
                }
            } else if (this.isInLava() && !flying) {
                double startY = this.pos.yCoord;
                this.updateVelocity(0.02F, movementInput);
                this.move(this.velocity);
                this.velocity = VecMath.add(VecMath.scale(this.velocity, 0.5), 0.0, -0.02, 0.0);
                if (this.horizontalCollision && this.isOffsetPositionInLiquid(
                    this.velocity.xCoord, this.velocity.yCoord + 0.6F - this.pos.yCoord + startY, this.velocity.zCoord)) {
                    this.velocity = VecMath.withY(this.velocity, 0.3F);
                }
            } else {
                float friction = 0.91F;
                if (this.onGround) {
                    friction = this.getBlockUnderFeet().getBlock().slipperiness * 0.91F;
                }
                float fCubed = friction * friction * friction;
                float moveFactor = 0.16277136F / fCubed;
                float airSpeed = this.input.sprinting ? (float) (0.02F + 0.02F * 0.3) : 0.02F;
                float speed = this.onGround ? this.player.getAIMoveSpeed() * moveFactor : airSpeed;
                this.updateVelocity(speed, movementInput);
                this.velocity = this.applyClimbingSpeed(this.velocity);
                this.move(this.velocity);
                if (this.horizontalCollision && this.isOnLadder()) {
                    this.velocity = VecMath.withY(this.velocity, 0.2);
                }
                double nextY = flying ? oldY * 0.6 : (this.velocity.yCoord - 0.08) * 0.98F;
                this.velocity = new Vec3(this.velocity.xCoord * friction, nextY, this.velocity.zCoord * friction);
                if (flying) {
                    this.fallDistance = 0.0;
                }
            }
        }

        private Vec3 adjustForSneaking(Vec3 movement) {
            if (!this.onGround || movement.yCoord > 0.0) {
                return movement;
            }
            double x = movement.xCoord;
            double z = movement.zCoord;
            double step = 0.05;

            while (x != 0.0 && this.isSpaceEmpty(this.boundingBox.offset(x, -1.0, 0.0))) {
                if (x < step && x >= -step) {
                    x = 0.0;
                } else if (x > 0.0) {
                    x -= step;
                } else {
                    x += step;
                }
            }
            while (z != 0.0 && this.isSpaceEmpty(this.boundingBox.offset(0.0, -1.0, z))) {
                if (z < step && z >= -step) {
                    z = 0.0;
                } else if (z > 0.0) {
                    z -= step;
                } else {
                    z += step;
                }
            }
            while (x != 0.0 && z != 0.0 && this.isSpaceEmpty(this.boundingBox.offset(x, -1.0, z))) {
                if (x < step && x >= -step) {
                    x = 0.0;
                } else if (x > 0.0) {
                    x -= step;
                } else {
                    x += step;
                }
                if (z < step && z >= -step) {
                    z = 0.0;
                } else if (z > 0.0) {
                    z -= step;
                } else {
                    z += step;
                }
            }

            if (movement.xCoord != x || movement.zCoord != z) {
                this.clipLedged = true;
            }
            return this.shouldClipAtLedge() ? new Vec3(x, movement.yCoord, z) : movement;
        }

        private void move(Vec3 movement) {
            if (this.isInWeb()) {
                movement = VecMath.multiply(movement, 0.25, 0.05F, 0.25);
                this.velocity = VecMath.ZERO;
            }
            movement = this.adjustForSneaking(movement);
            Vec3 actual = this.adjustForCollisions(movement);
            if (VecMath.lengthSqr(actual) > 1.0E-7) {
                this.pos = VecMath.add(this.pos, actual);
                this.boundingBox = playerBoxAt(this.pos);
            }
            boolean hitX = movement.xCoord != actual.xCoord;
            boolean hitZ = movement.zCoord != actual.zCoord;
            this.horizontalCollision = hitX || hitZ;
            this.verticalCollision = movement.yCoord != actual.yCoord;
            this.onGround = this.verticalCollision && movement.yCoord < 0.0;
            if (this.onGround) {
                this.fallDistance = 0.0;
            } else if (actual.yCoord < 0.0) {
                this.fallDistance -= actual.yCoord;
            }
            if (this.horizontalCollision || this.verticalCollision) {
                this.velocity = new Vec3(
                    hitX ? 0.0 : this.velocity.xCoord,
                    this.onGround ? 0.0 : this.velocity.yCoord,
                    hitZ ? 0.0 : this.velocity.zCoord
                );
            }
        }

        private Vec3 adjustForCollisions(Vec3 movement) {
            double x = movement.xCoord;
            double y = movement.yCoord;
            double z = movement.zCoord;
            double origX = x;
            double origZ = z;
            AxisAlignedBB startBox = this.boundingBox;
            AxisAlignedBB curBox = this.boundingBox;

            List<AxisAlignedBB> collisions = this.getWorld().getCollidingBoundingBoxes(this.player, curBox.addCoord(x, y, z));
            for (AxisAlignedBB bb : collisions) {
                y = bb.calculateYOffset(curBox, y);
            }
            curBox = curBox.offset(0.0, y, 0.0);
            boolean landed = this.onGround || (movement.yCoord != y && movement.yCoord < 0.0);
            for (AxisAlignedBB bb : collisions) {
                x = bb.calculateXOffset(curBox, x);
            }
            curBox = curBox.offset(x, 0.0, 0.0);
            for (AxisAlignedBB bb : collisions) {
                z = bb.calculateZOffset(curBox, z);
            }
            curBox = curBox.offset(0.0, 0.0, z);

            float stepHeight = this.player.stepHeight;
            if (stepHeight > 0.0F && landed && (origX != x || origZ != z)) {
                double savedX = x;
                double savedY = y;
                double savedZ = z;
                y = stepHeight;
                List<AxisAlignedBB> stepCols = this.getWorld().getCollidingBoundingBoxes(this.player, startBox.addCoord(origX, y, origZ));

                AxisAlignedBB box1 = startBox.addCoord(origX, 0.0, origZ);
                double y1 = y;
                for (AxisAlignedBB bb : stepCols) {
                    y1 = bb.calculateYOffset(box1, y1);
                }
                AxisAlignedBB box1Moved = startBox.offset(0.0, y1, 0.0);
                double x1 = origX;
                for (AxisAlignedBB bb : stepCols) {
                    x1 = bb.calculateXOffset(box1Moved, x1);
                }
                box1Moved = box1Moved.offset(x1, 0.0, 0.0);
                double z1 = origZ;
                for (AxisAlignedBB bb : stepCols) {
                    z1 = bb.calculateZOffset(box1Moved, z1);
                }
                box1Moved = box1Moved.offset(0.0, 0.0, z1);

                AxisAlignedBB box2 = startBox;
                double y2 = y;
                for (AxisAlignedBB bb : stepCols) {
                    y2 = bb.calculateYOffset(box2, y2);
                }
                AxisAlignedBB box2Moved = box2.offset(0.0, y2, 0.0);
                double x2 = origX;
                for (AxisAlignedBB bb : stepCols) {
                    x2 = bb.calculateXOffset(box2Moved, x2);
                }
                box2Moved = box2Moved.offset(x2, 0.0, 0.0);
                double z2 = origZ;
                for (AxisAlignedBB bb : stepCols) {
                    z2 = bb.calculateZOffset(box2Moved, z2);
                }
                box2Moved = box2Moved.offset(0.0, 0.0, z2);

                if (x1 * x1 + z1 * z1 > x2 * x2 + z2 * z2) {
                    x = x1;
                    z = z1;
                    y = -y1;
                    curBox = box1Moved;
                } else {
                    x = x2;
                    z = z2;
                    y = -y2;
                    curBox = box2Moved;
                }
                for (AxisAlignedBB bb : stepCols) {
                    y = bb.calculateYOffset(curBox, y);
                }
                if (savedX * savedX + savedZ * savedZ >= x * x + z * z) {
                    x = savedX;
                    y = savedY;
                    z = savedZ;
                }
            }
            return new Vec3(x, y, z);
        }
    }
}
