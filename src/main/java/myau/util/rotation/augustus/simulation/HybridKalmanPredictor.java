package myau.util.rotation.augustus.simulation;

import myau.util.rotation.augustus.math.CtrvKalmanFilter;
import myau.util.rotation.augustus.math.KalmanFilter2D;
import myau.util.rotation.augustus.math.Vec2d;
import net.minecraft.util.Vec3;

public class HybridKalmanPredictor {
    private static final double DELTA_TIME = 0.05;
    private static final double SIGMOID_SLOPE = 8.2;
    private static final double YAW_RATE_THRESHOLD = 2.4;

    private final KalmanFilter2D linearKalmanFilter = new KalmanFilter2D();
    private final CtrvKalmanFilter ctrvKalmanFilter = new CtrvKalmanFilter();

    public void initVertical(Vec3 start, Vec3 end, double dt) {
        this.initState(start.yCoord, 0.0, end.yCoord, 0.0, dt);
    }

    public void initHorizontal(Vec3 start, Vec3 end, double dt) {
        this.initState(start.xCoord, start.zCoord, end.xCoord, end.zCoord, dt);
    }

    public void init2D(Vec2d start, Vec2d end, double dt) {
        this.initState(start.x, start.y, end.x, end.y, dt);
    }

    public void initState(double x0, double y0, double x1, double y1, double dt) {
        double safeDt = dt <= 0.0 ? DELTA_TIME : dt;
        double vx = (x1 - x0) / safeDt;
        double vy = (y1 - y0) / safeDt;
        this.linearKalmanFilter.setState(new double[]{x0, vx, 0.0, y0, vy, 0.0});
        double speed = Math.sqrt(vx * vx + vy * vy);
        double heading = Math.atan2(vy, vx);
        this.ctrvKalmanFilter.setState(new double[]{x0, y0, speed, heading, 0.0});
    }

    public void updateMeasurement(double x, double y) {
        double[] measurement = new double[]{x, y};
        this.linearKalmanFilter.update(measurement);
        this.ctrvKalmanFilter.update(measurement);
    }

    public double[] predictNextPosition() {
        double[] linear = this.linearKalmanFilter.predict(DELTA_TIME);
        double[] ctrv = this.ctrvKalmanFilter.predict(DELTA_TIME);
        double yawRate = Math.abs(this.ctrvKalmanFilter.getYawRate());
        double weight = 1.0 / (1.0 + Math.exp(-SIGMOID_SLOPE * (yawRate - YAW_RATE_THRESHOLD)));
        return new double[]{
            (1.0 - weight) * linear[0] + weight * ctrv[0],
            (1.0 - weight) * linear[1] + weight * ctrv[1]
        };
    }
}
