package myau.util.rotation.augustus.simulation;

import java.util.ArrayList;
import java.util.List;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class TrajectoryPredictionUtil {
    private TrajectoryPredictionUtil() {
    }

    public static double estimateVerticalVelocity(EntityLivingBase entity, int upToIndex) {
        BoundedHistoryList<Vec3> positionHistory = AugustusEntityTracker.getOrCreate(entity).positionHistory;
        if (positionHistory.size() <= 1) {
            return 0.0;
        }
        int clampedEnd = MathHelper.clamp_int(upToIndex, 0, positionHistory.size() - 1);
        HybridKalmanPredictor predictor = new HybridKalmanPredictor();
        predictor.initVertical(positionHistory.get(0), positionHistory.get(clampedEnd), (double) Math.max(1, clampedEnd) / 20.0);

        double prevY = positionHistory.get(0).yCoord;
        for (int i = 0; i <= clampedEnd; i++) {
            Vec3 pos = positionHistory.get(i);
            if (pos.yCoord - prevY > 0.8) {
                return 0.0;
            }
            prevY = pos.yCoord;
        }

        double prevPredY = positionHistory.get(0).yCoord;
        double currPredY = 0.0;
        for (int i = 0; i <= clampedEnd; i++) {
            Vec3 pos = positionHistory.get(i);
            predictor.updateMeasurement(pos.yCoord, 0.0);
            prevPredY = currPredY;
            currPredY = predictor.predictNextPosition()[0];
        }
        return MathHelper.clamp_double(currPredY - prevPredY, -1.0, 1.0);
    }

    public static ArrayList<Vec3> predictPlayerPositions(
        EntityPlayerSP player,
        int baseTick,
        int inputKnowledgeTick,
        int inputOffset,
        int targetTick
    ) {
        BoundedHistoryList<PlayerTickSnapshot> history = AugustusEntityTracker.getOrCreate(player).playerTickSnapshots;
        if (history.size() == 0) {
            ArrayList<Vec3> single = new ArrayList<>();
            single.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
            return single;
        }
        int now = player.ticksExisted;
        if (baseTick > now) {
            baseTick = now;
        }
        if (now - targetTick > history.size() - 1) {
            ArrayList<Vec3> single = new ArrayList<>();
            single.add(history.get(0).position);
            return single;
        }
        if (baseTick >= targetTick) {
            ArrayList<Vec3> single = new ArrayList<>();
            single.add(history.getFromEnd(now - targetTick).position);
            return single;
        }
        int startAge = now - baseTick;
        int steps = targetTick - baseTick;
        if (history.size() <= startAge) {
            ArrayList<Vec3> single = new ArrayList<>();
            single.add(McGeometryHelper.getInterpolatedPos(player, 1.0F));
            return single;
        }

        ArrayList<PlayerTickSnapshot> inputSnapshots = new ArrayList<>();
        for (int tick = baseTick; tick <= inputKnowledgeTick; tick++) {
            int age = now - tick + inputOffset - 1;
            if (age >= 0 && age < history.size()) {
                inputSnapshots.add(history.getFromEnd(age));
            }
        }

        ArrayList<double[]> simPoints = AugustusPlayerSimulator.simulatePlayerSnapshotsHistory(
            player,
            inputSnapshots,
            history.getFromEnd(startAge),
            steps - 1,
            false
        );
        ArrayList<Vec3> out = new ArrayList<>(simPoints.size());
        for (double[] pt : simPoints) {
            out.add(new Vec3(pt[0], pt[1], pt[2]));
        }
        return out;
    }

    public static ArrayList<Vec3> predictTargetPositions(EntityPlayerSP player, EntityLivingBase entity, int baseTick, int targetTick) {
        return predictTargetPositions(player, entity, baseTick, targetTick, false);
    }

    public static ArrayList<Vec3> predictTargetPositions(
        EntityPlayerSP player,
        EntityLivingBase entity,
        int baseTick,
        int targetTick,
        boolean startFromServerPos
    ) {
        AugustusEntityTracker.EntityTrackData data = AugustusEntityTracker.getOrCreate(entity);
        BoundedHistoryList<Vec3> posHistory = data.positionHistory;
        BoundedHistoryList<EntityMotionSnapshot> snapHistory = data.motionSnapshotHistory;
        if (posHistory.size() == 0 || snapHistory.size() == 0) {
            ArrayList<Vec3> single = new ArrayList<>();
            single.add(McGeometryHelper.getInterpolatedPos(entity, 1.0F));
            return single;
        }
        int now = player.ticksExisted;
        if (baseTick > now) {
            baseTick = now;
        }
        if (now - targetTick > posHistory.size() - 1) {
            ArrayList<Vec3> single = new ArrayList<>();
            single.add(posHistory.get(0));
            return single;
        }
        if (baseTick < targetTick && baseTick >= 0) {
            int startAge = now - baseTick;
            int steps = targetTick - baseTick;
            int endIdx = MathHelper.clamp_int(posHistory.size() - startAge - 1, 0, posHistory.size() - 1);

            HybridKalmanPredictor predictor = new HybridKalmanPredictor();
            predictor.initHorizontal(posHistory.get(0), posHistory.get(endIdx), (double) Math.max(1, endIdx) / 20.0);
            double[] prevPred = new double[]{posHistory.get(0).xCoord, posHistory.get(0).zCoord};
            double[] currPred = new double[2];
            for (int i = 0; i <= endIdx; i++) {
                Vec3 pos = posHistory.get(i);
                predictor.updateMeasurement(pos.xCoord, pos.zCoord);
                prevPred = currPred;
                currPred = predictor.predictNextPosition();
            }
            double vx = currPred[0] - prevPred[0];
            double vz = currPred[1] - prevPred[1];
            double vy = estimateVerticalVelocity(entity, endIdx);

            EntityMotionSnapshot snapshot = startAge > snapHistory.size() - 1
                ? snapHistory.get(0)
                : snapHistory.getFromEnd(startAge);
            return EntityMovementPredictor.predictTrajectoryFromSnapshot(entity, snapshot, steps, vx, vy, vz, startFromServerPos);
        }
        ArrayList<Vec3> single = new ArrayList<>();
        single.add(posHistory.getFromEnd(now - targetTick));
        return single;
    }

    public static Vec3 getClampedPosition(List<Vec3> positions, int index) {
        if (index < 0) {
            return positions.get(0);
        }
        if (index >= positions.size()) {
            return positions.get(positions.size() - 1);
        }
        return positions.get(index);
    }
}
