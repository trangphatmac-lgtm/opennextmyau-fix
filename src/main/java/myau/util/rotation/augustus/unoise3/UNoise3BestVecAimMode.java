package myau.util.rotation.augustus.unoise3;

import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.util.Vec3;

public class UNoise3BestVecAimMode extends UNoise3AimMode {
    private final BooleanProperty onlyIfNotAimingAtCorner;

    public UNoise3BestVecAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "best-vector", "BestVec", UNoise3AimConstraintType.POINT, vertical);
        this.onlyIfNotAimingAtCorner = this.modeCtx.getCollector().addBoolean(
            this.modeCtx.key("only-if-not-aiming-at-corner"),
            false,
            this.modeCtx.getVisibility()
        );
    }

    @Override
    public double sampleWeight(UNoise3AimContext ctx) {
        double weight = super.sampleWeight(ctx);
        return Double.isFinite(this.computeTargetAngle(ctx)) ? weight : 0.0;
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        Vec3 delta = ctx.closestTargetPoint.subtract(ctx.playerEyePos);
        if (ctx.vertical) {
            double pitch = -Math.atan2(delta.yCoord, McGeometryHelper.horizontalLength(delta)) / Math.PI * 180.0;
            if (this.isSurfaceRestrictionActive()) {
                pitch = this.clampToUnoccludedBounds(ctx, pitch);
            }
            return this.onlyIfNotAimingAtCorner.getValue() && pitch != 0.0 ? Double.NaN : pitch;
        }
        double yaw = Math.atan2(delta.zCoord, delta.xCoord) / Math.PI * 180.0 - 90.0;
        if (this.isSurfaceRestrictionActive()) {
            yaw = this.clampToUnoccludedBounds(ctx, yaw);
        }
        if (this.onlyIfNotAimingAtCorner.getValue()) {
            return MathStatisticsUtil.modularDistance(yaw, 90.0) > 1.0E-4 ? yaw : Double.NaN;
        }
        return yaw;
    }
}
