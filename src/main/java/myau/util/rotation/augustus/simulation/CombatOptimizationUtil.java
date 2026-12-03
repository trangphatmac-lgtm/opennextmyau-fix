package myau.util.rotation.augustus.simulation;

import myau.mixin.IAccessorEntityLivingBase;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class CombatOptimizationUtil {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private CombatOptimizationUtil() {
    }

    public static Vec3 getPredictedEntityPosition(Entity entity) {
        if (entity instanceof EntityLivingBase) {
            IAccessorEntityLivingBase acc = (IAccessorEntityLivingBase) entity;
            int increments = acc.getNewPosRotationIncrements();
            if (increments > 0) {
                return new Vec3(
                    entity.posX + (acc.getNewPosX() - entity.posX) / (double) increments,
                    entity.posY + (acc.getNewPosY() - entity.posY) / (double) increments,
                    entity.posZ + (acc.getNewPosZ() - entity.posZ) / (double) increments
                );
            }
        }
        return McGeometryHelper.getInterpolatedPos(entity, 1.0F);
    }

    public static boolean shouldReduceSprintKnockback(Entity entity, float yaw) {
        Vec3 withAttack = AugustusPlayerSimulator.predictNextTickWithAttack(true, entity, yaw)
            .addVector(0.0, (double) mc.thePlayer.getEyeHeight(), 0.0);
        Vec3 withoutAttack = AugustusPlayerSimulator.predictNextTickWithAttack(false, entity, yaw)
            .addVector(0.0, (double) mc.thePlayer.getEyeHeight(), 0.0);
        float border = entity.getCollisionBorderSize();
        Vec3 targetPos = getPredictedEntityPosition(entity);
        AxisAlignedBB box = new AxisAlignedBB(
            targetPos.xCoord - 0.3,
            targetPos.yCoord,
            targetPos.zCoord - 0.3,
            targetPos.xCoord + 0.3,
            targetPos.yCoord + 1.8,
            targetPos.zCoord + 0.3
        ).expand((double) border, (double) border, (double) border);

        Vec3 clampedAttack = new Vec3(
            MathHelper.clamp_double(withAttack.xCoord, box.minX, box.maxX),
            MathHelper.clamp_double(withAttack.yCoord, box.minY, box.maxY),
            MathHelper.clamp_double(withAttack.zCoord, box.minZ, box.maxZ)
        );
        Vec3 clampedNoAttack = new Vec3(
            MathHelper.clamp_double(withoutAttack.xCoord, box.minX, box.maxX),
            MathHelper.clamp_double(withoutAttack.yCoord, box.minY, box.maxY),
            MathHelper.clamp_double(withoutAttack.zCoord, box.minZ, box.maxZ)
        );
        return withAttack.distanceTo(clampedAttack) >= withoutAttack.distanceTo(clampedNoAttack);
    }
}
