package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.HitboxAngleUtil;

public class UNoise3MidAimMode extends UNoise3AimMode {
    public UNoise3MidAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "middle", "Mid", UNoise3AimConstraintType.POINT, vertical);
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double angle = HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, 0.5);
        return this.isSurfaceRestrictionActive() ? this.clampToUnoccludedBounds(ctx, angle) : angle;
    }
}
