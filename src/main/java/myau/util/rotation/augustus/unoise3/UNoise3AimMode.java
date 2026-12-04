package myau.util.rotation.augustus.unoise3;

import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.util.rotation.augustus.AugustusGcdUtil;
import myau.util.rotation.augustus.HitboxAngleUtil;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.IntervalNoiseConfig;
import myau.util.rotation.augustus.settings.PropertyCollector;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;

public abstract class UNoise3AimMode {
    protected static final Minecraft mc = Minecraft.getMinecraft();

    protected final UNoise3SettingContext modeCtx;
    private final String name;
    private final boolean supportsSurfaceRestriction;
    private boolean vertical;
    public final IntervalNoiseConfig strengthNoise;

    private BooleanProperty restrictToHittableSurface;
    private FloatProperty unrestrictedRotationStrength;
    private FloatProperty restrictionStrength;
    private FloatProperty minSurfaceSize;
    private FloatProperty restrictionStrengthBlocksOnly;
    private FloatProperty minSurfaceSizeBlocksOnly;
    private BooleanProperty limitSurfaceToBoundingBox;

    public UNoise3AimMode(
        UNoise3SettingContext parentCtx,
        String modeKey,
        String displayName,
        UNoise3AimConstraintType constraintType,
        boolean vertical
    ) {
        this.name = displayName;
        this.supportsSurfaceRestriction = constraintType != UNoise3AimConstraintType.NONE;
        this.vertical = vertical;
        this.modeCtx = parentCtx.child(modeKey);

        PropertyCollector collector = this.modeCtx.getCollector();
        this.strengthNoise = new IntervalNoiseConfig(
            collector,
            this.modeCtx.key("strength"),
            0.0F,
            0.0F,
            0.0F,
            100.0F,
            true,
            false,
            this.modeCtx.getVisibility()
        );
        this.strengthNoise.addDefaultLayer();

        if (this.supportsSurfaceRestriction) {
            this.initSurfaceRestrictionSettings(constraintType);
        }
    }

    private void initSurfaceRestrictionSettings(UNoise3AimConstraintType constraintType) {
        PropertyCollector collector = this.modeCtx.getCollector();
        BooleanSupplier vis = this.modeCtx.getVisibility();
        this.restrictToHittableSurface = collector.addBoolean(this.modeCtx.key("restrict-to-hittable-surface"), false, vis);
        if (constraintType != UNoise3AimConstraintType.POINT) {
            BooleanSupplier surfVis = PropertyCollector.and(vis, this.restrictToHittableSurface::getValue);
            this.unrestrictedRotationStrength = collector.addFloat(this.modeCtx.key("surface-unrestricted-strength"), 0.0F, 0.0F, 100.0F, surfVis);
            this.restrictionStrength = collector.addFloat(this.modeCtx.key("surface-restriction-strength"), 100.0F, 0.0F, 100.0F, surfVis);
            this.minSurfaceSize = collector.addFloat(this.modeCtx.key("surface-min-size"), 1.0F, 0.0F, 30.0F, surfVis);
            this.restrictionStrengthBlocksOnly = collector.addFloat(this.modeCtx.key("surface-blocks-only-strength"), 100.0F, 0.0F, 100.0F, surfVis);
            this.minSurfaceSizeBlocksOnly = collector.addFloat(this.modeCtx.key("surface-blocks-only-min-size"), 1.0F, 0.0F, 30.0F, surfVis);
            if (this.vertical) {
                this.limitSurfaceToBoundingBox = collector.addBoolean(this.modeCtx.key("surface-limit-to-bounding-box"), false, surfVis);
            }
        }
    }

    public UNoise3SettingContext getModeContext() {
        return this.modeCtx;
    }

    public String getName() {
        return this.name;
    }

    public boolean isVertical() {
        return this.vertical;
    }

    public void setVertical(boolean vertical) {
        this.vertical = vertical;
    }

    public IntervalNoiseConfig getStrengthNoise() {
        return this.strengthNoise;
    }

    public boolean isSurfaceRestrictionActive() {
        return this.supportsSurfaceRestriction && this.restrictToHittableSurface != null && this.restrictToHittableSurface.getValue();
    }

