package myau.util.rotation.augustus.simulation;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.Vec3;

public final class AugustusEntityTracker {
    public static final int HISTORY_CAPACITY = 23;

    public static final class EntityTrackData {
        public final BoundedHistoryList<Vec3> positionHistory = new BoundedHistoryList<>(HISTORY_CAPACITY);
        public final BoundedHistoryList<EntityMotionSnapshot> motionSnapshotHistory = new BoundedHistoryList<>(HISTORY_CAPACITY);
        public final BoundedHistoryList<PlayerTickSnapshot> playerTickSnapshots = new BoundedHistoryList<>(HISTORY_CAPACITY);

        public int realServerPosX;
        public int realServerPosY;
        public int realServerPosZ;
        public double realPosX = Double.MAX_VALUE;
        public double realPosY = Double.MAX_VALUE;
        public double realPosZ = Double.MAX_VALUE;
        public double predictedPosX = Double.MAX_VALUE;
        public double predictedPosY = Double.MAX_VALUE;
        public double predictedPosZ = Double.MAX_VALUE;
        public double trackedPosX = Double.MAX_VALUE;
        public double trackedPosY = Double.MAX_VALUE;
        public double trackedPosZ = Double.MAX_VALUE;
        public int realPosRotationIncrements = 0;
        public Vec3 interpolatedServerPos;
        public Vec3 prevInterpolatedServerPos;
        public Vec3 rawServerPos;
        public Vec3 prevRawServerPos;
        public int lastSnapshotTick = Integer.MIN_VALUE;

        public void initServerPos(int sx, int sy, int sz) {
            this.realServerPosX = sx;
            this.realServerPosY = sy;
            this.realServerPosZ = sz;
            double x = (double) sx / 32.0;
            double y = (double) sy / 32.0;
            double z = (double) sz / 32.0;
            this.realPosX = this.predictedPosX = this.trackedPosX = x;
            this.realPosY = this.predictedPosY = this.trackedPosY = y;
            this.realPosZ = this.predictedPosZ = this.trackedPosZ = z;
            this.interpolatedServerPos = this.prevInterpolatedServerPos = this.rawServerPos = this.prevRawServerPos = new Vec3(x, y, z);
        }

        public void pushServerPos(int sx, int sy, int sz) {
            if (this.realPosX == Double.MAX_VALUE) {
                this.initServerPos(sx, sy, sz);
                return;
            }
            this.realServerPosX = sx;
            this.realServerPosY = sy;
            this.realServerPosZ = sz;
            this.trackedPosX = this.predictedPosX;
            this.trackedPosY = this.predictedPosY;
            this.trackedPosZ = this.predictedPosZ;
            this.predictedPosX = this.realPosX;
            this.predictedPosY = this.realPosY;
            this.predictedPosZ = this.realPosZ;
            this.realPosX = (double) sx / 32.0;
            this.realPosY = (double) sy / 32.0;
            this.realPosZ = (double) sz / 32.0;
            this.prevRawServerPos = this.rawServerPos;
            this.rawServerPos = new Vec3(this.realPosX, this.realPosY, this.realPosZ);
            if (this.interpolatedServerPos == null) {
                this.interpolatedServerPos = this.rawServerPos;
                this.prevInterpolatedServerPos = this.rawServerPos;
            }
            this.realPosRotationIncrements = 3;
        }

        public void tickServerInterpolation() {
            if (this.realPosRotationIncrements > 0 && this.interpolatedServerPos != null) {
                this.prevInterpolatedServerPos = this.interpolatedServerPos;
                double x = this.interpolatedServerPos.xCoord + (this.realPosX - this.interpolatedServerPos.xCoord) / (double) this.realPosRotationIncrements;
                double y = this.interpolatedServerPos.yCoord + (this.realPosY - this.interpolatedServerPos.yCoord) / (double) this.realPosRotationIncrements;
                double z = this.interpolatedServerPos.zCoord + (this.realPosZ - this.interpolatedServerPos.zCoord) / (double) this.realPosRotationIncrements;
                this.interpolatedServerPos = new Vec3(x, y, z);
                this.realPosRotationIncrements--;
            }
        }
    }

    private static final Map<Entity, EntityTrackData> TRACK_MAP = Collections.synchronizedMap(new WeakHashMap<>());

    private static float lastReportedYaw = 0.0F;
    private static float lastReportedPitch = 0.0F;
    private static float prevReportedYaw = 0.0F;
    private static float prevReportedPitch = 0.0F;

    private static int framesSinceLastTick = 0;
    private static int framesPerTick = 1;
    private static int ticksThisFrame = 0;
    private static boolean ranMultipleTicks = false;
    private static GuiScreen previousScreen = null;
    private static int ticksWithoutScreen = 0;

    private AugustusEntityTracker() {
    }

