package myau.util.rotation.augustus.simulation;

import java.util.ArrayList;
import net.minecraft.util.Vec3;

public interface PositionHistoryProvider {
    Vec3 getPlayerPositionAtTick(int reactionTick, int currentTick, int targetTick);

    ArrayList<Vec3> getPlayerTrajectory(int currentTick);

    Vec3 getTargetPositionAtTick(int reactionTick, int targetTick);

    ArrayList<Vec3> getTargetTrajectory(int currentTick);
}
