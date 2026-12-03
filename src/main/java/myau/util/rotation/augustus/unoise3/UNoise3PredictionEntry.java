package myau.util.rotation.augustus.unoise3;

import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public class UNoise3PredictionEntry {
    public boolean tooClose;
    public double angularAcceleration;
    public int tickSpan;
    public boolean filtered = false;
    public Vec3 predictedPlayerPos;
    public Vec3 predictedTargetPos;
    public double prevAngle;
    public double predictedAngle;
    public double angularVelocity;

    public UNoise3PredictionEntry(
        Vec3 predictedPlayerPos,
        Vec3 predictedTargetPos,
        double angularVelocity,
        double angularAcceleration,
        double predictedAngle,
        double prevAngle,
        int tickSpan
    ) {
        this.predictedPlayerPos = predictedPlayerPos;
        this.predictedTargetPos = predictedTargetPos;
        this.angularVelocity = angularVelocity;
        this.angularAcceleration = angularAcceleration;
        this.predictedAngle = MathHelper.wrapAngleTo180_double(predictedAngle);
        this.prevAngle = prevAngle;
        this.tickSpan = tickSpan;
    }
}
