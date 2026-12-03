package myau.util.rotation.augustus;

import java.util.Random;
import myau.util.rotation.augustus.math.Vec2d;
import net.minecraft.util.MathHelper;

public class BezierRotationStepper {
    public static final int SUBSTEPS_PER_TICK = 3;
    public boolean adaptCurveIfNeeded = false;
    public double aimSpeed = 8.0;
    public double preDecelerationFactor = 1.0;
    public double postDecelerationFactor = 1.0;
    public final Random random = new Random();
    private float stepPhase = 0.0F;

    public RotationKinematicState step(RotationKinematicState state, BezierCurve2D curve, double targetAngularSlope) {
        this.stepPhase += 0.05F;
        Vec2d angularVelocity = state.getAngularVelocity();
        Vec2d targetPoint = curve.evaluate(MathHelper.clamp_double(curve.getProgress(), 0.0, 1.0));
        Vec2d endPoint = curve.evaluate(1.0);
        double bestDistSq = 1000.0;
        double bestProgress = curve.getProgress();

        for (double t = curve.getProgress(); t <= 1.0; t += 0.01) {
            Vec2d sample = curve.evaluate(t);
            double dy = EntityBoundsUtil.getShortestSignedAngleDelta(state.getYaw(), sample.x);
            double dp = state.getPitch() - sample.y;
            double distSq = dy * dy + dp * dp;
            if (bestDistSq > distSq || targetPoint == null) {
                targetPoint = sample;
                bestDistSq = distSq;
                bestProgress = t;
            }
        }

        if (this.adaptCurveIfNeeded) {
            curve.setProgress(bestProgress + 1.0 / (double) (curve.durationTicks + 1));
        }

        double stepScale = 1.0;
        double yaw = state.getYaw();
        double pitch = state.getPitch();
        double goalYaw = MathHelper.wrapAngleTo180_double(targetPoint.x);
        double goalPitch = MathHelper.clamp_double(targetPoint.y, -90.0, 90.0);
        double endYaw = MathHelper.wrapAngleTo180_double(endPoint.x);
        double endPitch = MathHelper.clamp_double(endPoint.y, -90.0, 90.0);
        double initialYawSign = Math.signum(EntityBoundsUtil.getShortestSignedAngleDelta(state.getYaw(), goalYaw));
        double initialPitchSign = Math.signum(goalPitch - pitch);
        boolean yawReached = false;
        boolean pitchReached = false;

        for (int i = 0; i < SUBSTEPS_PER_TICK; i++) {
            double remYaw = EntityBoundsUtil.getShortestSignedAngleDelta(yaw, goalYaw);
            double remPitch = goalPitch - pitch;
            double endRemYaw = EntityBoundsUtil.getShortestSignedAngleDelta(yaw, endYaw);
            double endRemPitch = endPitch - pitch;
            if (curve.stationary) {
                remYaw = 0.0;
                remPitch = 0.0;
                endRemYaw = 0.0;
                endRemPitch = 0.0;
            }

            Vec2d desiredVel = new Vec2d(remYaw / 0.15, remPitch / 0.15);
            Vec2d endVel = new Vec2d(endRemYaw / 0.15, endRemPitch / 0.15);
            if (Math.signum(endVel.x) != Math.signum(desiredVel.x)) {
                endVel.x = desiredVel.x;
            }
            if (Math.signum(endVel.y) != Math.signum(desiredVel.y)) {
                endVel.y = desiredVel.y;
            }

            double maxAccelX = Math.signum(desiredVel.x) != Math.signum(angularVelocity.x)
                ? this.aimSpeed * this.postDecelerationFactor
                : this.aimSpeed;
            double maxAccelY = Math.signum(desiredVel.y) != Math.signum(angularVelocity.y)
                ? this.aimSpeed * this.postDecelerationFactor
                : this.aimSpeed;
            maxAccelX *= this.random.nextDouble() * 0.2 + 0.8;
            maxAccelY *= this.random.nextDouble() * 0.2 + 0.8;

            double preDecel = this.aimSpeed * this.preDecelerationFactor;
            double leadVel = Math.abs(targetAngularSlope / 0.15 / 3.0 * stepScale);
            if (Math.signum(targetAngularSlope) != Math.signum(desiredVel.x)) {
                leadVel = 0.0;
            }

            double clampedSpeedX = Math.min(leadVel + Math.sqrt(2.0) * Math.sqrt(preDecel * Math.abs(endVel.x)), Math.abs(endVel.x));
            double clampedSpeedY = Math.min(Math.sqrt(2.0) * preDecel * Math.sqrt(Math.abs(endVel.y) / (2.0 * preDecel - 1.0)), Math.abs(endVel.y));
            double dvX = clampedSpeedX * Math.signum(desiredVel.x) - angularVelocity.x;
            double dvY = clampedSpeedY * Math.signum(desiredVel.y) - angularVelocity.y;

            double limitX = (Math.signum(dvX) != Math.signum(desiredVel.x) || desiredVel.x == 0.0)
                && Math.signum(angularVelocity.x) == Math.signum(desiredVel.x)
                ? Double.MAX_VALUE
                : maxAccelX;
            double limitY = (Math.signum(dvY) != Math.signum(desiredVel.y) || desiredVel.y == 0.0)
                && Math.signum(angularVelocity.y) == Math.signum(desiredVel.y)
                ? Double.MAX_VALUE
                : maxAccelY;

            Vec2d accel = new Vec2d(
                MathHelper.clamp_double(Math.abs(dvX), 0.0, limitX) * Math.signum(dvX),
                MathHelper.clamp_double(Math.abs(dvY), 0.0, limitY) * Math.signum(dvY)
            );
            if (accel.x == Math.signum(angularVelocity.x) && accel.y == Math.signum(angularVelocity.y)) {
                accel.x /= curve.speedScale;
                accel.y /= curve.speedScale;
            }
            if (Double.isNaN(accel.x)) {
                accel.x = 0.0;
                accel.y = 0.0;
                angularVelocity.x = 0.0;
                angularVelocity.y = 0.0;
            }
            if (Double.isNaN(accel.y)) {
                accel.y = 0.0;
            }

            Vec2d nextVel = new Vec2d(
                angularVelocity.x + (yawReached ? 0.0 : accel.x),
                angularVelocity.y + (pitchReached ? 0.0 : accel.y)
            );
            angularVelocity = angularVelocity.scale(1.0 - stepScale).add(nextVel.scale(stepScale));
            if (!yawReached) {
                yaw = MathHelper.wrapAngleTo180_double(yaw + angularVelocity.x * 0.15 * stepScale);
            }
            if (!pitchReached) {
                pitch = MathHelper.clamp_double(pitch + angularVelocity.y * 0.15 * stepScale, -90.0, 90.0);
            }

            double postRemYaw = EntityBoundsUtil.getShortestSignedAngleDelta(yaw, goalYaw);
            double postRemPitch = goalPitch - pitch;
            if (!yawReached && Math.signum(postRemYaw) != initialYawSign && Math.signum(angularVelocity.x) == initialYawSign && !curve.stationary) {
                yaw = goalYaw;
                angularVelocity.x = leadVel * Math.signum(targetAngularSlope);
                yawReached = true;
            }
            if (!pitchReached && Math.signum(postRemPitch) != initialPitchSign && Math.signum(angularVelocity.y) == initialPitchSign && !curve.stationary) {
                pitch = goalPitch;
                angularVelocity.y = 0.0;
                pitchReached = true;
            }
        }

        return new RotationKinematicState(angularVelocity, yaw, pitch);
    }
}
