package myau.util.rotation.augustus.unoise3;

import myau.property.properties.FloatProperty;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.math.AugustusRandom;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class UNoise3EsoundAimMode extends UNoise3AimMode {
    private final EsoundAimAxisState horizontalState = new EsoundAimAxisState();
    private final EsoundAimAxisState verticalState = new EsoundAimAxisState();
    private final FloatProperty lockTolerance;

    public UNoise3EsoundAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "esound", "Esound", UNoise3AimConstraintType.SURFACE_LIMITER, vertical);
        this.lockTolerance = this.modeCtx.getCollector().addFloat(
            this.modeCtx.key("lock-tolerance"),
            1.5F,
            0.5F,
            3.0F,
            this.modeCtx.getVisibility()
        );
    }

    @Override
    public void stepNoise() {
        super.stepNoise();
        this.horizontalState.onTick();
        this.verticalState.onTick();
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        return ctx.vertical
            ? this.updateAxisAim(ctx, this.verticalState, true)
            : this.updateAxisAim(ctx, this.horizontalState, false);
    }

    private double interpolateAxisAngle(EsoundAimAxisState state, boolean vertical) {
        double t = (double) (state.interpolationStep + 1) / (double) Math.max(1, state.interpolationDuration);
        double angle;
        if (vertical) {
            angle = state.startAngle + (state.targetAngle - state.startAngle) * t;
        } else {
            double start = (double) MathHelper.wrapAngleTo180_float((float) state.startAngle);
            double diff = (double) MathHelper.wrapAngleTo180_float((float) state.targetAngle) - start;
            if (diff > 180.0) {
                diff -= 360.0;
            } else if (diff < -180.0) {
                diff += 360.0;
            }
            angle = (double) MathHelper.wrapAngleTo180_float((float) (start + diff * t));
        }
        state.interpolationStep++;
        return angle;
    }

    private double updateAxisAim(UNoise3AimContext ctx, EsoundAimAxisState state, boolean vertical) {
        double[] bounds = this.getEffectiveAngleBounds(ctx, true);
        boolean outside = this.isOutsideAngleBounds(ctx, bounds);
        state.ticksSinceRetarget++;
        if ((outside && state.locked) || state.ticksSinceRetarget > state.retargetIntervalTicks) {
            state.normalizedAimOffset = this.sampleTargetOffset(ctx, bounds);
            state.locked = false;
            state.startAngle = ctx.currentAngle;
            state.angleBounds[0] = bounds[0];
            state.angleBounds[1] = bounds[1];
            state.interpolationStep = 0;
            state.ticksSinceRetarget = 0;
            state.retargetIntervalTicks = AugustusRandom.nextInt(1003, 1005);
            state.interpolationDuration = AugustusRandom.nextInt(4, 7);
        }

        if (!state.locked) {
            state.angleBounds[0] = bounds[0];
            state.angleBounds[1] = bounds[1];
            if (vertical) {
                Vec3 delta = ctx.closestTargetPoint.subtract(ctx.playerEyePos);
                state.targetAngle = -Math.atan2(delta.yCoord, McGeometryHelper.horizontalLength(delta)) / Math.PI * 180.0;
                double norm = HitboxAngleUtil.inverseLerpRange(bounds, state.targetAngle) + state.normalizedAimOffset;
                state.targetAngle = HitboxAngleUtil.lerpRange(bounds, norm);
            } else {
                state.targetAngle = HitboxAngleUtil.lerpRange(bounds, state.normalizedAimOffset);
            }

            if (!this.isWithinLockTolerance(ctx, state.normalizedAimOffset, vertical)
                && state.ticksSinceRetarget <= state.interpolationDuration + 2) {
                if (state.interpolationStep < state.interpolationDuration) {
                    return this.interpolateAxisAngle(state, vertical);
                }
                return state.targetAngle;
            }

            state.locked = true;
            state.ticksSinceRetarget = 1000;
        }
        return ctx.currentAngle;
    }

    private boolean isOutsideAngleBounds(UNoise3AimContext ctx, double[] bounds) {
        double norm = this.computeNormalizedPosition(ctx, bounds);
        return norm < 0.0 || norm > 1.0;
    }

    private boolean isWithinLockTolerance(UNoise3AimContext ctx, double offset, boolean vertical) {
        double tol = (double) this.lockTolerance.getValue();
        double goal = HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, offset);
        double dist = vertical
            ? Math.abs(ctx.currentAngle - goal)
            : Math.abs(HitboxAngleUtil.getShortestAngularDistance(ctx.currentAngle, goal));
        return dist <= tol;
    }

    private double computeNormalizedPosition(UNoise3AimContext ctx, double[] bounds) {
        return ctx.vertical
            ? HitboxAngleUtil.inverseLerpRange(bounds, ctx.currentAngle)
            : HitboxAngleUtil.getNormalizedYawPosition(bounds[0], bounds[1], ctx.currentAngle);
    }

    private double sampleTargetOffset(UNoise3AimContext ctx, double[] bounds) {
        if (ctx.vertical) {
            return AugustusRandom.nextDouble(-0.1, 0.1);
        }
        double norm = this.computeNormalizedPosition(ctx, bounds);
        if (norm < 0.1) {
            return 0.7 + AugustusRandom.nextDouble(0.0, 0.15);
        }
        if (norm > 0.9) {
            return 0.15 + AugustusRandom.nextDouble(0.0, 0.15);
        }
        return 0.5 + AugustusRandom.nextDouble(-0.35, 0.35);
    }
}
