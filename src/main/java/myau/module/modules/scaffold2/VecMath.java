package myau.module.modules.scaffold2;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.util.Vec3i;

public final class VecMath {
    public static final Vec3 ZERO = new Vec3(0.0, 0.0, 0.0);
    public static final AxisAlignedBB FULL_BLOCK_AABB = new AxisAlignedBB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);

    private VecMath() {
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : (value > max ? max : value);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : (value > max ? max : value);
    }

    public static Vec3 add(Vec3 a, Vec3 b) {
        return new Vec3(a.xCoord + b.xCoord, a.yCoord + b.yCoord, a.zCoord + b.zCoord);
    }

    public static Vec3 add(Vec3 a, double x, double y, double z) {
        return new Vec3(a.xCoord + x, a.yCoord + y, a.zCoord + z);
    }

    public static Vec3 sub(Vec3 a, Vec3 b) {
        return new Vec3(a.xCoord - b.xCoord, a.yCoord - b.yCoord, a.zCoord - b.zCoord);
    }

    public static Vec3 sub(Vec3 a, double x, double y, double z) {
        return new Vec3(a.xCoord - x, a.yCoord - y, a.zCoord - z);
    }

    public static Vec3 scale(Vec3 v, double s) {
        return new Vec3(v.xCoord * s, v.yCoord * s, v.zCoord * s);
    }

    public static Vec3 multiply(Vec3 a, double x, double y, double z) {
        return new Vec3(a.xCoord * x, a.yCoord * y, a.zCoord * z);
    }

    public static Vec3 multiply(Vec3 a, Vec3 b) {
        return new Vec3(a.xCoord * b.xCoord, a.yCoord * b.yCoord, a.zCoord * b.zCoord);
    }

    public static Vec3 fma(Vec3 origin, double t, Vec3 dir) {
        return new Vec3(
            t * dir.xCoord + origin.xCoord,
            t * dir.yCoord + origin.yCoord,
            t * dir.zCoord + origin.zCoord
        );
    }

    public static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return new Vec3(
            a.xCoord + (b.xCoord - a.xCoord) * t,
            a.yCoord + (b.yCoord - a.yCoord) * t,
            a.zCoord + (b.zCoord - a.zCoord) * t
        );
    }

    public static double lengthSqr(Vec3 v) {
        return v.xCoord * v.xCoord + v.yCoord * v.yCoord + v.zCoord * v.zCoord;
    }

    public static double length(Vec3 v) {
        return Math.sqrt(lengthSqr(v));
    }

    public static double horizontalDistanceSqr(Vec3 v) {
        return v.xCoord * v.xCoord + v.zCoord * v.zCoord;
    }

    public static double distanceToSqr(Vec3 a, Vec3 b) {
        double dx = a.xCoord - b.xCoord;
        double dy = a.yCoord - b.yCoord;
        double dz = a.zCoord - b.zCoord;
        return dx * dx + dy * dy + dz * dz;
    }

    public static double horizontalDistanceSqr(Vec3 v, double x, double z) {
        double dx = v.xCoord - x;
        double dz = v.zCoord - z;
        return dx * dx + dz * dz;
    }

    public static double dot(Vec3 v, double x, double y, double z) {
        return v.xCoord * x + v.yCoord * y + v.zCoord * z;
    }

    public static Vec3 withY(Vec3 v, double y) {
        return new Vec3(v.xCoord, y, v.zCoord);
    }

    public static Vec3 withLength(Vec3 v, double len) {
        double lsq = lengthSqr(v);
        return Math.abs(lsq) < 1.0E-5 ? ZERO : scale(v, len / Math.sqrt(lsq));
    }

    public static boolean isZero(Vec3 v) {
        return Math.abs(lengthSqr(v)) < 1.0E-5;
    }

    public static boolean isUnit(Vec3 v) {
        return Math.abs(lengthSqr(v) - 1.0) < 1.0E-4;
    }

    public static Vec3 ensureNormalized(Vec3 v) {
        return isUnit(v) ? v : v.normalize();
    }

    public static Vec3 average(Iterable<Vec3> vecs) {
        double x = 0.0;
        double y = 0.0;
        double z = 0.0;
        int count = 0;
        for (Vec3 v : vecs) {
            x += v.xCoord;
            y += v.yCoord;
            z += v.zCoord;
            count++;
        }
        return new Vec3(x / count, y / count, z / count);
    }

    public static double yawOf(Vec3 v) {
        return Math.atan2(-v.xCoord, v.zCoord) * (180.0 / Math.PI);
    }

    public static Vec3 directionFromRotation(float pitch, float yaw) {
        float cosYaw = MathHelper.cos(-yaw * 0.017453292F - (float) Math.PI);
        float sinYaw = MathHelper.sin(-yaw * 0.017453292F - (float) Math.PI);
        float cosPitch = -MathHelper.cos(-pitch * 0.017453292F);
        float sinPitch = MathHelper.sin(-pitch * 0.017453292F);
        return new Vec3(sinYaw * cosPitch, sinPitch, cosYaw * cosPitch);
    }

    public static Vec3 atCenterOf(Vec3i v) {
        return new Vec3(v.getX() + 0.5, v.getY() + 0.5, v.getZ() + 0.5);
    }

    public static Vec3 atBottomCenterOf(Vec3i v) {
        return new Vec3(v.getX() + 0.5, v.getY(), v.getZ() + 0.5);
    }

    public static Vec3 upFromBottomCenterOf(Vec3i v, double y) {
        return new Vec3(v.getX() + 0.5, v.getY() + y, v.getZ() + 0.5);
    }

    public static BlockPos toBlockPos(Vec3 v) {
        return new BlockPos(Math.floor(v.xCoord), Math.floor(v.yCoord), Math.floor(v.zCoord));
    }

    public static BlockPos toBlockPosOffset(Vec3 v, double dx, double dy, double dz) {
        return new BlockPos(Math.floor(v.xCoord + dx), Math.floor(v.yCoord + dy), Math.floor(v.zCoord + dz));
    }

    public static long lengthSqrLong(Vec3i v) {
        long x = v.getX();
        long y = v.getY();
        long z = v.getZ();
        return x * x + y * y + z * z;
    }

    public static double getAxis(Vec3 v, EnumFacing.Axis axis) {
        switch (axis) {
            case X:
                return v.xCoord;
            case Y:
                return v.yCoord;
            case Z:
                return v.zCoord;
            default:
                return 0.0;
        }
    }

    public static double getMin(AxisAlignedBB bb, EnumFacing.Axis axis) {
        switch (axis) {
            case X:
                return bb.minX;
            case Y:
                return bb.minY;
            case Z:
                return bb.minZ;
            default:
                return 0.0;
        }
    }

    public static double getMax(AxisAlignedBB bb, EnumFacing.Axis axis) {
        switch (axis) {
            case X:
                return bb.maxX;
            case Y:
                return bb.maxY;
            case Z:
                return bb.maxZ;
            default:
                return 0.0;
        }
    }

    public static double getXSize(AxisAlignedBB bb) {
        return bb.maxX - bb.minX;
    }

    public static double getYSize(AxisAlignedBB bb) {
        return bb.maxY - bb.minY;
    }

    public static double getZSize(AxisAlignedBB bb) {
        return bb.maxZ - bb.minZ;
    }

    public static Vec3 getCenter(AxisAlignedBB bb) {
        return new Vec3(
            bb.minX + (bb.maxX - bb.minX) * 0.5,
            bb.minY + (bb.maxY - bb.minY) * 0.5,
            bb.minZ + (bb.maxZ - bb.minZ) * 0.5
        );
    }

    public static double distanceSqToBox(AxisAlignedBB bb, double x, double y, double z) {
        double dx = Math.max(Math.max(bb.minX - x, x - bb.maxX), 0.0);
        double dy = Math.max(Math.max(bb.minY - y, y - bb.maxY), 0.0);
        double dz = Math.max(Math.max(bb.minZ - z, z - bb.maxZ), 0.0);
        return dx * dx + dy * dy + dz * dz;
    }

    public static double distanceSqToBox(AxisAlignedBB bb, Vec3 point) {
        return distanceSqToBox(bb, point.xCoord, point.yCoord, point.zCoord);
    }

    public static Vec3 clampToBox(AxisAlignedBB bb, Vec3 point) {
        return new Vec3(
            MathHelper.clamp_double(point.xCoord, bb.minX, bb.maxX),
            MathHelper.clamp_double(point.yCoord, bb.minY, bb.maxY),
            MathHelper.clamp_double(point.zCoord, bb.minZ, bb.maxZ)
        );
    }

    public static Vec3 getFaceCenter(AxisAlignedBB bb, EnumFacing side) {
        double cx = bb.minX + getXSize(bb) * 0.5;
        double cy = bb.minY + getYSize(bb) * 0.5;
        double cz = bb.minZ + getZSize(bb) * 0.5;
        return projectToFace(bb, cx, cy, cz, side);
    }

    public static Vec3 projectToFace(AxisAlignedBB bb, double x, double y, double z, EnumFacing side) {
        switch (side) {
            case DOWN:
                return new Vec3(x, bb.minY, z);
            case UP:
                return new Vec3(x, bb.maxY, z);
            case NORTH:
                return new Vec3(x, y, bb.minZ);
            case SOUTH:
                return new Vec3(x, y, bb.maxZ);
            case WEST:
                return new Vec3(bb.minX, y, z);
            case EAST:
                return new Vec3(bb.maxX, y, z);
            default:
                return new Vec3(x, y, z);
        }
    }

    public static Geometry.Face getFace(AxisAlignedBB bb, EnumFacing side) {
        switch (side) {
            case DOWN:
                return new Geometry.Face(new Vec3(bb.minX, bb.minY, bb.minZ), new Vec3(bb.maxX, bb.minY, bb.maxZ));
            case UP:
                return new Geometry.Face(new Vec3(bb.minX, bb.maxY, bb.minZ), new Vec3(bb.maxX, bb.maxY, bb.maxZ));
            case NORTH:
                return new Geometry.Face(new Vec3(bb.minX, bb.minY, bb.minZ), new Vec3(bb.maxX, bb.maxY, bb.minZ));
            case SOUTH:
                return new Geometry.Face(new Vec3(bb.minX, bb.minY, bb.maxZ), new Vec3(bb.maxX, bb.maxY, bb.maxZ));
            case WEST:
                return new Geometry.Face(new Vec3(bb.minX, bb.minY, bb.minZ), new Vec3(bb.minX, bb.maxY, bb.maxZ));
            case EAST:
                return new Geometry.Face(new Vec3(bb.maxX, bb.minY, bb.minZ), new Vec3(bb.maxX, bb.maxY, bb.maxZ));
            default:
                return new Geometry.Face(new Vec3(bb.minX, bb.minY, bb.minZ), new Vec3(bb.maxX, bb.maxY, bb.maxZ));
        }
    }

    public static Vec3[] getBoxCorners(AxisAlignedBB bb) {
        return new Vec3[]{
            new Vec3(bb.minX, bb.minY, bb.minZ),
            new Vec3(bb.minX, bb.minY, bb.maxZ),
            new Vec3(bb.minX, bb.maxY, bb.minZ),
            new Vec3(bb.minX, bb.maxY, bb.maxZ),
            new Vec3(bb.maxX, bb.minY, bb.minZ),
            new Vec3(bb.maxX, bb.minY, bb.maxZ),
            new Vec3(bb.maxX, bb.maxY, bb.minZ),
            new Vec3(bb.maxX, bb.maxY, bb.maxZ)
        };
    }

    public static AxisAlignedBB union(AxisAlignedBB a, AxisAlignedBB b) {
        return new AxisAlignedBB(
            Math.min(a.minX, b.minX),
            Math.min(a.minY, b.minY),
            Math.min(a.minZ, b.minZ),
            Math.max(a.maxX, b.maxX),
            Math.max(a.maxY, b.maxY),
            Math.max(a.maxZ, b.maxZ)
        );
    }

    public static Vec3 vec3FromVec3i(Vec3i v) {
        return new Vec3(v.getX(), v.getY(), v.getZ());
    }
}
