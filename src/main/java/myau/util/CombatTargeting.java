package myau.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import myau.module.modules.AntiBot;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.monster.EntitySlime;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntitySquid;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class CombatTargeting {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public enum SortMode {
        DISTANCE,
        HEALTH,
        HURT_TIME,
        CROSSHAIR
    }

    private static double distanceSqFromEyeToClosestOnAABB(Entity entity) {
        if (entity == null || mc.thePlayer == null) {
            return Double.MAX_VALUE;
        }
        Vec3 eye = mc.thePlayer.getPositionEyes(1.0F);
        float borderSize = entity.getCollisionBorderSize();
        AxisAlignedBB bb = entity.getEntityBoundingBox().expand(borderSize, borderSize, borderSize);
        double closestX = Math.max(bb.minX, Math.min(bb.maxX, eye.xCoord));
        double closestY = Math.max(bb.minY, Math.min(bb.maxY, eye.yCoord));
        double closestZ = Math.max(bb.minZ, Math.min(bb.maxZ, eye.zCoord));
        double dx = eye.xCoord - closestX;
        double dy = eye.yCoord - closestY;
        double dz = eye.zCoord - closestZ;
        return dx * dx + dy * dy + dz * dz;
    }

    public static List<EntityLivingBase> getTargets(
            boolean targetPlayers,
            boolean targetMobs,
            boolean targetAnimals,
            boolean targetInvis,
            boolean ignoreTeammates,
            boolean ignoreFriends,
            double range,
            SortMode sortMode) {
        if (mc.thePlayer == null || mc.theWorld == null) return new ArrayList<>();

        List<EntityLivingBase> targets =
                mc.theWorld.loadedEntityList.stream()
                        .filter(entity -> entity instanceof EntityLivingBase)
                        .map(entity -> (EntityLivingBase) entity)
                        .filter(
                                entity ->
                                        isValidTarget(
                                                entity,
                                                targetPlayers,
                                                targetMobs,
                                                targetAnimals,
                                                targetInvis,
                                                ignoreTeammates,
                                                ignoreFriends,
                                                range))
                        .collect(Collectors.toList());

        switch (sortMode) {
            case DISTANCE:
                targets.sort(Comparator.comparingDouble(CombatTargeting::distanceSqFromEyeToClosestOnAABB));
                break;
            case HEALTH:
                targets.sort(Comparator.comparingDouble(EntityLivingBase::getHealth));
                break;
            case HURT_TIME:
                targets.sort(Comparator.comparingInt(entity -> entity.hurtTime));
                break;
            case CROSSHAIR:
                targets.sort(Comparator.comparingDouble(RotationUtil::angleToEntity));
                break;
        }

        return targets;
    }

    public static boolean isValidTarget(
            EntityLivingBase entity,
            boolean targetPlayers,
            boolean targetMobs,
            boolean targetAnimals,
            boolean targetInvis,
            boolean ignoreTeammates,
            boolean ignoreFriends,
            double range) {
        if (entity == null
                || entity == mc.thePlayer
                || entity.isDead
                || entity.getHealth() <= 0
                || entity instanceof EntityArmorStand) {
            return false;
        }

        if (AntiBot.isBot(entity)) {
            return false;
        }

        if (distanceSqFromEyeToClosestOnAABB(entity) > range * range) {
            return false;
        }

        if (entity.isInvisible() && !targetInvis) {
            return false;
        }

        if (entity instanceof EntityPlayer) {
            if (!targetPlayers) return false;
            EntityPlayer player = (EntityPlayer) entity;
            if (ignoreTeammates && TeamUtil.isSameTeam(player)) return false;
            if (ignoreFriends && TeamUtil.isFriend(player)) return false;
            return true;
        }

        if (entity instanceof EntityMob || entity instanceof EntitySlime) {
            return targetMobs;
        }

        if (entity instanceof EntityAnimal
                || entity instanceof EntitySquid
                || entity instanceof EntityVillager) {
            return targetAnimals;
        }

        return false;
    }

    public static EntityLivingBase getTarget(
            boolean targetPlayers,
            boolean targetMobs,
            boolean targetAnimals,
            boolean targetInvis,
            boolean ignoreTeammates,
            boolean ignoreFriends,
            double range,
            SortMode sortMode) {
        List<EntityLivingBase> targets =
                getTargets(
                        targetPlayers,
                        targetMobs,
                        targetAnimals,
                        targetInvis,
                        ignoreTeammates,
                        ignoreFriends,
                        range,
                        sortMode);
        return targets.isEmpty() ? null : targets.get(0);
    }

    public static EntityPlayer findTarget(double maxDistanceSq) {
        return findTarget(maxDistanceSq, true);
    }

    public static EntityPlayer findTarget(double maxDistanceSq, boolean ignoreTeammates) {
        EntityPlayer mouseOverTarget = getMouseOverTarget(maxDistanceSq, ignoreTeammates);
        if (mouseOverTarget != null) {
            return mouseOverTarget;
        }

        return findClosestTarget(maxDistanceSq, ignoreTeammates);
    }

    public static EntityPlayer findClosestTarget(double maxDistanceSq) {
        return findClosestTarget(maxDistanceSq, true);
    }

    public static EntityPlayer findClosestTarget(double maxDistanceSq, boolean ignoreTeammates) {
        if (mc == null || mc.theWorld == null) {
            return null;
        }

        EntityPlayer closest = null;
        double closestDistanceSq = Double.MAX_VALUE;

        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (!isValidPlayer(player, maxDistanceSq, ignoreTeammates)) {
                continue;
            }

            double distanceSq = distanceSqFromEyeToClosestOnAABB(player);
            if (distanceSq < closestDistanceSq) {
                closestDistanceSq = distanceSq;
                closest = player;
            }
        }

        return closest;
    }

    public static EntityPlayer getMouseOverTarget(double maxDistanceSq) {
        return getMouseOverTarget(maxDistanceSq, true);
    }

    public static EntityPlayer getMouseOverTarget(double maxDistanceSq, boolean ignoreTeammates) {
        if (mc == null || mc.objectMouseOver == null) {
            return null;
        }

        MovingObjectPosition objectMouseOver = mc.objectMouseOver;
        return asValidPlayer(objectMouseOver.entityHit, maxDistanceSq, ignoreTeammates);
    }

    public static EntityPlayer asValidPlayer(Entity entity, double maxDistanceSq) {
        return asValidPlayer(entity, maxDistanceSq, true);
    }

    public static EntityPlayer asValidPlayer(Entity entity, double maxDistanceSq, boolean ignoreTeammates) {
        if (!(entity instanceof EntityPlayer)) {
            return null;
        }

        EntityPlayer player = (EntityPlayer) entity;
        return isValidPlayer(player, maxDistanceSq, ignoreTeammates) ? player : null;
    }

    public static boolean isValidPlayer(EntityPlayer player, double maxDistanceSq) {
        return isValidPlayer(player, maxDistanceSq, true);
    }

    public static boolean isValidPlayer(EntityPlayer player, double maxDistanceSq, boolean ignoreTeammates) {
        return isTrackablePlayer(player, ignoreTeammates) && isWithinRange(player, maxDistanceSq);
    }

    public static boolean isTrackablePlayer(EntityPlayer player) {
        return isTrackablePlayer(player, true);
    }

    public static boolean isTrackablePlayer(EntityPlayer player, boolean ignoreTeammates) {
        if (player == null || player == mc.thePlayer || player.isDead || player.deathTime != 0) {
            return false;
        }

        if (TeamUtil.isFriend(player) || AntiBot.isBot(player)) {
            return false;
        }

        if (ignoreTeammates && TeamUtil.isSameTeam(player)) {
            return false;
        }

        return true;
    }

    public static boolean isWithinRange(EntityPlayer player, double maxDistanceSq) {
        if (player == null) {
            return false;
        }

        return distanceSqFromEyeToClosestOnAABB(player) <= maxDistanceSq;
    }
}
