package myau.util.rotation.augustus.unoise3;

import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import net.minecraft.util.MathHelper;

public class UNoise3NearestVecAimMode extends UNoise3AimMode {
    private final BooleanProperty expandBB;
    private final BooleanProperty disableWhenNearEdge;
    private final RandomizedRangeConfig nearEdgeThreshold;

    public UNoise3NearestVecAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "nearest-vector", "NearestVec", UNoise3AimConstraintType.SURFACE_LIMITER, vertical);
        PropertyCollector collector = this.modeCtx.getCollector();
        this.expandBB = collector.addBoolean(this.modeCtx.key("expand-bounding-box"), false, this.modeCtx.getVisibility());
        this.disableWhenNearEdge = collector.addBoolean(this.modeCtx.key("disable-when-near-edge"), false, this.modeCtx.getVisibility());
        this.nearEdgeThreshold = collector.addRandomizedFloatRange(
            this.modeCtx.key("near-edge-threshold"),
            0.1F,
            0.2F,
            0.0F,
            0.5F,
            false,
            PropertyCollector.and(this.modeCtx.getVisibility(), this.disableWhenNearEdge::getValue)
        );
    }

    @Override
    public double sampleWeight(UNoise3AimContext ctx) {
        double weight = super.sampleWeight(ctx);
        return Double.isFinite(this.computeTargetAngle(ctx)) ? weight : 0.0;
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double[] bounds = this.getEffectiveAngleBounds(ctx, this.expandBB.getValue());
        if (ctx.vertical) {
            double norm = HitboxAngleUtil.inverseLerpRange(bounds, ctx.currentAngle);
            if (this.disableWhenNearEdge.getValue()) {
                if (norm < 0.0 || norm > 1.0 || norm < this.nearEdgeThreshold.getLastValue() || norm > 1.0 - this.nearEdgeThreshold.getLastValue()) {
                    this.nearEdgeThreshold.nextValue();
                    return Double.NaN;
                }
            }
            if (norm >= 0.0 && norm <= 1.0) {
                return ctx.currentAngle;
            }
            return Math.abs(bounds[0] - ctx.currentAngle) > Math.abs(bounds[1] - ctx.currentAngle) ? bounds[1] : bounds[0];
        }

        double norm = HitboxAngleUtil.getNormalizedYawPosition(bounds[0], bounds[1], ctx.currentAngle);
        if (this.disableWhenNearEdge.getValue()) {
            if (norm < 0.0 || norm > 1.0 || norm < this.nearEdgeThreshold.getLastValue() || norm > 1.0 - this.nearEdgeThreshold.getLastValue()) {
                this.nearEdgeThreshold.nextValue();
                return Double.NaN;
            }
        }
        if (norm >= 0.0 && norm <= 1.0) {
            return ctx.currentAngle;
        }
        return HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(bounds[0]), ctx.currentAngle)
            > HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(bounds[1]), ctx.currentAngle)
            ? bounds[1]
            : bounds[0];
    }
}
