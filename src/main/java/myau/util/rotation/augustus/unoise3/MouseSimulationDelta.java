package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.math.Vec2d;

public class MouseSimulationDelta {
    public Vec2d baseDelta;
    public Vec2d noisyDelta;
    public boolean reachedGoal = false;

    public MouseSimulationDelta(Vec2d noisyDelta, Vec2d baseDelta) {
        this.noisyDelta = noisyDelta;
        this.baseDelta = baseDelta;
    }

    public MouseSimulationDelta(Vec2d noisyDelta, Vec2d baseDelta, boolean reachedGoal) {
        this.noisyDelta = noisyDelta;
        this.baseDelta = baseDelta;
        this.reachedGoal = reachedGoal;
    }
}
