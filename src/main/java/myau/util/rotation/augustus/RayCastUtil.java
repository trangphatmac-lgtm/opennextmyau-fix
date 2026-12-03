package myau.util.rotation.augustus;

import com.google.common.base.Predicate;
import com.google.common.base.Predicates;
import java.util.List;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EntitySelectors;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public final class RayCastUtil {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final Predicate<Entity> COLLIDABLE = entity -> entity != null && entity.canBeCollidedWith();

    private RayCastUtil() {
    }

    public static MovingObjectPosition rayCast(float partialTicks, Rotation rotation) {
        return rayCast(partialTicks, rotation.yaw, rotation.pitch);
    }

    public static MovingObjectPosition rayCast(float partialTicks, float yaw, float pitch) {
        return rayCastFromPosition(partialTicks, new Vec3(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ), yaw, pitch);
    }

    public static MovingObjectPosition rayCastFromPosition(float partialTicks, Vec3 pos, Rotation rotation) {
        return rayCastFromPosition(partialTicks, pos, rotation.yaw, rotation.pitch);
    }

    public static MovingObjectPosition rayCastFromPosition(float partialTicks, Vec3 pos, float yaw, float pitch) {
        MovingObjectPosition hit = null;
        Entity renderViewEntity = mc.getRenderViewEntity();
        if (renderViewEntity != null && mc.theWorld != null) {
            double blockReach = (double) mc.playerController.getBlockReachDistance();
            hit = McGeometryHelper.rayTraceCustom(renderViewEntity, blockReach, partialTicks, yaw, pitch, pos.xCoord, pos.yCoord, pos.zCoord);
            double blockDist = blockReach;
            Vec3 eyePos = pos.addVector(0.0, (double) renderViewEntity.getEyeHeight(), 0.0);
            boolean clampThree = false;
            if (mc.playerController.extendedReach()) {
                blockReach = 6.0;
                blockDist = 6.0;
            } else if (blockReach > 3.0) {
                clampThree = true;
            }

            if (hit != null) {
                blockDist = hit.hitVec.distanceTo(eyePos);
            }

            Vec3 look = McGeometryHelper.getLookCustom2(renderViewEntity, partialTicks, yaw, pitch);
            Vec3 end = eyePos.addVector(look.xCoord * blockReach, look.yCoord * blockReach, look.zCoord * blockReach);
            Entity pointed = null;
            Vec3 hitVec = null;
            List<Entity> entities = mc.theWorld.getEntitiesInAABBexcluding(
                renderViewEntity,
                renderViewEntity.getEntityBoundingBox()
                    .addCoord(look.xCoord * blockReach, look.yCoord * blockReach, look.zCoord * blockReach)
                    .expand(1.0, 1.0, 1.0),
                Predicates.and(EntitySelectors.NOT_SPECTATING, COLLIDABLE)
            );

            double closestDist = blockDist;
            for (Entity candidate : entities) {
                float border = candidate.getCollisionBorderSize();
                AxisAlignedBB box = candidate.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
                MovingObjectPosition intercept = box.calculateIntercept(eyePos, end);
                if (box.isVecInside(eyePos)) {
                    if (closestDist >= 0.0) {
                        pointed = candidate;
                        hitVec = intercept == null ? eyePos : intercept.hitVec;
                        closestDist = 0.0;
                    }
                } else if (intercept != null) {
                    double dist = eyePos.distanceTo(intercept.hitVec);
                    if (dist < closestDist || closestDist == 0.0) {
                        if (candidate == renderViewEntity.ridingEntity) {
                            if (closestDist == 0.0) {
                                pointed = candidate;
                                hitVec = intercept.hitVec;
                            }
                        } else {
                            pointed = candidate;
                            hitVec = intercept.hitVec;
                            closestDist = dist;
                        }
                    }
                }
            }

            if (pointed != null && clampThree && eyePos.distanceTo(hitVec) > 3.0) {
                pointed = null;
                hit = new MovingObjectPosition(MovingObjectPosition.MovingObjectType.MISS, hitVec, null, new BlockPos(hitVec));
            }

            if (pointed != null && (closestDist < blockDist || hit == null)) {
                hit = new MovingObjectPosition(pointed, hitVec);
            }
        }
        return hit;
    }
}
