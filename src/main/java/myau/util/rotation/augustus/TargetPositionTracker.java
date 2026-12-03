package myau.util.rotation.augustus;

import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class TargetPositionTracker {
    public EntityLivingBase targetEntity;
    public double trackedPosX;
    public double trackedPosY;
    public double trackedPosZ;
    public double lastPosX;
    public double lastPosY;
    public double lastPosZ;
    public int lastUpdateTick = 0;

    public TargetPositionTracker(EntityLivingBase targetEntity) {
        this.targetEntity = targetEntity;
        this.trackedPosX = targetEntity.posX;
        this.trackedPosY = targetEntity.posY;
        this.trackedPosZ = targetEntity.posZ;
    }

    public void updateTrackedPosition(double leadFactor) {
        this.lastUpdateTick = this.targetEntity.ticksExisted;
        Vec3 curr = McGeometryHelper.getInterpolatedPos(this.targetEntity, 1.0F);
        Vec3 prev = McGeometryHelper.getInterpolatedPos(this.targetEntity, 0.0F);

        double tx = (this.trackedPosX - prev.xCoord) / (curr.xCoord - prev.xCoord);
        double ty = (this.trackedPosY - prev.yCoord) / (curr.yCoord - prev.yCoord);
        double tz = (this.trackedPosZ - prev.zCoord) / (curr.zCoord - prev.zCoord);
        if (!Double.isFinite(tx)) {
            tx = 0.0;
        }
        if (!Double.isFinite(ty)) {
            ty = 0.0;
        }
        if (!Double.isFinite(tz)) {
            tz = 0.0;
        }

        double maxT = Math.max(Math.max(Math.max(tx, ty), tz), -0.5);
        leadFactor = Math.max(leadFactor, MathHelper.clamp_double(maxT, -1.0, 1.0) + Math.random() * 0.1);

        this.trackedPosX = MathHelper.clamp_double(prev.xCoord + (curr.xCoord - prev.xCoord) * leadFactor, curr.xCoord - 1.0, curr.xCoord + 1.0);
        this.trackedPosY = MathHelper.clamp_double(prev.yCoord + (curr.yCoord - prev.yCoord) * leadFactor, curr.yCoord - 1.0, curr.yCoord + 1.0);
        this.trackedPosZ = MathHelper.clamp_double(prev.zCoord + (curr.zCoord - prev.zCoord) * leadFactor, curr.zCoord - 1.0, curr.zCoord + 1.0);
        this.lastPosX = curr.xCoord;
        this.lastPosY = curr.yCoord;
        this.lastPosZ = curr.zCoord;
    }

    public Vec3 getTrackedPosition() {
        return new Vec3(this.trackedPosX, this.trackedPosY, this.trackedPosZ);
    }

    public Vec3 getLastPosition() {
        return new Vec3(this.lastPosX, this.lastPosY, this.lastPosZ);
    }
}
