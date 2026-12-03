package myau.util.rotation.augustus;

import net.minecraft.util.MathHelper;

public class AnglePredictionSample {
    public double angularSlope;
    public double angularIntercept;
    public double baseAngle;
    public int predictionTicks;
    public double predictedAngle;

    public AnglePredictionSample(double angularSlope, double angularIntercept, double predictedAngle, double baseAngle, int predictionTicks) {
        this.angularSlope = angularSlope;
        this.angularIntercept = angularIntercept;
        this.predictedAngle = MathHelper.wrapAngleTo180_double(predictedAngle);
        this.baseAngle = baseAngle;
        this.predictionTicks = predictionTicks;
    }
}
