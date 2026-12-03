package myau.util.rotation.augustus;

import com.google.common.base.Predicate;
import com.google.common.base.Predicates;
import java.util.List;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EntitySelectors;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public final class RayTraceUtil {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final Predicate<Entity> COLLIDABLE = entity -> entity != null && entity.canBeCollidedWith();

    private RayTraceUtil() {
    }

    public static MovingObjectPosition rayTraceEntity(float partialTicks, Rotation rotation, double range, double expand) {
        return rayTrace(partialTicks, rotation.yaw, rotation.pitch, range, 4.5, expand);
    }

    public static MovingObjectPosition rayTraceEntity(float partialTicks, float yaw, float pitch, double range, double expand) {
        return rayTrace(partialTicks, yaw, pitch, range, 4.5, expand);
    }

    public static MovingObjectPosition rayTraceDefaultReach(float partialTicks, float yaw, float pitch) {
        return rayTrace(partialTicks, yaw, pitch, 3.0, (double) mc.playerController.getBlockReachDistance(), 0.0);
    }

    public static MovingObjectPosition rayTrace(float partialTicks, Rotation rotation, double range, double blockRange, double expand) {
        return rayTrace(partialTicks, rotation.yaw, rotation.pitch, range, blockRange, expand);
    }

    public static MovingObjectPosition rayTrace(float partialTicks, float yaw, float pitch, double range, double blockRange, double expand) {
        return rayTrace(partialTicks, yaw, pitch, range, blockRange, expand, false);
    }

    public static MovingObjectPosition rayTrace(
        float partialTicks,
        float yaw,
        float pitch,
        double range,
        double blockRange,
        double expand,
        boolean ignoreBlocks
    ) {
        return rayTraceCustom(
            partialTicks,
            yaw,
            pitch,
            range,
            blockRange,
            expand,
            ignoreBlocks,
            mc.thePlayer.posX,
            mc.thePlayer.posY,
            mc.thePlayer.posZ,
            null,
            null
        );
    }

    public static MovingObjectPosition rayTraceCustom(
        float partialTicks,
        float yaw,
        float pitch,
        double entityRange,
        double blockRange,
        double expand,
        boolean ignoreBlocks,
        double originX,
        double originY,
        double originZ,
        AxisAlignedBB customBox,
        EntityLivingBase customEntity
    ) {
        MovingObjectPosition hit = null;
        Entity renderViewEntity = mc.getRenderViewEntity();
        if (renderViewEntity != null && mc.theWorld != null) {
            double reach = Math.max(blockRange, entityRange);
            if (!ignoreBlocks) {
                hit = McGeometryHelper.rayTraceCustom(renderViewEntity, reach, partialTicks, yaw, pitch, originX, originY, originZ);
            }

            double blockDist = reach;
            double eyeX = partialTicks == 1.0F
                ? originX
                : renderViewEntity.prevPosX + (renderViewEntity.posX - renderViewEntity.prevPosX) * (double) partialTicks;
            double eyeY = partialTicks == 1.0F
                ? originY + (double) renderViewEntity.getEyeHeight()
                : renderViewEntity.prevPosY + (renderViewEntity.posY - renderViewEntity.prevPosY) * (double) partialTicks + (double) renderViewEntity.getEyeHeight();
            double eyeZ = partialTicks == 1.0F
                ? originZ
                : renderViewEntity.prevPosZ + (renderViewEntity.posZ - renderViewEntity.prevPosZ) * (double) partialTicks;

            boolean clampToEntityRange = false;
            if (mc.playerController.extendedReach()) {
                reach = 6.0;
                blockDist = 6.0;
            } else if (reach > 3.0) {
                clampToEntityRange = true;
            }

            if (hit != null) {
                blockDist = McGeometryHelper.distanceTo(hit.hitVec, eyeX, eyeY, eyeZ);
            }

            reach = Math.max(reach, entityRange);
            float effYaw = yaw;
            float effPitch = pitch;
            if (partialTicks != 1.0F && partialTicks != 2.0F) {
                effPitch = renderViewEntity.prevRotationPitch + (renderViewEntity.rotationPitch - renderViewEntity.prevRotationPitch) * partialTicks;
                effYaw = renderViewEntity.prevRotationYaw + (renderViewEntity.rotationYaw - renderViewEntity.prevRotationYaw) * partialTicks;
            }

            float cosYaw = MathHelper.cos(-effYaw * (float) (Math.PI / 180.0) - (float) Math.PI);
            float sinYaw = MathHelper.sin(-effYaw * (float) (Math.PI / 180.0) - (float) Math.PI);
            float cosPitch = -MathHelper.cos(-effPitch * (float) (Math.PI / 180.0));
            float sinPitch = MathHelper.sin(-effPitch * (float) (Math.PI / 180.0));
            double lookX = (double) (sinYaw * cosPitch);
            double lookY = (double) sinPitch;
            double lookZ = (double) (cosYaw * cosPitch);
            double endX = eyeX + lookX * reach;
            double endY = eyeY + lookY * reach;
            double endZ = eyeZ + lookZ * reach;

            Entity pointed = null;
            Vec3 hitVec = null;
            List<Entity> entities = mc.theWorld.getEntitiesInAABBexcluding(
                renderViewEntity,
                renderViewEntity.getEntityBoundingBox().addCoord(lookX * reach, lookY * reach, lookZ * reach).expand(1.0, 1.0, 1.0),
                Predicates.and(EntitySelectors.NOT_SPECTATING, COLLIDABLE)
            );
            if (customEntity != null && !entities.contains(customEntity)) {
                entities.add(customEntity);
            }

            double closestDist = blockDist;
            for (int i = 0; i < entities.size(); i++) {
                Entity candidate = entities.get(i);
                AxisAlignedBB box;
                if (candidate == customEntity && customBox != null) {
                    box = customBox;
                } else {
                    float border = (float) ((double) candidate.getCollisionBorderSize() + expand);
                    box = candidate.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
                }

                MovingObjectPosition intercept = McGeometryHelper.calculateInterceptFast(box, eyeX, eyeY, eyeZ, endX, endY, endZ);
                if (McGeometryHelper.isVecInside(box, eyeX, eyeY, eyeZ)) {
                    if (closestDist >= 0.0) {
                        pointed = candidate;
                        hitVec = intercept == null ? new Vec3(eyeX, eyeY, eyeZ) : intercept.hitVec;
                        closestDist = 0.0;
                    }
                } else if (intercept != null) {
                    double dist = McGeometryHelper.distanceTo(intercept.hitVec, eyeX, eyeY, eyeZ);
                    if (dist < closestDist || closestDist == 0.0) {
                        if (candidate != renderViewEntity.ridingEntity) {
                            pointed = candidate;
                            hitVec = intercept.hitVec;
                            closestDist = dist;
                        } else if (closestDist == 0.0) {
                            pointed = candidate;
                            hitVec = intercept.hitVec;
                        }
                    }
                }
            }

            if (pointed != null && clampToEntityRange && McGeometryHelper.distanceTo(hitVec, eyeX, eyeY, eyeZ) > entityRange) {
                pointed = null;
                hit = new MovingObjectPosition(MovingObjectPosition.MovingObjectType.MISS, hitVec, null, new BlockPos(hitVec));
            }

            if (pointed != null && (closestDist < blockDist || hit == null)) {
                hit = new MovingObjectPosition(pointed, hitVec);
            }
        }
        return hit;
    }

    public static MovingObjectPosition rayTraceSingleBox(
        float yaw,
        float pitch,
        double range,
        double originX,
        double originY,
        double originZ,
        AxisAlignedBB box,
        EntityLivingBase entity
    ) {
        MovingObjectPosition hit = null;
        Entity renderViewEntity = mc.getRenderViewEntity();
        if (renderViewEntity != null && mc.theWorld != null) {
            double reach = Math.max(6.0, range);
            double blockDist = reach;
            double eyeY = originY + (double) renderViewEntity.getEyeHeight();
            boolean clampRange = false;
            if (mc.playerController.extendedReach()) {
                reach = 6.0;
                blockDist = 6.0;
            } else if (reach > 3.0) {
                clampRange = true;
            }
            reach = Math.max(reach, range);

            float cosYaw = MathHelper.cos(-yaw * (float) (Math.PI / 180.0) - (float) Math.PI);
            float sinYaw = MathHelper.sin(-yaw * (float) (Math.PI / 180.0) - (float) Math.PI);
            float cosPitch = -MathHelper.cos(-pitch * (float) (Math.PI / 180.0));
            float sinPitch = MathHelper.sin(-pitch * (float) (Math.PI / 180.0));
            double endX = originX + (double) (sinYaw * cosPitch) * reach;
            double endY = eyeY + (double) sinPitch * reach;
            double endZ = originZ + (double) (cosYaw * cosPitch) * reach;

            EntityLivingBase pointed = null;
            Vec3 hitVec = null;
            MovingObjectPosition intercept = McGeometryHelper.calculateInterceptFast(box, originX, eyeY, originZ, endX, endY, endZ);
            if (McGeometryHelper.isVecInside(box, originX, eyeY, originZ)) {
                if (blockDist >= 0.0) {
                    pointed = entity;
                    hitVec = intercept == null ? new Vec3(originX, eyeY, originZ) : intercept.hitVec;
                }
            } else if (intercept != null) {
                if (McGeometryHelper.distanceTo(intercept.hitVec, originX, eyeY, originZ) < blockDist || blockDist == 0.0) {
                    if (entity != renderViewEntity.ridingEntity || blockDist == 0.0) {
                        pointed = entity;
                        hitVec = intercept.hitVec;
                    }
                }
            }

            if (pointed != null && clampRange && McGeometryHelper.distanceTo(hitVec, originX, eyeY, originZ) > range) {
                pointed = null;
                hit = new MovingObjectPosition(MovingObjectPosition.MovingObjectType.MISS, hitVec, null, new BlockPos(hitVec));
            }

            if (pointed != null) {
                hit = new MovingObjectPosition(pointed, hitVec);
            }
        }
        return hit == null ? new MovingObjectPosition(MovingObjectPosition.MovingObjectType.MISS, McGeometryHelper.ZERO_VEC, EnumFacing.NORTH, null) : hit;
    }
}
