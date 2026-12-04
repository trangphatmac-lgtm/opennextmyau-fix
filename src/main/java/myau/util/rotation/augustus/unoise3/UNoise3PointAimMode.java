package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.settings.VarianceNoiseConfig;
import net.minecraft.util.Vec3;

public class UNoise3PointAimMode extends UNoise3AimMode {
    private final VarianceNoiseConfig xNoise;
    private final VarianceNoiseConfig zNoise;

    public UNoise3PointAimMode(UNoise3SettingContext parentCtx, boolean vertical) {
        super(parentCtx, "point", "Point", UNoise3AimConstraintType.NONE, vertical);
        this.xNoise = new VarianceNoiseConfig(this.modeCtx.getCollector(), this.modeCtx.key("x"), true, this.modeCtx.getVisibility())
            .withVariance(100.0F, 0.0F, 100.0F);
        this.xNoise.addDefaultLayer();
        this.zNoise = new VarianceNoiseConfig(this.modeCtx.getCollector(), this.modeCtx.key("z"), true, this.modeCtx.getVisibility())
            .withVariance(100.0F, 0.0F, 100.0F);
        this.zNoise.addDefaultLayer();
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double px = MathStatisticsUtil.lerp(ctx.targetBoundingBox.minX, ctx.targetBoundingBox.maxX, this.xNoise.sampleWithVariance(0.5, 0.5));
        double pz = MathStatisticsUtil.lerp(ctx.targetBoundingBox.minZ, ctx.targetBoundingBox.maxZ, this.zNoise.sampleWithVariance(0.5, 0.5));
        Vec3 delta = new Vec3(px, 0.0, pz).subtract(ctx.playerEyePos);
        return Math.atan2(delta.zCoord, delta.xCoord) / Math.PI * 180.0 - 90.0;
    }

    @Override
    public void stepNoise() {
        this.xNoise.stepLayers();
        this.zNoise.stepLayers();
    }
}
