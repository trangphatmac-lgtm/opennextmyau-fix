package myau.util.rotation.augustus;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class HitboxAngleUtil {
    private HitboxAngleUtil() {
    }

    public static double[] getPitchRange(Vec3 eyePos, AxisAlignedBB box) {
        Vec3[] corners = new Vec3[]{
            new Vec3(box.minX, box.minY, box.minZ),
            new Vec3(box.minX, box.minY, box.maxZ),
            new Vec3(box.maxX, box.minY, box.maxZ),
            new Vec3(box.maxX, box.minY, box.minZ),
            new Vec3(box.minX, box.maxY, box.minZ),
            new Vec3(box.minX, box.maxY, box.maxZ),
            new Vec3(box.maxX, box.maxY, box.maxZ),
            new Vec3(box.maxX, box.maxY, box.minZ)
        };
        double[] pitches = new double[8];
        for (int i = 0; i < corners.length; i++) {
            Vec3 delta = corners[i].subtract(eyePos);
            pitches[i] = MathHelper.clamp_double(
                -Math.toDegrees(Math.atan2(delta.yCoord, Math.sqrt(delta.xCoord * delta.xCoord + delta.zCoord * delta.zCoord))),
                -90.0,
                90.0
            );
        }
        return findMinMaxWithIndices(pitches);
    }

    public static double[] getYawRange(Vec3 eyePos, AxisAlignedBB box) {
        return getExpandedYawRange(eyePos, box, 0.0, Double.NaN);
    }

    public static double[] getExtremeYawAngles(Vec3 eyePos, AxisAlignedBB box) {
        Vec3[] corners = new Vec3[]{
            new Vec3(box.minX, box.minY, box.minZ),
            new Vec3(box.minX, box.minY, box.maxZ),
            new Vec3(box.maxX, box.minY, box.maxZ),
            new Vec3(box.maxX, box.minY, box.minZ)
        };
        double[] angles = new double[4];
        for (int i = 0; i < corners.length; i++) {
            Vec3 delta = corners[i].subtract(eyePos);
            angles[i] = Math.toDegrees(Math.atan2(delta.zCoord, delta.xCoord));
        }

        double maxSpan = 0.0;
        double a1 = Double.NaN;
        double a2 = Double.NaN;
        int pairCode = -1;
        for (int j = 0; j < angles.length; j++) {
            for (int k = 0; k < angles.length; k++) {
                if (j != k) {
                    double diff = Math.abs(angles[j] - angles[k]);
                    double span = Math.min(diff, 360.0 - diff);
                    if (span > maxSpan) {
                        maxSpan = span;
                        a1 = angles[j];
                        a2 = angles[k];
                        pairCode = (j << 4) | k;
                    }
                }
            }
        }
        return new double[]{a1 - 90.0, a2 - 90.0, (double) pairCode};
    }

    public static double[] getExpandedYawRange(Vec3 eyePos, AxisAlignedBB box, double pad, double fixedHalfSpan) {
        double[] extremes = getExtremeYawAngles(eyePos, box);
        double a = normalizeAngle360(extremes[0]);
        double b = normalizeAngle360(extremes[1]);
        if (Math.abs(a - b) > 180.0) {
            if (a < b) {
                a += 360.0;
            } else {
                b += 360.0;
            }
        }
        double min = Math.min(a, b);
        double max = Math.max(a, b);
        if (Double.isFinite(fixedHalfSpan)) {
            double mid = (max + min) / 2.0;
            return new double[]{mid - fixedHalfSpan, mid + fixedHalfSpan, extremes[2]};
        }
        return new double[]{min - pad, max + pad, extremes[2]};
    }

    public static double[] normalizeYawInterval(double a, double b) {
        double na = normalizeAngle360(a);
        double nb = normalizeAngle360(b);
        if (Math.abs(na - nb) > 180.0) {
            if (na < nb) {
                na += 360.0;
            } else {
                nb += 360.0;
            }
        }
        return new double[]{Math.min(na, nb), Math.max(na, nb)};
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static double lerpRange(double[] range, double t) {
        return range[0] + (range[1] - range[0]) * t;
    }

    public static double inverseLerpRange(double[] range, double value) {
        return (value - range[0]) / (range[1] - range[0]);
    }

    public static double getNormalizedAngleInWrappedRange(double a, double b, double angle) {
        double[] range = normalizeYawInterval(a, b);
        return getNormalizedYawPosition(range[0], range[1], angle);
    }

    public static double getNormalizedYawPosition(double minYaw, double maxYaw, double angle) {
        double normAngle = normalizeAngle360(angle);
        double distFromMin = getShortestAngularDistance(normAngle, normalizeAngle360(minYaw));
        double span = getShortestAngularDistance(normalizeAngle360(minYaw), normalizeAngle360(maxYaw));
        double distFromMax = getShortestAngularDistance(normalizeAngle360(maxYaw), normAngle);
        double t = distFromMin / (maxYaw - minYaw);
        if (!Double.isFinite(t)) {
            t = 0.5;
        }
        if (distFromMax > span) {
            t = -t;
        }
        return t;
    }

    public static double getNormalizedYawInBox(AxisAlignedBB box, Vec3 eyePos, double yaw) {
        double[] range = getYawRange(eyePos, box);
        return getNormalizedYawPosition(range[0], range[1], yaw);
    }

    public static double getNormalizedPitchInBox(AxisAlignedBB box, Vec3 eyePos, double pitch) {
        double[] range = getPitchRange(eyePos, box);
        return (pitch - range[0]) / (range[1] - range[0]);
    }

    public static double getShortestAngularDistance(double a, double b) {
        double diff = Math.abs(a - b);
        return Math.min(diff, 360.0 - diff);
    }

    public static double normalizeAngle360(double angle) {
        angle %= 360.0;
        if (angle >= 360.0) {
            angle -= 360.0;
        }
        if (angle < 0.0) {
            angle += 360.0;
        }
        return angle;
    }

    public static double[] findMinMaxWithIndices(double[] values) {
        double min = 1000.0;
        double max = -1000.0;
        int minIdx = 0;
        int maxIdx = 0;
        for (int i = 0; i < values.length; i++) {
            double v = values[i];
            if (v < min) {
                min = v;
                minIdx = i;
            }
            if (v > max) {
                max = v;
                maxIdx = i;
            }
        }
        return new double[]{min, max, (double) minIdx, (double) maxIdx};
    }
}
