package myau.util.rotation.augustus.math;

import java.util.ArrayList;
import java.util.List;
import myau.mixin.IAccessorEntity;
import myau.mixin.IAccessorEntityLivingBase;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.init.Blocks;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

public final class McGeometryHelper {
    public static final Vec3 ZERO_VEC = new Vec3(0.0, 0.0, 0.0);

    private McGeometryHelper() {
    }

    public static Vec3 copy(Vec3 vec) {
        return new Vec3(vec.xCoord, vec.yCoord, vec.zCoord);
    }

    public static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return new Vec3(
            a.xCoord + (b.xCoord - a.xCoord) * t,
            a.yCoord + (b.yCoord - a.yCoord) * t,
            a.zCoord + (b.zCoord - a.zCoord) * t
        );
    }

    public static Vec3 scale(Vec3 vec, double s) {
        return new Vec3(vec.xCoord * s, vec.yCoord * s, vec.zCoord * s);
    }

    public static double length(Vec3 vec) {
        return Math.sqrt(vec.xCoord * vec.xCoord + vec.yCoord * vec.yCoord + vec.zCoord * vec.zCoord);
    }

    public static double lengthSquared(Vec3 vec) {
        return vec.xCoord * vec.xCoord + vec.yCoord * vec.yCoord + vec.zCoord * vec.zCoord;
    }

    public static double horizontalLength(Vec3 vec) {
        return Math.sqrt(vec.xCoord * vec.xCoord + vec.zCoord * vec.zCoord);
    }

    public static double squareDistanceTo(Vec3 vec, double x, double y, double z) {
        double dx = x - vec.xCoord;
        double dy = y - vec.yCoord;
        double dz = z - vec.zCoord;
        return dx * dx + dy * dy + dz * dz;
    }

    public static double distanceTo(Vec3 vec, double x, double y, double z) {
        return (double) MathHelper.sqrt_double(squareDistanceTo(vec, x, y, z));
    }

    public static Vec3 getCenter(AxisAlignedBB box) {
        return new Vec3(
            box.minX + (box.maxX - box.minX) * 0.5,
            box.minY + (box.maxY - box.minY) * 0.5,
            box.minZ + (box.maxZ - box.minZ) * 0.5
        );
    }

    public static boolean isVecInside(AxisAlignedBB box, double x, double y, double z) {
        return x > box.minX && x < box.maxX && y > box.minY && y < box.maxY && z > box.minZ && z < box.maxZ;
    }

    public static MovingObjectPosition calculateInterceptFast(AxisAlignedBB box, Vec3 start, Vec3 end) {
        return calculateInterceptFast(box, start.xCoord, start.yCoord, start.zCoord, end.xCoord, end.yCoord, end.zCoord);
    }

    public static MovingObjectPosition calculateInterceptFast(
        AxisAlignedBB box,
        double x1,
        double y1,
        double z1,
        double x2,
        double y2,
        double z2
    ) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;

        double bestDistSq = Double.MAX_VALUE;
        double bestX = 0.0;
        double bestY = 0.0;
        double bestZ = 0.0;
        EnumFacing bestFacing = null;

        if (dx * dx >= 1.0E-7) {
            double t = (box.minX - x1) / dx;
            if (t >= 0.0 && t <= 1.0) {
                double hy = y1 + dy * t;
                double hz = z1 + dz * t;
                if (hy >= box.minY && hy <= box.maxY && hz >= box.minZ && hz <= box.maxZ) {
                    double dSq = (box.minX - x1) * (box.minX - x1) + (hy - y1) * (hy - y1) + (hz - z1) * (hz - z1);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestX = box.minX;
                        bestY = hy;
                        bestZ = hz;
                        bestFacing = EnumFacing.WEST;
                    }
                }
            }
            t = (box.maxX - x1) / dx;
            if (t >= 0.0 && t <= 1.0) {
                double hy = y1 + dy * t;
                double hz = z1 + dz * t;
                if (hy >= box.minY && hy <= box.maxY && hz >= box.minZ && hz <= box.maxZ) {
                    double dSq = (box.maxX - x1) * (box.maxX - x1) + (hy - y1) * (hy - y1) + (hz - z1) * (hz - z1);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestX = box.maxX;
                        bestY = hy;
                        bestZ = hz;
                        bestFacing = EnumFacing.EAST;
                    }
                }
            }
        }

        if (dy * dy >= 1.0E-7) {
            double t = (box.minY - y1) / dy;
            if (t >= 0.0 && t <= 1.0) {
                double hx = x1 + dx * t;
                double hz = z1 + dz * t;
                if (hx >= box.minX && hx <= box.maxX && hz >= box.minZ && hz <= box.maxZ) {
                    double dSq = (hx - x1) * (hx - x1) + (box.minY - y1) * (box.minY - y1) + (hz - z1) * (hz - z1);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestX = hx;
                        bestY = box.minY;
                        bestZ = hz;
                        bestFacing = EnumFacing.DOWN;
                    }
                }
            }
            t = (box.maxY - y1) / dy;
            if (t >= 0.0 && t <= 1.0) {
                double hx = x1 + dx * t;
                double hz = z1 + dz * t;
                if (hx >= box.minX && hx <= box.maxX && hz >= box.minZ && hz <= box.maxZ) {
                    double dSq = (hx - x1) * (hx - x1) + (box.maxY - y1) * (box.maxY - y1) + (hz - z1) * (hz - z1);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestX = hx;
                        bestY = box.maxY;
                        bestZ = hz;
                        bestFacing = EnumFacing.UP;
                    }
                }
            }
        }

        if (dz * dz >= 1.0E-7) {
            double t = (box.minZ - z1) / dz;
            if (t >= 0.0 && t <= 1.0) {
                double hx = x1 + dx * t;
                double hy = y1 + dy * t;
                if (hx >= box.minX && hx <= box.maxX && hy >= box.minY && hy <= box.maxY) {
                    double dSq = (hx - x1) * (hx - x1) + (hy - y1) * (hy - y1) + (box.minZ - z1) * (box.minZ - z1);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestX = hx;
                        bestY = hy;
                        bestZ = box.minZ;
                        bestFacing = EnumFacing.NORTH;
                    }
                }
            }
            t = (box.maxZ - z1) / dz;
            if (t >= 0.0 && t <= 1.0) {
                double hx = x1 + dx * t;
                double hy = y1 + dy * t;
                if (hx >= box.minX && hx <= box.maxX && hy >= box.minY && hy <= box.maxY) {
                    double dSq = (hx - x1) * (hx - x1) + (hy - y1) * (hy - y1) + (box.maxZ - z1) * (box.maxZ - z1);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestX = hx;
                        bestY = hy;
                        bestZ = box.maxZ;
                        bestFacing = EnumFacing.SOUTH;
                    }
                }
            }
        }

        if (bestFacing == null) {
            return null;
        }
        return new MovingObjectPosition(new Vec3(bestX, bestY, bestZ), bestFacing);
    }

    public static Vec3 getInterpolatedPos(Entity entity, float partialTicks) {
        if (partialTicks == 1.0F) {
            return new Vec3(entity.posX, entity.posY, entity.posZ);
        }
        return new Vec3(
            entity.prevPosX + (entity.posX - entity.prevPosX) * (double) partialTicks,
            entity.prevPosY + (entity.posY - entity.prevPosY) * (double) partialTicks,
            entity.prevPosZ + (entity.posZ - entity.prevPosZ) * (double) partialTicks
        );
    }

    public static float getDistanceToEntityBox(Entity from, Entity target) {
        Vec3 eyes = from.getPositionEyes(1.0F);
        float border = target.getCollisionBorderSize();
        AxisAlignedBB box = target.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
        double cx = MathHelper.clamp_double(eyes.xCoord, box.minX, box.maxX);
        double cy = MathHelper.clamp_double(eyes.yCoord, box.minY, box.maxY);
        double cz = MathHelper.clamp_double(eyes.zCoord, box.minZ, box.maxZ);
        return (float) eyes.distanceTo(new Vec3(cx, cy, cz));
    }

    public static Vec3 getLookCustom2(Entity entity, float partialTicks, float yaw, float pitch) {
        if (partialTicks != 1.0F && partialTicks != 2.0F) {
            float interpPitch = entity.prevRotationPitch + (entity.rotationPitch - entity.prevRotationPitch) * partialTicks;
            float interpYaw = entity.prevRotationYaw + (entity.rotationYaw - entity.prevRotationYaw) * partialTicks;
            return ((IAccessorEntity) entity).callGetVectorForRotation(interpPitch, interpYaw);
        }
        return ((IAccessorEntity) entity).callGetVectorForRotation(pitch, yaw);
    }

    public static MovingObjectPosition rayTraceCustom(Entity entity, double dist, float partialTicks, float yaw, float pitch) {
        Vec3 eyes = entity.getPositionEyes(partialTicks);
        Vec3 look = getLookCustom2(entity, partialTicks, yaw, pitch);
        Vec3 end = eyes.addVector(look.xCoord * dist, look.yCoord * dist, look.zCoord * dist);
        return entity.worldObj.rayTraceBlocks(eyes, end, false, false, true);
    }

    public static MovingObjectPosition rayTraceCustom(
        Entity entity,
        double dist,
        float partialTicks,
        float yaw,
        float pitch,
        double x,
        double y,
        double z
    ) {
        Vec3 eyes;
        if (partialTicks == 1.0F) {
            eyes = new Vec3(x, y + (double) entity.getEyeHeight(), z);
        } else {
            double ex = entity.prevPosX + (entity.posX - entity.prevPosX) * (double) partialTicks;
            double ey = entity.prevPosY + (entity.posY - entity.prevPosY) * (double) partialTicks + (double) entity.getEyeHeight();
            double ez = entity.prevPosZ + (entity.posZ - entity.prevPosZ) * (double) partialTicks;
            eyes = new Vec3(ex, ey, ez);
        }
        Vec3 look = getLookCustom2(entity, partialTicks, yaw, pitch);
        Vec3 end = eyes.addVector(look.xCoord * dist, look.yCoord * dist, look.zCoord * dist);
        return entity.worldObj.rayTraceBlocks(eyes, end, false, false, true);
    }

    public static boolean canEntityBeSeen(EntityLivingBase viewer, double x, double y, double z) {
        return viewer.worldObj.rayTraceBlocks(
            new Vec3(viewer.posX, viewer.posY + (double) viewer.getEyeHeight(), viewer.posZ),
            new Vec3(x, y, z)
        ) == null;
    }

    public static double getBaseMoveSpeed(EntityPlayerSP player) {
        AttributeModifier sprintMod = ((IAccessorEntityLivingBase) player).getSprintingSpeedBoostModifier();
        double base = (sprintMod != null ? sprintMod.getAmount() + 1.0 : 1.3) * 0.1F;
        if (player.isPotionActive(Potion.moveSpeed)) {
            int amp = player.getActivePotionEffect(Potion.moveSpeed).getAmplifier();
            base *= 1.0 + 0.2 * (double) (amp + 1);
        }
        if (player.isPotionActive(Potion.moveSlowdown)) {
            int amp = player.getActivePotionEffect(Potion.moveSlowdown).getAmplifier();
            base *= 1.0 - 0.15 * (double) (amp + 1);
        }
        return base;
    }

    public static IBlockState getBlockStateAt(World world, double x, double y, double z) {
        int bx = MathHelper.floor_double(x);
        int by = MathHelper.floor_double(y);
        int bz = MathHelper.floor_double(z);
        return world.getBlockState(new BlockPos(bx, by, bz));
    }

    public static List<AxisAlignedBB> getCollidingBoundingBoxesCapped(World world, Entity entity, AxisAlignedBB bb) {
        ArrayList<AxisAlignedBB> list = new ArrayList<>();
        int minX = MathHelper.floor_double(bb.minX);
        int maxX = MathHelper.floor_double(bb.maxX + 1.0);
        int minY = MathHelper.floor_double(bb.minY);
        int maxY = MathHelper.floor_double(bb.maxY + 1.0);
        int minZ = MathHelper.floor_double(bb.minZ);
        int maxZ = MathHelper.floor_double(bb.maxZ + 1.0);
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        int cap = 8000;

        for (int x = minX; x < maxX; x++) {
            for (int z = minZ; z < maxZ; z++) {
                if (world.isBlockLoaded(mutablePos.set(x, 64, z))) {
                    for (int y = minY - 1; y < maxY; y++) {
                        if (--cap == 0) {
                            return list;
                        }
                        IBlockState state;
                        if (x >= -30000000 && x < 30000000 && z >= -30000000 && z < 30000000) {
                            state = world.getBlockState(mutablePos.set(x, y, z));
                        } else {
                            state = Blocks.bedrock.getDefaultState();
                        }
                        state.getBlock().addCollisionBoxesToList(world, mutablePos, state, bb, list, entity);
                    }
                }
            }
        }
        return list;
    }
}
