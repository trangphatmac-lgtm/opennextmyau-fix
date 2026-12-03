package myau.util.rotation.augustus;

import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class EntityBoundsUtil {
    private EntityBoundsUtil() {
    }

    public static AxisAlignedBB getEntityBoundingBox(Entity entity, boolean expanded) {
        return getEntityBoundingBoxAt(entity, McGeometryHelper.getInterpolatedPos(entity, 1.0F), expanded);
    }

    public static AxisAlignedBB getEntityBoundingBoxAt(Entity entity, Vec3 pos, boolean expanded) {
        float border = expanded ? entity.getCollisionBorderSize() : 0.0F;
        return createBoundingBox(pos, border, entity.width, entity.height);
    }

    public static AxisAlignedBB createPlayerBoundingBox(Vec3 pos, boolean expanded) {
        float border = expanded ? 0.1F : 0.0F;
        return createBoundingBox(pos, border, 0.6F, 1.8F);
    }

    public static AxisAlignedBB createBoundingBox(Vec3 pos, float border, float width, float height) {
        if (pos == null) {
            return null;
        }
        float halfW = width / 2.0F;
        return new AxisAlignedBB(
            pos.xCoord - (double) halfW - (double) border,
            pos.yCoord - (double) border,
            pos.zCoord - (double) halfW - (double) border,
            pos.xCoord + (double) halfW + (double) border,
            pos.yCoord + (double) height + (double) border,
            pos.zCoord + (double) halfW + (double) border
        );
    }

    public static double wrapAngle180(double angle) {
        angle %= 360.0;
        if (angle >= 180.0) {
            angle -= 360.0;
        }
        if (angle < -180.0) {
            angle += 360.0;
        }
        return angle;
    }

    public static double getShortestAngleDistance(double a, double b) {
        double diff = Math.abs(a - b);
        return Math.min(diff, 360.0 - diff);
    }

    public static double getSignedAngleDifference(double from, double to) {
        double dist = getShortestAngleDistance(from, to);
        double plus = wrapAngle180(from + dist);
        double minus = wrapAngle180(from - dist);
        if (getShortestAngleDistance(plus, to) > getShortestAngleDistance(minus, to)) {
            dist = -dist;
        }
        return dist;
    }

    public static double getShortestSignedAngleDelta(double from, double to) {
        double dist = HitboxAngleUtil.getShortestAngularDistance(from, to);
        double plus = MathHelper.wrapAngleTo180_double(from + dist);
        double minus = MathHelper.wrapAngleTo180_double(from - dist);
        if (HitboxAngleUtil.getShortestAngularDistance(plus, to) > HitboxAngleUtil.getShortestAngularDistance(minus, to)) {
            dist = -dist;
        }
        return dist;
    }
}