    public double clampToUnoccludedBounds(UNoise3AimContext ctx, double angle) {
        double[] unoccluded = ctx.unoccludedAngleBounds;
        if (unoccluded == null) {
            return angle;
        }
        if (ctx.vertical) {
            return MathHelper.clamp_double(angle, unoccluded[0], unoccluded[1]);
        }
        double norm = HitboxAngleUtil.getNormalizedYawPosition(ctx.expandedAngleBounds[0], ctx.expandedAngleBounds[1], angle);
        double minNorm = HitboxAngleUtil.getNormalizedYawPosition(ctx.expandedAngleBounds[0], ctx.expandedAngleBounds[1], unoccluded[0]);
        double maxNorm = HitboxAngleUtil.getNormalizedYawPosition(ctx.expandedAngleBounds[0], ctx.expandedAngleBounds[1], unoccluded[1]);
        norm = MathHelper.clamp_double(norm, Math.min(minNorm, maxNorm), Math.max(minNorm, maxNorm));
        return MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(ctx.expandedAngleBounds, norm));
    }

    private double[] blendRestrictedBounds(double[] restricted, double[] base, double minSize, double factor, boolean vertical) {
        if (vertical) {
            double[] blended = new double[]{
                AugustusGcdUtil.lerpPitch(base[0], restricted[0], factor),
                AugustusGcdUtil.lerpPitch(base[1], restricted[1], factor)
            };
            if (Math.abs(blended[0] - blended[1]) < minSize) {
                double mid = (blended[0] + blended[1]) / 2.0;
                blended[0] = mid - minSize;
                blended[1] = mid + minSize;
                if (this.limitSurfaceToBoundingBox != null && this.limitSurfaceToBoundingBox.getValue()) {
                    blended[0] = Math.max(blended[0], base[0]);
                    blended[1] = Math.min(blended[1], base[1]);
                }
            }
            return HitboxAngleUtil.findMinMaxWithIndices(blended);
        }
        double[] blended = new double[]{
            AugustusGcdUtil.lerpYaw(base[0], restricted[0], factor),
            AugustusGcdUtil.lerpYaw(base[1], restricted[1], factor)
        };
        blended = HitboxAngleUtil.normalizeYawInterval(blended[0], blended[1]);
        if (HitboxAngleUtil.getShortestAngularDistance(MathHelper.wrapAngleTo180_double(blended[0]), MathHelper.wrapAngleTo180_double(blended[1])) < minSize) {
            double mid = HitboxAngleUtil.lerpRange(blended, 0.5);
            blended[0] = mid - minSize;
            blended[1] = mid + minSize;
        }
        return blended;
    }

    public double[] getEffectiveAngleBounds(UNoise3AimContext ctx, boolean expanded) {
        double[] base = expanded ? ctx.expandedAngleBounds : ctx.exactAngleBounds;
        if (!this.isSurfaceRestrictionActive()
            || this.unrestrictedRotationStrength == null
            || ctx.hittableAngleBounds == null
            || ctx.unoccludedAngleBounds == null) {
            return base;
        }

        double unresW = (double) this.unrestrictedRotationStrength.getValue();
        double hitW = (double) this.restrictionStrength.getValue();
        double blkW = (double) this.restrictionStrengthBlocksOnly.getValue();
        if (unresW == 0.0 && hitW == 0.0 && blkW == 0.0) {
            return base;
        }

        double[] hitBlended = this.blendRestrictedBounds(ctx.hittableAngleBounds, base, (double) this.minSurfaceSize.getValue(), hitW / 100.0, ctx.vertical);
        double[] blkBlended = this.blendRestrictedBounds(ctx.unoccludedAngleBounds, base, (double) this.minSurfaceSizeBlocksOnly.getValue(), blkW / 100.0, ctx.vertical);

        ArrayList<Vec2d> minList = new ArrayList<>(3);
        minList.add(new Vec2d(base[0], unresW / 100.0));
        minList.add(new Vec2d(hitBlended[0], hitW / 100.0));
        minList.add(new Vec2d(blkBlended[0], blkW / 100.0));
        double minOut = UNoise3PointSelector.computeWeightedAngleAverage(minList, !ctx.vertical);

        ArrayList<Vec2d> maxList = new ArrayList<>(3);
        maxList.add(new Vec2d(base[1], unresW / 100.0));
        maxList.add(new Vec2d(hitBlended[1], hitW / 100.0));
        maxList.add(new Vec2d(blkBlended[1], blkW / 100.0));
        double maxOut = UNoise3PointSelector.computeWeightedAngleAverage(maxList, !ctx.vertical);

        return ctx.vertical
            ? HitboxAngleUtil.findMinMaxWithIndices(new double[]{minOut, maxOut})
            : HitboxAngleUtil.normalizeYawInterval(minOut, maxOut);
    }

    public abstract double computeTargetAngle(UNoise3AimContext ctx);

    public double sampleWeight(UNoise3AimContext ctx) {
        this.strengthNoise.stepLayers();
        return this.strengthNoise.sample();
    }

    public void stepNoise() {
    }
}