    public static EntityTrackData getOrCreate(Entity entity) {
        if (entity == null) {
            return null;
        }
        synchronized (TRACK_MAP) {
            EntityTrackData data = TRACK_MAP.get(entity);
            if (data == null) {
                data = new EntityTrackData();
                if (entity.serverPosX != 0 || entity.serverPosY != 0 || entity.serverPosZ != 0) {
                    data.initServerPos(entity.serverPosX, entity.serverPosY, entity.serverPosZ);
                } else {
                    data.initServerPos(
                        (int) Math.round(entity.posX * 32.0),
                        (int) Math.round(entity.posY * 32.0),
                        (int) Math.round(entity.posZ * 32.0)
                    );
                }
                TRACK_MAP.put(entity, data);
            }
            return data;
        }
    }

    public static void recordPosition(Entity entity, double x, double y, double z) {
        if (entity == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !mc.isCallingFromMinecraftThread()) {
            return;
        }
        EntityTrackData data = getOrCreate(entity);
        data.positionHistory.add(new Vec3(x, y, z));
    }

    public static void recordLivingMotionSnapshot(EntityLivingBase entity) {
        if (entity == null || entity.ticksExisted <= 5) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !mc.isCallingFromMinecraftThread()) {
            return;
        }
        EntityTrackData data = getOrCreate(entity);
        if (data.lastSnapshotTick == entity.ticksExisted) {
            return;
        }
        data.lastSnapshotTick = entity.ticksExisted;
        data.tickServerInterpolation();
        data.motionSnapshotHistory.add(new EntityMotionSnapshot(entity, data.positionHistory));
    }

    public static void recordPlayerTickSnapshot(EntityPlayerSP player) {
        if (player == null) {
            return;
        }
        EntityTrackData data = getOrCreate(player);
        data.playerTickSnapshots.add(new PlayerTickSnapshot(player));
    }

    public static void onEntitySpawnPacket(Entity entity, int serverX, int serverY, int serverZ) {
        if (entity instanceof EntityLivingBase) {
            EntityTrackData data = getOrCreate(entity);
            data.initServerPos(serverX, serverY, serverZ);
        }
    }

    public static void onEntityRelativeMovePacket(Entity entity, int dx, int dy, int dz) {
        if (entity instanceof EntityLivingBase) {
            EntityTrackData data = getOrCreate(entity);
            data.pushServerPos(data.realServerPosX + dx, data.realServerPosY + dy, data.realServerPosZ + dz);
        }
    }

    public static void onEntityTeleportPacket(Entity entity, int serverX, int serverY, int serverZ) {
        if (entity instanceof EntityLivingBase) {
            EntityTrackData data = getOrCreate(entity);
            data.pushServerPos(serverX, serverY, serverZ);
        }
    }

    public static void recordReportedRotation(float yaw, float pitch) {
        prevReportedYaw = lastReportedYaw;
        prevReportedPitch = lastReportedPitch;
        lastReportedYaw = yaw;
        lastReportedPitch = pitch;
    }

    public static void syncReportedRotation(float yaw, float pitch) {
        lastReportedYaw = prevReportedYaw = yaw;
        lastReportedPitch = prevReportedPitch = pitch;
    }

    public static float getLastReportedYaw() {
        return lastReportedYaw;
    }

    public static float getLastReportedPitch() {
        return lastReportedPitch;
    }

    public static float getPrevReportedYaw() {
        return prevReportedYaw;
    }

    public static float getPrevReportedPitch() {
        return prevReportedPitch;
    }

    public static void onRenderFrameEnd() {
        framesSinceLastTick++;
        if (ticksThisFrame > 0) {
            framesPerTick = Math.max(1, framesSinceLastTick);
            framesSinceLastTick = 0;
            ranMultipleTicks = ticksThisFrame > 1;
            ticksThisFrame = 0;
        }
    }

    public static void onPreClientTick() {
        ticksThisFrame++;
    }

    public static void onPostClientTick(Minecraft mc) {
        if (mc.theWorld != null) {
            for (Entity entity : mc.theWorld.loadedEntityList) {
                if (entity instanceof EntityLivingBase) {
                    recordLivingMotionSnapshot((EntityLivingBase) entity);
                }
            }
        }
        if (mc.currentScreen == null) {
            ticksWithoutScreen++;
        } else {
            ticksWithoutScreen = 0;
        }
        previousScreen = mc.currentScreen;
    }

    public static int getFramesPerTick() {
        return Math.max(1, framesPerTick);
    }

    public static boolean isRanMultipleTicks() {
        return ranMultipleTicks;
    }

    public static int getTicksWithoutScreen() {
        return ticksWithoutScreen;
    }

    public static GuiScreen getPreviousScreen() {
        return previousScreen;
    }

    public static boolean isNotInGui(Minecraft mc) {
        return mc.currentScreen == null && previousScreen == null;
    }

    public static void clearWorld() {
        synchronized (TRACK_MAP) {
            TRACK_MAP.clear();
        }
    }
}
