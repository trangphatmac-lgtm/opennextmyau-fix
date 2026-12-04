package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.RayTraceUtil;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;

public class UNoise3RangeBasedAimMode extends UNoise3AimMode {
    private final RandomizedRangeConfig distance;
    private final RandomizedRangeConfig tickOffset;
    private final RandomizedRangeConfig ticksOffTargetSetting;
    private final RandomizedRangeConfig reaimAnyway;
    private final RandomizedRangeConfig rotationOffset;

    private float cachedPitch = 0.0F;
    private double lastTargetDistance = 0.0;
    private int ticksOffTarget = 0;
    private int ticksUntilReaim = 0;

    public UNoise3RangeBasedAimMode(UNoise3SettingContext parentCtx) {
        super(parentCtx, "range-based", "Range based", UNoise3AimConstraintType.POINT, true);
        PropertyCollector collector = this.modeCtx.getCollector();
        this.distance = collector.addRandomizedFloatRange(this.modeCtx.key("distance"), 2.9F, 3.1F, 2.0F, 4.0F, true, this.modeCtx.getVisibility());
        this.tickOffset = collector.addRandomizedIntRange(this.modeCtx.key("tick-offset"), 0, 2, 0, 8, true, this.modeCtx.getVisibility());
        this.ticksOffTargetSetting = collector.addRandomizedIntRange(this.modeCtx.key("ticks-off-target"), 3, 5, 0, 20, true, this.modeCtx.getVisibility());
        this.reaimAnyway = collector.addRandomizedIntRange(this.modeCtx.key("reaim-anyway"), 15, 30, 0, 200, true, this.modeCtx.getVisibility());
        this.rotationOffset = collector.addRandomizedFloatRange(this.modeCtx.key("rotation-offset"), -3.0F, 3.0F, -20.0F, 20.0F, true, this.modeCtx.getVisibility());
    }

    @Override
    public double computeTargetAngle(UNoise3AimContext ctx) {
        double dist = ctx.playerEyePos.distanceTo(ctx.closestTargetPoint);
        boolean reaim = false;
        if (this.ticksUntilReaim > 0) {
            this.ticksUntilReaim--;
        }

        if (!ctx.firstTickOnTarget && this.ticksUntilReaim > 0) {
            if (this.distance.getLastValue() < this.lastTargetDistance && this.distance.getLastValue() > dist) {
                this.ticksUntilReaim = this.tickOffset.nextInt();
                reaim = true;
            }
        } else {
            reaim = true;
        }

        if (!reaim && dist <= 3.0) {
            double dx = ctx.closestTargetPoint.xCoord - ctx.playerEyePos.xCoord;
            double dz = ctx.closestTargetPoint.zCoord - ctx.playerEyePos.zCoord;
            float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI - 90.0);
            float pitch = (float) ctx.lastGoalAngle;
            double baseY = ctx.playerEyePos.yCoord - (double) ctx.player.getEyeHeight();
            MovingObjectPosition hit = RayTraceUtil.rayTraceSingleBox(
                yaw, pitch, 3.0, ctx.playerEyePos.xCoord, baseY, ctx.playerEyePos.zCoord, ctx.targetBoundingBox, ctx.target
            );
            if (hit.typeOfHit == MovingObjectPosition.MovingObjectType.MISS) {
                this.ticksOffTarget++;
            } else {
                this.ticksOffTarget = 0;
            }
        } else {
            this.ticksOffTarget = 0;
        }

        if ((double) this.ticksOffTarget >= this.ticksOffTargetSetting.getLastValue()) {
            reaim = true;
        }

        if (reaim) {
            this.ticksOffTarget = 0;
            this.ticksUntilReaim = this.reaimAnyway.nextInt();
            double dx = ctx.closestTargetPoint.xCoord - ctx.playerEyePos.xCoord;
            double dy = ctx.closestTargetPoint.yCoord - ctx.playerEyePos.yCoord;
            double dz = ctx.closestTargetPoint.zCoord - ctx.playerEyePos.zCoord;
            this.cachedPitch = (float) (
                -(MathHelper.atan2(dy, (double) MathHelper.sqrt_double(dx * dx + dz * dz)) * 180.0 / Math.PI)
                    + this.rotationOffset.nextValue()
            );
        }

        this.lastTargetDistance = dist;
        return (double) this.cachedPitch;
    }
}
