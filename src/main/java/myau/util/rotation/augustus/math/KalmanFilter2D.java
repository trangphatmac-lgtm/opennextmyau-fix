package myau.util.rotation.augustus.math;

import java.util.Arrays;

public class KalmanFilter2D {
    private final double[][] processNoise;
    private final double[][] measurementNoise;
    private double[][] covariance;
    private double[] state;

    public KalmanFilter2D() {
        this.state = new double[6];
        this.covariance = DoubleMatrixMath.diagonal(6, 1.0);
        this.processNoise = new double[6][6];
        this.processNoise[0][0] = 0.2;
        this.processNoise[1][1] = 0.05;
        this.processNoise[2][2] = 0.01;
        this.processNoise[3][3] = 0.2;
        this.processNoise[4][4] = 0.05;
        this.processNoise[5][5] = 0.01;
        this.measurementNoise = new double[][]{{1.0, 0.0}, {0.0, 1.0}};
    }

    public void setState(double[] state) {
        this.state = Arrays.copyOf(state, 6);
    }

    public double[] getState() {
        return this.state;
    }

    public double[] predict(double dt) {
        double dt2 = dt * dt;
        double[][] block = new double[][]{{1.0, dt, 0.5 * dt2}, {0.0, 1.0, dt}, {0.0, 0.0, 1.0}};
        double[][] f = new double[6][6];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                f[i][j] = block[i][j];
                f[i + 3][j + 3] = block[i][j];
            }
        }
        this.state = DoubleMatrixMath.multiplyMatrixVector(f, this.state);
        double[][] ft = DoubleMatrixMath.transpose(f);
        this.covariance = DoubleMatrixMath.add(
            DoubleMatrixMath.multiply(f, DoubleMatrixMath.multiply(this.covariance, ft)),
            this.processNoise
        );
        return new double[]{this.state[0], this.state[3]};
    }

    public void update(double[] measurement) {
        double[][] h = new double[][]{{1.0, 0.0, 0.0, 0.0, 0.0, 0.0}, {0.0, 0.0, 0.0, 1.0, 0.0, 0.0}};
        double[] innovation = DoubleMatrixMath.subtractVectors(measurement, new double[]{this.state[0], this.state[3]});
        double[][] ht = DoubleMatrixMath.transpose(h);
        double[][] s = DoubleMatrixMath.add(
            DoubleMatrixMath.multiply(h, DoubleMatrixMath.multiply(this.covariance, ht)),
            this.measurementNoise
        );
        double[][] k = DoubleMatrixMath.multiply(this.covariance, DoubleMatrixMath.multiply(ht, DoubleMatrixMath.invert2x2(s)));
        this.state = DoubleMatrixMath.addVectors(this.state, DoubleMatrixMath.multiplyMatrixVector(k, innovation));
        this.covariance = DoubleMatrixMath.multiply(
            DoubleMatrixMath.subtract(DoubleMatrixMath.diagonal(6, 1.0), DoubleMatrixMath.multiply(k, h)),
            this.covariance
        );
    }
}
