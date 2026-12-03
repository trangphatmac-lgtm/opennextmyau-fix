package myau.util.rotation.augustus.unoise3;

public class EsoundAimAxisState {
    public int ticksSinceRetarget = 0;
    public int retargetIntervalTicks = 1003;
    public double targetAngle = 0.0;
    public int interpolationStep = 0;
    public double[] angleBounds = new double[2];
    public double startAngle = 0.0;
    public double normalizedAimOffset = 0.5;
    public boolean locked = false;
    public int interpolationDuration = 6;

    public void onTick() {
    }
}
