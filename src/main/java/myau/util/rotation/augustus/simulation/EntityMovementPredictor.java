package myau.util.rotation.augustus.simulation;

import java.util.ArrayList;
import java.util.List;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockSlime;
import net.minecraft.block.BlockWall;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class EntityMovementPredictor {
    private static final Minecraft mc = Minecraft.getMinecraft();
    public static final double MOTION_ZERO_THRESHOLD = 0.005;

    private EntityMovementPredictor() {
    }

    public static boolean hasInvalidPositionHistory(EntityLivingBase entity) {
        if (entity == null) {
            return true;
        }
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        return data == null
            || data.trackedPosX == Double.MAX_VALUE
            || data.trackedPosY == Double.MAX_VALUE
            || data.trackedPosZ == Double.MAX_VALUE
            || data.realPosX == Double.MAX_VALUE
            || data.realPosY == Double.MAX_VALUE
            || data.realPosZ == Double.MAX_VALUE
            || data.predictedPosX == Double.MAX_VALUE
            || data.predictedPosY == Double.MAX_VALUE
            || data.predictedPosZ == Double.MAX_VALUE;
    }

    public static ArrayList<Vec3> predictTrajectoryFromServerPos(EntityLivingBase entity, int ticks) {
        if (hasInvalidPositionHistory(entity)) {
            return new ArrayList<>();
        }
        int[] input = estimateStrafeForwardFromServerPos(entity);
        return simulateTrajectoryFromServerPos(entity, input[0], input[1], ticks);
    }

    public static Vec3 predictPositionFromSnapshot(EntityLivingBase entity, EntityMotionSnapshot snapshot, int ticks) {
        if (hasInvalidPositionHistory(entity) || snapshot == null) {
            return new Vec3(entity.posX, entity.posY, entity.posZ);
        }
        int[] input = estimateStrafeForwardFromSnapshot(entity, snapshot);
        return simulateFromSnapshot(entity, snapshot, input[0], input[1], ticks, false);
    }

    public static ArrayList<Vec3> predictTrajectoryFromSnapshot(
        EntityLivingBase entity,
        EntityMotionSnapshot snapshot,
        int ticks,
        double vx,
        double vy,
        double vz
    ) {
        return predictTrajectoryFromSnapshot(entity, snapshot, ticks, vx, vy, vz, false);
    }

    public static ArrayList<Vec3> predictTrajectoryFromSnapshot(
        EntityLivingBase entity,
        EntityMotionSnapshot snapshot,
        int ticks,
        double vx,
        double vy,
        double vz,
        boolean startFromServerPos
    ) {
        if (hasInvalidPositionHistory(entity) || snapshot == null) {
            ArrayList<Vec3> fallback = new ArrayList<>();
            fallback.add(new Vec3(entity.posX, entity.posY, entity.posZ));
            return fallback;
        }
        int[] input = estimateStrafeForwardFromSnapshot(entity, snapshot);
        return simulateTrajectoryFromSnapshot(entity, snapshot, input[0], input[1], ticks, false, vx, vy, vz, startFromServerPos);
    }

    public static Vec3 predictConstantHorizontalPosition(EntityLivingBase entity, int ticks) {
        if (hasInvalidPositionHistory(entity)) {
            return new Vec3(entity.posX, entity.posY, entity.posZ);
        }
        BoundedHistoryList<Vec3> history = AugustusEntityTracker.getOrCreate(entity).positionHistory;
        if (history.size() < 2) {
            return new Vec3(entity.posX, entity.posY, entity.posZ);
        }
        int[] input = estimateStrafeForwardFromHistory(entity);
        return simulateConstantHorizontalFromHistory(entity, input[0], input[1], ticks, false);
    }

    public static int[] estimateStrafeForwardFromServerPos(EntityLivingBase entity) {
        if (hasInvalidPositionHistory(entity)) {
            return new int[]{0, 0};
        }
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        double bestDist = 1000.0;
        int[] best = new int[2];
        for (int forward = -1; forward <= 1; forward++) {
            for (int strafe = -1; strafe <= 1; strafe++) {
                double distSq = McGeometryHelper.squareDistanceTo(
                    simulateFromPrevServerPos(entity, forward, strafe, 2),
                    data.realPosX,
                    data.realPosY,
                    data.realPosZ
                );
                if (bestDist > distSq) {
                    bestDist = distSq;
                    best = new int[]{forward, strafe};
                }
                if (distSq < 0.01 && forward == 0 && strafe == 0) {
                    best = new int[2];
                    bestDist = 0.0;
                }
            }
        }
        return best;
    }

    public static int[] estimateStrafeForwardFromSnapshot(EntityLivingBase entity, EntityMotionSnapshot snapshot) {
        if (hasInvalidPositionHistory(entity) || snapshot == null) {
            return new int[]{0, 0};
        }
        double bestDist = 1000.0;
        int[] best = new int[2];
        for (int forward = -1; forward <= 1; forward++) {
            for (int strafe = -1; strafe <= 1; strafe++) {
                Vec3 sim = simulateFromSnapshot(entity, snapshot, forward, strafe, 1, true);
                double distSq = sim.squareDistanceTo(snapshot.currentPos);
                if (bestDist > distSq) {
                    bestDist = distSq;
                    best = new int[]{forward, strafe};
                }
                if (distSq < 0.01 && forward == 0 && strafe == 0) {
                    best = new int[2];
                    bestDist = 0.0;
                }
            }
        }
        return best;
    }

    public static int[] estimateStrafeForwardFromHistory(EntityLivingBase entity) {
        if (hasInvalidPositionHistory(entity)) {
            return new int[]{0, 0};
        }
        double bestDist = 1000.0;
        int[] best = new int[2];
        for (int forward = -1; forward <= 1; forward++) {
            for (int strafe = -1; strafe <= 1; strafe++) {
                double distSq = McGeometryHelper.squareDistanceTo(
                    simulateFromHistory(entity, forward, strafe, 1, true),
                    entity.posX,
                    entity.posY,
                    entity.posZ
                );
                if (bestDist > distSq) {
                    bestDist = distSq;
                    best = new int[]{forward, strafe};
                }
                if (distSq < 0.01 && forward == 0 && strafe == 0) {
                    best = new int[2];
                    bestDist = 0.0;
                }
            }
        }
        return best;
    }

    private static Vec3 simulateFromPrevServerPos(EntityLivingBase entity, int forwardIn, int strafeIn, int ticks) {
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        SimState state = new SimState(
            data.predictedPosX,
            data.predictedPosY,
            data.predictedPosZ,
            MathHelper.clamp_double((data.predictedPosX - data.trackedPosX) / 2.0, -10.0, 10.0),
            MathHelper.clamp_double((data.predictedPosY - data.trackedPosY) / 2.0, -10.0, 10.0),
            MathHelper.clamp_double((data.predictedPosZ - data.trackedPosZ) / 2.0, -10.0, 10.0),
            entity.onGround,
            entity.width,
            entity.height
        );
        for (int i = 0; i < ticks; i++) {
            stepEntityPhysics(entity, state, (float) strafeIn, (float) forwardIn, true, entity.isSneaking(), entity.onGround, false, 0.0, 0.0);
        }
        return new Vec3(state.x, state.y, state.z);
    }

    private static ArrayList<Vec3> simulateTrajectoryFromServerPos(EntityLivingBase entity, int forwardIn, int strafeIn, int ticks) {
        ArrayList<Vec3> list = new ArrayList<>();
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        double sx = entity.serverPosX != 0 || entity.serverPosZ != 0 ? (double) entity.serverPosX / 32.0 : data.realPosX;
        double sy = entity.serverPosY != 0 ? (double) entity.serverPosY / 32.0 : data.realPosY;
        double sz = entity.serverPosX != 0 || entity.serverPosZ != 0 ? (double) entity.serverPosZ / 32.0 : data.realPosZ;
        SimState state = new SimState(
            sx,
            sy,
            sz,
            (data.realPosX - data.predictedPosX) / 2.0,
            (data.realPosY - data.predictedPosY) / 2.0,
            (data.realPosZ - data.predictedPosZ) / 2.0,
            entity.onGround,
            entity.width,
            entity.height
        );

        float friction = 0.91F;
        if (state.onGround) {
            friction = McGeometryHelper.getBlockStateAt(entity.worldObj, state.x, state.y - 1.0, state.z).getBlock().slipperiness * 0.91F;
        }
        applyGravityAndDrag(entity, state, friction);

        for (int i = 0; i < ticks; i++) {
            stepEntityPhysics(entity, state, (float) strafeIn, (float) forwardIn, true, entity.isSneaking(), entity.onGround, false, 0.0, 0.0);
            list.add(new Vec3(state.x, state.y, state.z));
        }
        return list;
    }

    private static Vec3 simulateFromSnapshot(
        EntityLivingBase entity,
        EntityMotionSnapshot snapshot,
        int forwardIn,
        int strafeIn,
        int ticks,
        boolean backOneTick
    ) {
        Vec3 cur = backOneTick ? snapshot.prevPos : snapshot.currentPos;
        Vec3 prev = backOneTick ? snapshot.prevPrevPos : snapshot.prevPos;
        double constVx = cur.xCoord - prev.xCoord;
        double constVz = cur.zCoord - prev.zCoord;
        SimState state = new SimState(
            cur.xCoord,
            cur.yCoord,
            cur.zCoord,
            constVx,
            cur.yCoord - prev.yCoord,
            constVz,
            snapshot.onGround,
            entity.width,
            entity.height
        );
        for (int i = 0; i < ticks; i++) {
            if (state.vx > 100.0 || state.vy > 100.0 || state.vz > 100.0) {
                return new Vec3(state.x, state.y, state.z);
            }
            stepEntityPhysics(entity, state, (float) strafeIn, (float) forwardIn, false, snapshot.sneaking, snapshot.onGround, true, constVx, constVz);
        }
        return new Vec3(state.x, state.y, state.z);
    }

    private static ArrayList<Vec3> simulateTrajectoryFromSnapshot(
        EntityLivingBase entity,
        EntityMotionSnapshot snapshot,
        int forwardIn,
        int strafeIn,
        int ticks,
        boolean backOneTick,
        double vx,
        double vy,
        double vz,
        boolean startFromServerPos
    ) {
        Vec3 cur = backOneTick ? snapshot.prevPos : snapshot.currentPos;
        double startX = cur.xCoord;
        double startY = cur.yCoord;
        double startZ = cur.zCoord;
        if (startFromServerPos) {
            AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
            startX = (double) data.realServerPosX / 32.0;
            startY = (double) data.realServerPosY / 32.0;
            startZ = (double) data.realServerPosZ / 32.0;
        }
        SimState state = new SimState(startX, startY, startZ, vx, vy, vz, snapshot.onGround, entity.width, entity.height);
        ArrayList<Vec3> list = new ArrayList<>();
        for (int i = 0; i < ticks; i++) {
            if (Math.abs(vx) > 100.0 || Math.abs(state.vy) > 100.0 || Math.abs(vz) > 100.0) {
                list.add(new Vec3(state.x, state.y, state.z));
                break;
            }
            stepEntityPhysics(entity, state, (float) strafeIn, (float) forwardIn, false, snapshot.sneaking, snapshot.onGround, true, vx, vz);
            list.add(new Vec3(state.x, state.y, state.z));
        }
        return list;
    }

    private static Vec3 simulateFromHistory(EntityLivingBase entity, int forwardIn, int strafeIn, int ticks, boolean backOneTick) {
        BoundedHistoryList<Vec3> history = AugustusEntityTracker.getOrCreate(entity).positionHistory;
        if (history.size() < 2) {
            return new Vec3(entity.posX, entity.posY, entity.posZ);
        }
        int offset = backOneTick ? 1 : 0;
        Vec3 cur = history.getFromEnd(offset);
        Vec3 prev = history.getFromEnd(1 + offset);
        SimState state = new SimState(
            cur.xCoord,
            cur.yCoord,
            cur.zCoord,
            cur.xCoord - prev.xCoord,
            cur.yCoord - prev.yCoord,
            cur.zCoord - prev.zCoord,
            entity.onGround,
            entity.width,
            entity.height
        );
        for (int i = 0; i < ticks; i++) {
            stepEntityPhysics(entity, state, (float) strafeIn, (float) forwardIn, true, entity.isSneaking(), entity.onGround, false, 0.0, 0.0);
        }
        return new Vec3(state.x, state.y, state.z);
    }

    private static Vec3 simulateConstantHorizontalFromHistory(EntityLivingBase entity, int forwardIn, int strafeIn, int ticks, boolean backOneTick) {
        BoundedHistoryList<Vec3> history = AugustusEntityTracker.getOrCreate(entity).positionHistory;
        if (history.size() < 2) {
            return new Vec3(entity.posX, entity.posY, entity.posZ);
        }
        int offset = backOneTick ? 1 : 0;
        Vec3 cur = history.getFromEnd(offset);
        Vec3 prev = history.getFromEnd(1 + offset);
        double constVx = cur.xCoord - prev.xCoord;
        double constVz = cur.zCoord - prev.zCoord;
        SimState state = new SimState(
            cur.xCoord,
            cur.yCoord,
            cur.zCoord,
            constVx,
            cur.yCoord - prev.yCoord,
            constVz,
            entity.onGround,
            entity.width,
            entity.height
        );
        for (int i = 0; i < ticks; i++) {
            stepEntityPhysics(entity, state, (float) strafeIn, (float) forwardIn, false, entity.isSneaking(), entity.onGround, true, constVx, constVz);
        }
        return new Vec3(state.x, state.y, state.z);
    }

    private static void stepEntityPhysics(
        EntityLivingBase entity,
        SimState state,
        float strafe,
        float forward,
        boolean applyMoveFlying,
        boolean sneaking,
        boolean sneakOnGroundCheck,
        boolean overrideHorizontalVel,
        double constVx,
        double constVz
    ) {
        if (overrideHorizontalVel) {
            state.vx = constVx;
            state.vz = constVz;
        }
        if (entity instanceof EntityPlayer && ((EntityPlayer) entity).isUsingItem() && !entity.isRiding()) {
            strafe *= 0.2F;
            forward *= 0.2F;
        }
        if (Math.abs(state.vx) < MOTION_ZERO_THRESHOLD) {
            state.vx = 0.0;
        }
        if (Math.abs(state.vy) < MOTION_ZERO_THRESHOLD) {
            state.vy = 0.0;
        }
        if (Math.abs(state.vz) < MOTION_ZERO_THRESHOLD) {
            state.vz = 0.0;
        }

        strafe *= 0.98F;
        forward *= 0.98F;

        float slipperiness = 0.91F;
        if (state.onGround) {
            slipperiness = entity.worldObj.getBlockState(
                new BlockPos(MathHelper.floor_double(state.x), MathHelper.floor_double(state.y) - 1, MathHelper.floor_double(state.z))
            ).getBlock().slipperiness * 0.91F;
        }

        if (applyMoveFlying) {
            float frictionFactor = 0.16277136F / (slipperiness * slipperiness * slipperiness);
            float moveFactor = state.onGround
                ? (float) (McGeometryHelper.getBaseMoveSpeed(mc.thePlayer) * (double) frictionFactor)
                : entity.jumpMovementFactor;
            float distSq = strafe * strafe + forward * forward;
            if (distSq >= 1.0E-4F) {
                float dist = MathHelper.sqrt_float(distSq);
                if (dist < 1.0F) {
                    dist = 1.0F;
                }
                float scale = moveFactor / dist;
                float s = strafe * scale;
                float f = forward * scale;
                float sinYaw = MathHelper.sin(entity.rotationYawHead * 3.1415927F / 180.0F);
                float cosYaw = MathHelper.cos(entity.rotationYawHead * 3.1415927F / 180.0F);
                state.vx += (double) (s * cosYaw - f * sinYaw);
                state.vz += (double) (f * cosYaw + s * sinYaw);
            }
        }

        float drag = 0.91F;
        if (state.onGround) {
            drag = mc.theWorld.getBlockState(
                new BlockPos(MathHelper.floor_double(state.x), MathHelper.floor_double(state.y) - 1, MathHelper.floor_double(state.z))
            ).getBlock().slipperiness * 0.91F;
        }

        moveWithCollisions(entity, state, sneakOnGroundCheck && sneaking, entity.stepHeight);
        applyGravityAndDrag(entity, state, drag);
    }

    static void moveWithCollisions(EntityLivingBase entity, SimState state, boolean clampSneakEdges, float stepHeight) {
        double dx = state.vx;
        double dy = state.vy;
        double dz = state.vz;
        double origDx = dx;
        double origDy = dy;
        double origDz = dz;

        if (clampSneakEdges) {
            double step = 0.05;
            while (dx != 0.0 && McGeometryHelper.getCollidingBoundingBoxesCapped(mc.theWorld, entity, state.box.offset(dx, -1.0, 0.0)).isEmpty()) {
                if (dx < step && dx >= -step) {
                    dx = 0.0;
                } else if (dx > 0.0) {
                    dx -= step;
                } else {
                    dx += step;
                }
                origDx = dx;
            }
            while (dz != 0.0 && McGeometryHelper.getCollidingBoundingBoxesCapped(mc.theWorld, entity, state.box.offset(0.0, -1.0, dz)).isEmpty()) {
                if (dz < step && dz >= -step) {
                    dz = 0.0;
                } else if (dz > 0.0) {
                    dz -= step;
                } else {
                    dz += step;
                }
                origDz = dz;
            }
            while (dx != 0.0 && dz != 0.0 && McGeometryHelper.getCollidingBoundingBoxesCapped(mc.theWorld, entity, state.box.offset(dx, -1.0, dz)).isEmpty()) {
                if (dx < step && dx >= -step) {
                    dx = 0.0;
                } else if (dx > 0.0) {
                    dx -= step;
                } else {
                    dx += step;
                }
                origDx = dx;
                if (dz < step && dz >= -step) {
                    dz = 0.0;
                } else if (dz > 0.0) {
                    dz -= step;
                } else {
                    dz += step;
                }
                origDz = dz;
            }
        }

        List<AxisAlignedBB> colliding = McGeometryHelper.getCollidingBoundingBoxesCapped(mc.theWorld, entity, state.box.addCoord(dx, dy, dz));
        AxisAlignedBB preMoveBox = state.box;

        for (AxisAlignedBB aabb : colliding) {
            dy = aabb.calculateYOffset(state.box, dy);
        }
        state.box = state.box.offset(0.0, dy, 0.0);
        boolean canStep = state.onGround || (origDy != dy && origDy < 0.0);

        for (AxisAlignedBB aabb : colliding) {
            dx = aabb.calculateXOffset(state.box, dx);
        }
        state.box = state.box.offset(dx, 0.0, 0.0);

        for (AxisAlignedBB aabb : colliding) {
            dz = aabb.calculateZOffset(state.box, dz);
        }
        state.box = state.box.offset(0.0, 0.0, dz);

        if (stepHeight > 0.0F && canStep && (origDx != dx || origDz != dz)) {
            double savedDx = dx;
            double savedDy = dy;
            double savedDz = dz;
            AxisAlignedBB savedBox = state.box;

            double stepUp = (double) stepHeight;
            List<AxisAlignedBB> stepBoxes = McGeometryHelper.getCollidingBoundingBoxesCapped(mc.theWorld, entity, preMoveBox.addCoord(origDx, stepUp, origDz));

            AxisAlignedBB horizExpanded = preMoveBox.addCoord(origDx, 0.0, origDz);
            double stepY1 = stepUp;
            for (AxisAlignedBB aabb : stepBoxes) {
                stepY1 = aabb.calculateYOffset(horizExpanded, stepY1);
            }
            AxisAlignedBB box1 = preMoveBox.offset(0.0, stepY1, 0.0);
            double stepX1 = origDx;
            for (AxisAlignedBB aabb : stepBoxes) {
                stepX1 = aabb.calculateXOffset(box1, stepX1);
            }
            box1 = box1.offset(stepX1, 0.0, 0.0);
            double stepZ1 = origDz;
            for (AxisAlignedBB aabb : stepBoxes) {
                stepZ1 = aabb.calculateZOffset(box1, stepZ1);
            }
            box1 = box1.offset(0.0, 0.0, stepZ1);

            double stepY2 = stepUp;
            for (AxisAlignedBB aabb : stepBoxes) {
                stepY2 = aabb.calculateYOffset(preMoveBox, stepY2);
            }
            AxisAlignedBB box2 = preMoveBox.offset(0.0, stepY2, 0.0);
            double stepX2 = origDx;
            for (AxisAlignedBB aabb : stepBoxes) {
                stepX2 = aabb.calculateXOffset(box2, stepX2);
            }
            box2 = box2.offset(stepX2, 0.0, 0.0);
            double stepZ2 = origDz;
            for (AxisAlignedBB aabb : stepBoxes) {
                stepZ2 = aabb.calculateZOffset(box2, stepZ2);
            }
            box2 = box2.offset(0.0, 0.0, stepZ2);

            if (stepX1 * stepX1 + stepZ1 * stepZ1 > stepX2 * stepX2 + stepZ2 * stepZ2) {
                dx = stepX1;
                dz = stepZ1;
                dy = -stepY1;
                state.box = box1;
            } else {
                dx = stepX2;
                dz = stepZ2;
                dy = -stepY2;
                state.box = box2;
            }

            for (AxisAlignedBB aabb : stepBoxes) {
                dy = aabb.calculateYOffset(state.box, dy);
            }
            state.box = state.box.offset(0.0, dy, 0.0);

            if (savedDx * savedDx + savedDz * savedDz >= dx * dx + dz * dz) {
                dx = savedDx;
                dy = savedDy;
                dz = savedDz;
                state.box = savedBox;
            }
        }

        state.x = (state.box.minX + state.box.maxX) / 2.0;
        state.y = state.box.minY;
        state.z = (state.box.minZ + state.box.maxZ) / 2.0;
        boolean collidedVertically = origDy != dy;
        state.onGround = collidedVertically && origDy < 0.0;

        BlockPos belowPos = new BlockPos(
            MathHelper.floor_double(state.x),
            MathHelper.floor_double(state.y - 0.20000000298023224),
            MathHelper.floor_double(state.z)
        );
        Block blockBelow = mc.theWorld.getBlockState(belowPos).getBlock();
        if (blockBelow.getMaterial() == Material.air) {
            Block lower = mc.theWorld.getBlockState(belowPos.down()).getBlock();
            if (lower instanceof BlockFence || lower instanceof BlockWall || lower instanceof BlockFenceGate) {
                blockBelow = lower;
            }
        }

        if (origDx != dx) {
            state.vx = 0.0;
        }
        if (origDz != dz) {
            state.vz = 0.0;
        }
        if (origDy != dy) {
            if (blockBelow instanceof BlockSlime) {
                if (entity.isSneaking()) {
                    state.vy = 0.0;
                } else if (state.vy < 0.0) {
                    state.vy = -state.vy;
                }
            } else {
                state.vy = 0.0;
            }
        }
    }

    static void applyGravityAndDrag(EntityLivingBase entity, SimState state, float horizontalDrag) {
        BlockPos chunkCheck = new BlockPos((int) state.x, 0, (int) state.z);
        if (entity.worldObj.isRemote && (!entity.worldObj.isBlockLoaded(chunkCheck) || !entity.worldObj.getChunkFromBlockCoords(chunkCheck).isLoaded())) {
            state.vy = state.y > 0.0 ? -0.1 : 0.0;
        } else {
            state.vy -= 0.08;
        }
        state.vy *= 0.9800000190734863;
        state.vx *= (double) horizontalDrag;
        state.vz *= (double) horizontalDrag;
    }

    static final class SimState {
        double x;
        double y;
        double z;
        double vx;
        double vy;
        double vz;
        boolean onGround;
        AxisAlignedBB box;

        SimState(double x, double y, double z, double vx, double vy, double vz, boolean onGround, float width, float height) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.onGround = onGround;
            float halfW = width / 2.0F;
            this.box = new AxisAlignedBB(x - (double) halfW, y, z - (double) halfW, x + (double) halfW, y + (double) height, z + (double) halfW);
        }

        SimState(double x, double y, double z, double vx, double vy, double vz, boolean onGround, AxisAlignedBB box) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.onGround = onGround;
            this.box = new AxisAlignedBB(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        }
    }
}
