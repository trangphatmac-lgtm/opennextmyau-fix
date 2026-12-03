package myau.util.rotation.augustus.simulation;

import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.Vec3;

public class EntityMotionSnapshot {
    public Vec3 currentPos;
    public Vec3 prevPos;
    public Vec3 prevPrevPos;
    public boolean onGround;
    public boolean sneaking;
    public float prevRotationYawHead;

    public EntityMotionSnapshot(EntityLivingBase entity, BoundedHistoryList<Vec3> positionHistory) {
        if (positionHistory != null && positionHistory.size() > 0) {
            this.currentPos = positionHistory.getFromEnd(0);
            this.prevPos = positionHistory.getFromEnd(1);
            this.prevPrevPos = positionHistory.getFromEnd(2);
        } else {
            Vec3 fallback = McGeometryHelper.getInterpolatedPos(entity, 1.0F);
            this.currentPos = fallback;
            this.prevPos = new Vec3(entity.prevPosX, entity.prevPosY, entity.prevPosZ);
            this.prevPrevPos = this.prevPos;
        }
        this.onGround = entity.onGround;
        this.sneaking = entity.isSneaking();
        this.prevRotationYawHead = entity.prevRotationYawHead;
    }
}
