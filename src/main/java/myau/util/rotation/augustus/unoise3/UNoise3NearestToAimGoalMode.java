package myau.util.rotation.augustus.unoise3;

import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.HitboxAngleUtil;
import net.minecraft.util.MathHelper;

public class UNoise3NearestToAimGoalMode extends UNoise3AimMode {
    private final BooleanProperty expandBB;

    public UNoise3NearestToAimGoalMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "nearest-to-aim-goal", "NearestVec to current aimgoal", UNoise3AimConstraintType.SURFACE_LIMITER, vertical);
        this.expandBB = this.modeCtx.getCollector().addBoolean(this.modeCtx.key("expand-bounding-box"), false, this.modeCtx.getVisibility());
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double[] bounds = this.getEffectiveAngleBounds(ctx, this.expandBB.getValue());
        if (ctx.vertical) {
            double norm = HitboxAngleUtil.inverseLerpRange(bounds, ctx.lastGoalAngle);
            if (norm >= 0.0 && norm <= 1.0) {
                return ctx.lastGoalAngle;
            }
            return Math.abs(bounds[0] - ctx.lastGoalAngle) > Math.abs(bounds[1] - ctx.lastGoalAngle) ? bounds[1] : bounds[0];
        }
        double norm = HitboxAngleUtil.getNormalizedYawPosition(bounds[0], bounds[1], ctx.lastGoalAngle);
        if (norm >= 0.0 && norm <= 1.0) {
            return ctx.lastGoalAngle;
        }
        return HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(bounds[0]), ctx.lastGoalAngle)
            > HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(bounds[1]), ctx.lastGoalAngle)
            ? bounds[1]
            : bounds[0];
    }
}
