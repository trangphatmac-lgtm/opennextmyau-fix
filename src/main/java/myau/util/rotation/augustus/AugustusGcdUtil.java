package myau.util.rotation.augustus;

import java.util.ArrayList;
import java.util.Collections;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class AugustusGcdUtil {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private AugustusGcdUtil() {
    }

    public static float wrapAngleTo180(float angle) {
        angle %= 360.0F;
        if (angle > 180.0F) {
            angle -= 360.0F;
        }
        if (angle < -180.0F) {
            angle += 360.0F;
        }
        return angle;
    }

    public static float updateAngle(float current, float target, float maxStep) {
        float delta = wrapAngleTo180(target - current);
        if (delta >= maxStep) {
            delta = maxStep;
        }
        if (delta <= -maxStep) {
            delta = -maxStep;
        }
        return current + delta;
    }

    public static float interpolateAngleIfLarge(float current, float target, float factor) {
        float delta = wrapAngleTo180(target - current);
        if (!(delta > 10.0F) && !(delta < -10.0F)) {
            factor = 1.0F;
        }
        return current + factor * delta;
    }

    public static float accelerateAngle(
        float current,
        float target,
        float maxSpeed,
        float prevDelta,
        float accelStep,
        float minAccel,
        float maxAccel,
        boolean useTargetRate,
        float targetRate
    ) {
        prevDelta = Math.abs(prevDelta);
        double avgAccel = (double) (minAccel + (maxAccel - minAccel) / 2.0F);
        if (avgAccel <= 0.0) {
            avgAccel = 1.0E-6;
        }
        float remaining = updateAngle(current, target, 180.0F) - current;
        double rateOffset = (double) (useTargetRate ? Math.abs(targetRate) : 0.0F);
        float nextSpeed = MathHelper.clamp_float(
            prevDelta + ((double) Math.abs(remaining / Math.max(prevDelta, 1.0F)) > Math.abs(((double) prevDelta - rateOffset) / avgAccel)
                ? accelStep
                : -accelStep),
            0.0F,
            maxSpeed
        );
        return updateAngle(current, target, nextSpeed);
    }

    public static Rotation applyMouseSensitivityFix(
        Rotation out,
        float targetYaw,
        float targetPitch,
        float prevYaw,
        float prevPitch,
        String sensMode
    ) {
        if (targetYaw == prevYaw && targetPitch == prevPitch) {
            out.yaw = targetYaw;
            out.pitch = targetPitch;
            return out;
        }
        float f = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
        float mult = f * f * f * 8.0F;
        if (mult <= 0.0F) {
            out.yaw = targetYaw;
            out.pitch = MathHelper.clamp_float(targetPitch, -90.0F, 90.0F);
            return out;
        }

        if ("Default".equals(sensMode)) {
            int dx = (int) ((6.667 * (double) targetYaw - 6.667 * (double) prevYaw) / (double) mult);
            int dy = (int) ((6.667 * (double) targetPitch - 6.667 * (double) prevPitch) / (double) mult) * -1;
            float yaw = (float) ((double) prevYaw + (double) ((float) dx * mult) * 0.15);
            float pitch = MathHelper.clamp_float((float) ((double) prevPitch - (double) ((float) dy * mult) * 0.15), -90.0F, 90.0F);
            out.yaw = yaw;
            out.pitch = pitch;
            return out;
        }

        int framesPerTick = Math.max(1, AugustusEntityTracker.getFramesPerTick());
        float curYaw = prevYaw;
        float curPitch = prevPitch;
        int totalDx = (int) Math.round(
            6.6666665F
                * EntityBoundsUtil.getShortestSignedAngleDelta(
                    MathHelper.wrapAngleTo180_double((double) prevYaw),
                    MathHelper.wrapAngleTo180_double((double) targetYaw)
                )
                / (double) mult
        );
        int totalDy = Math.round((6.6666665F * targetPitch - 6.6666665F * prevPitch) / mult * -1.0F);

        int accX = 0;
        int accY = 0;
        double errX = 0.0;
        double errY = 0.0;
        double stepX = (double) totalDx / (double) framesPerTick;
        double stepY = (double) totalDy / (double) framesPerTick;
        ArrayList<Integer> xChunks = new ArrayList<>();
        ArrayList<Integer> yChunks = new ArrayList<>();

        for (int i = 0; i < framesPerTick - 1; i++) {
            errX += stepX;
            errY += stepY;
            int cx = (int) Math.round(errX - (double) accX);
            int cy = (int) Math.round(errY - (double) accY);
            xChunks.add(cx);
            yChunks.add(cy);
            accX += cx;
            accY += cy;
        }

        Collections.shuffle(xChunks);
        Collections.shuffle(yChunks);

        for (int i = 0; i < xChunks.size(); i++) {
            float fx = (float) xChunks.get(i).intValue() * mult;
            float fy = (float) yChunks.get(i).intValue() * mult;
            curYaw = (float) ((double) curYaw + (double) fx * 0.15);
            curPitch = MathHelper.clamp_float((float) ((double) curPitch - (double) fy * 0.15), -90.0F, 90.0F);
        }

        int remX = (int) (
            6.6666665F
                * EntityBoundsUtil.getShortestSignedAngleDelta(
                    MathHelper.wrapAngleTo180_double((double) curYaw),
                    MathHelper.wrapAngleTo180_double((double) targetYaw)
                )
                / (double) mult
        );
        int remY = (int) ((6.6666665F * targetPitch - 6.6666665F * curPitch) / mult) * -1;
        out.yaw = (float) ((double) curYaw + (double) ((float) remX * mult) * 0.15);
        out.pitch = MathHelper.clamp_float((float) ((double) curPitch - (double) ((float) remY * mult) * 0.15), -90.0F, 90.0F);
        return out;
    }

    public static Rotation applyGcdFix(float yaw, float pitch, float prevYaw, float prevPitch, String sensMode) {
        return applyMouseSensitivityFix(new Rotation(), yaw, pitch, prevYaw, prevPitch, sensMode);
    }

    public static float applyYawGcd(float yaw, float prevYaw, String sensMode) {
        return applyGcdFix(yaw, 0.0F, prevYaw, 0.0F, sensMode).yaw;
    }

    public static float applyPitchGcd(float pitch, float prevPitch, String sensMode) {
        return applyGcdFix(0.0F, pitch, 0.0F, prevPitch, sensMode).pitch;
    }

    public static float updateYawWithGcd(float current, float target, float maxStep, String sensMode) {
        float next = updateAngle(current, target, maxStep);
        return next == current ? current : applyYawGcd(next, current, sensMode);
    }

    public static float updatePitchWithGcd(float current, float target, float maxStep, String sensMode) {
        float next = updateAngle(current, target, maxStep);
        return next == current ? current : applyPitchGcd(next, current, sensMode);
    }

    public static int[] computeMouseDeltas(float targetYaw, float targetPitch, float prevYaw, float prevPitch) {
        float f = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
        float mult = f * f * f * 8.0F;
        if (mult <= 0.0F) {
            return new int[]{0, 0};
        }
        int dx = (int) Math.round(
            6.6666665F
                * EntityBoundsUtil.getShortestSignedAngleDelta(
                    MathHelper.wrapAngleTo180_double((double) prevYaw),
                    MathHelper.wrapAngleTo180_double((double) targetYaw)
                )
                / (double) mult
        );
        int dy = (int) Math.round((6.667 * (double) targetPitch - 6.667 * (double) prevPitch) / (double) mult) * -1;
        return new int[]{dx, dy};
    }

    public static Rotation applyMouseDeltas(int dx, int dy, float prevYaw, float prevPitch) {
        float f = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
        float mult = f * f * f * 8.0F;
        float yaw = (float) ((double) prevYaw + (double) ((float) dx * mult) * 0.15);
        float pitch = MathHelper.clamp_float((float) ((double) prevPitch - (double) ((float) dy * mult) * 0.15), -90.0F, 90.0F);
        return new Rotation(yaw, pitch);
    }

    public static float quantizeAngleDelta(float base, float delta) {
        float f = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
        float mult = f * f * f * 8.0F;
        if (mult <= 0.0F) {
            return base + delta;
        }
        return (float) ((int) ((double) delta / 0.15 / (double) mult)) * mult * 0.15F + base;
    }

    public static double computeAngleBetweenRotations(Rotation a, Rotation b, Rotation c) {
        if (a == null || b == null || c == null || b.equalsRotation(c) || c.equalsRotation(a) || b.equalsRotation(a)) {
            return 0.0;
        }
        double d1 = rotationDistance2D(b, c);
        double d2 = rotationDistance2D(a, b);
        double d3 = rotationDistance2D(a, c);
        if (d1 < 0.25 || d2 < 0.25 || d3 < 0.25) {
            return 0.0;
        }
        double angle = Math.acos((d1 * d1 + d2 * d2 - d3 * d3) / (2.0 * d1 * d2)) * (180.0 / Math.PI);
        return !Double.isFinite(angle) ? 0.0 : (double) ((float) angle);
    }

    public static double rotationDistance2D(Rotation a, Rotation b) {
        float dy = a.yaw - b.yaw;
        float dp = a.pitch - b.pitch;
        return Math.sqrt((double) (dp * dp + dy * dy));
    }

    public static Vec3 clampPointToBox(Vec3 point, AxisAlignedBB box) {
        return new Vec3(
            MathHelper.clamp_double(point.xCoord, box.minX, box.maxX),
            MathHelper.clamp_double(point.yCoord, box.minY, box.maxY),
            MathHelper.clamp_double(point.zCoord, box.minZ, box.maxZ)
        );
    }

    public static AxisAlignedBB createEntityBoxAt(EntityLivingBase entity, double x, double y, double z) {
        float border = entity.getCollisionBorderSize();
        float halfW = entity.width / 2.0F + border;
        return new AxisAlignedBB(
            x - (double) halfW,
            y - (double) border,
            z - (double) halfW,
            x + (double) halfW,
            y + (double) entity.height + (double) border,
            z + (double) halfW
        );
    }

    public static Vec3 getScaledNearestPointInBox(Vec3 origin, AxisAlignedBB box, int heightPct, int widthPct) {
        double width = box.maxX - box.minX;
        double height = box.maxY - box.minY;
        double scaledW = width * ((double) widthPct / 100.0);
        double scaledH = height * ((double) heightPct / 100.0);
        AxisAlignedBB scaled = box.expand((scaledW - width) / 2.0, (scaledH - height) / 2.0, (scaledW - width) / 2.0);
        return clampPointToBox(origin, scaled);
    }

    public static Vec3 getBestHitVec(Entity entity, int heightPct, int widthPct) {
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        float border = entity.getCollisionBorderSize();
        AxisAlignedBB box = entity.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
        return getScaledNearestPointInBox(eyes, box, heightPct, widthPct);
    }

    public static Vec3 getNearestLookPointOnEntity(Entity entity, int heightPct, int widthPct, Rotation currentRot) {
        EntityPlayerSP player = mc.thePlayer;
        Vec3 eyes = player.getPositionEyes(1.0F);
        float border = entity.getCollisionBorderSize();
        AxisAlignedBB box = entity.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
        double width = box.maxX - box.minX;
        double height = box.maxY - box.minY;
        double scaledW = width * ((double) widthPct / 100.0);
        double scaledH = height * ((double) heightPct / 100.0);
        box = box.expand((scaledW - width) / 2.0, (scaledH - height) / 2.0, (scaledW - width) / 2.0);
        double dist = eyes.distanceTo(McGeometryHelper.getCenter(box));
        Vec3 look = McGeometryHelper.getLookCustom2(player, 1.0F, currentRot.yaw, currentRot.pitch);
        Vec3 projected = eyes.addVector(look.xCoord * dist, look.yCoord * dist, look.zCoord * dist);
        return clampPointToBox(projected, box);
    }

    public static Rotation getRotationsBetweenPoints(Vec3 to, Vec3 from, Rotation current, float maxYaw, float maxPitch) {
        double dx = to.xCoord - from.xCoord;
        double dy = to.yCoord - from.yCoord;
        double dz = to.zCoord - from.zCoord;
        float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI - 90.0);
        float pitch = (float) (-(MathHelper.atan2(dy, (double) MathHelper.sqrt_double(dx * dx + dz * dz)) * 180.0 / Math.PI));
        return new Rotation(updateAngle(current.yaw, yaw, maxYaw), updateAngle(current.pitch, pitch, maxPitch));
    }

    public static double[] getNormalizedAnglesInBox(Vec3 eyes, AxisAlignedBB box, double yaw, double pitch) {
        return new double[]{
            HitboxAngleUtil.getNormalizedYawInBox(box, eyes, yaw),
            HitboxAngleUtil.getNormalizedPitchInBox(box, eyes, pitch)
        };
    }

    public static double[] projectNormalizedAnglesBetweenOrigins(
        Vec3 originA,
        Vec3 originB,
        AxisAlignedBB boxA,
        AxisAlignedBB boxB,
        double normYaw,
        double normPitch
    ) {
        double yaw = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(HitboxAngleUtil.getYawRange(originA, boxA), normYaw));
        double pitch = HitboxAngleUtil.lerpRange(HitboxAngleUtil.getPitchRange(originA, boxA), normPitch);
        double outYaw = MathHelper.clamp_double(HitboxAngleUtil.getNormalizedYawInBox(boxB, originB, yaw), 0.0, 1.0);
        double outPitch = MathHelper.clamp_double(HitboxAngleUtil.getNormalizedPitchInBox(boxB, originB, pitch), 0.0, 1.0);
        return new double[]{outYaw, outPitch};
    }

    public static double lerpYaw(double a, double b, double t) {
        a = MathHelper.wrapAngleTo180_double(a);
        b = MathHelper.wrapAngleTo180_double(b);
        return MathHelper.wrapAngleTo180_double(a + EntityBoundsUtil.getShortestSignedAngleDelta(a, b) * t);
    }

    public static double lerpPitch(double a, double b, double t) {
        return MathHelper.clamp_double(a + (b - a) * t, -90.0, 90.0);
    }
}
