package myau.util.rotation.augustus.math;

import java.util.Arrays;

public class CtrvKalmanFilter {
    private final double[][] measurementNoise;
    private final double[][] processNoise;
    private double[][] covariance;
    private double[] state;

    public CtrvKalmanFilter() {
        this.state = new double[5];
        this.covariance = DoubleMatrixMath.diagonal(5, 1.0);
        this.processNoise = new double[5][5];
        this.processNoise[0][0] = 0.0;
        this.processNoise[1][1] = 0.0;
        this.processNoise[2][2] = 0.8;
        this.processNoise[3][3] = 0.3;
        this.processNoise[4][4] = 0.2;
        this.measurementNoise = new double[][]{{1.0, 0.0}, {0.0, 1.0}};
    }

    public void setState(double[] state) {
        this.state = Arrays.copyOf(state, 5);
    }

    public double[] getState() {
        return this.state;
    }

    public double getYawRate() {
        return this.state[4];
    }

    public double[] predict(double dt) {
        double px = this.state[0];
        double py = this.state[1];
        double v = this.state[2];
        double yaw = this.state[3];
        double yawRate = this.state[4];
        double eps = 0.001;
        double nextPx;
        double nextPy;
        if (Math.abs(yawRate) > eps) {
            nextPx = px + v / yawRate * (Math.sin(yaw + yawRate * dt) - Math.sin(yaw));
            nextPy = py - v / yawRate * (Math.cos(yaw + yawRate * dt) - Math.cos(yaw));
        } else {
            nextPx = px + v * dt * Math.cos(yaw);
            nextPy = py + v * dt * Math.sin(yaw);
        }
        double nextYaw = yaw + yawRate * dt;
        double[] nextState = new double[]{nextPx, nextPy, v, nextYaw, yawRate};

        double[][] f = new double[5][5];
        if (Math.abs(yawRate) > eps) {
            f[0][0] = 1.0;
            f[0][2] = 1.0 / yawRate * (Math.sin(yaw + yawRate * dt) - Math.sin(yaw));
            f[0][3] = v / yawRate * (Math.cos(yaw + yawRate * dt) - Math.cos(yaw));
            f[0][4] = -v / (yawRate * yawRate) * (Math.sin(yaw + yawRate * dt) - Math.sin(yaw))
                + v / yawRate * dt * Math.cos(yaw + yawRate * dt);
            f[1][1] = 1.0;
            f[1][2] = -(1.0 / yawRate) * (Math.cos(yaw + yawRate * dt) - Math.cos(yaw));
            f[1][3] = v / yawRate * (Math.sin(yaw + yawRate * dt) - Math.sin(yaw));
            f[1][4] = v / (yawRate * yawRate) * (Math.cos(yaw + yawRate * dt) - Math.cos(yaw))
                + v / yawRate * dt * Math.sin(yaw + yawRate * dt);
        } else {
            f[0][0] = 1.0;
            f[0][2] = dt * Math.cos(yaw);
            f[0][3] = -v * dt * Math.sin(yaw);
            f[1][1] = 1.0;
            f[1][2] = dt * Math.sin(yaw);
            f[1][3] = v * dt * Math.cos(yaw);
        }
        f[2][2] = 1.0;
        f[3][3] = 1.0;
        f[3][4] = dt;
        f[4][4] = 1.0;

        this.state = nextState;
        double[][] ft = DoubleMatrixMath.transpose(f);
        this.covariance = DoubleMatrixMath.add(
            DoubleMatrixMath.multiply(f, DoubleMatrixMath.multiply(this.covariance, ft)),
            this.processNoise
        );
        return new double[]{this.state[0], this.state[1]};
    }

    public void update(double[] measurement) {
        double[][] h = new double[][]{{1.0, 0.0, 0.0, 0.0, 0.0}, {0.0, 1.0, 0.0, 0.0, 0.0}};
        double[] innovation = DoubleMatrixMath.subtractVectors(measurement, new double[]{this.state[0], this.state[1]});
        double[][] ht = DoubleMatrixMath.transpose(h);
        double[][] s = DoubleMatrixMath.add(
            DoubleMatrixMath.multiply(h, DoubleMatrixMath.multiply(this.covariance, ht)),
            this.measurementNoise
        );
        double[][] k = DoubleMatrixMath.multiply(this.covariance, DoubleMatrixMath.multiply(ht, DoubleMatrixMath.invert2x2(s)));
        this.state = DoubleMatrixMath.addVectors(this.state, DoubleMatrixMath.multiplyMatrixVector(k, innovation));
        this.covariance = DoubleMatrixMath.multiply(
            DoubleMatrixMath.subtract(DoubleMatrixMath.diagonal(5, 1.0), DoubleMatrixMath.multiply(k, h)),
            this.covariance
        );
    }
}
