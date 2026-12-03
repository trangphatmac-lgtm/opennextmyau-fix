package myau.util.rotation.augustus.math;

public final class DoubleMatrixMath {
    private DoubleMatrixMath() {
    }

    public static double[] multiplyMatrixVector(double[][] matrix, double[] vec) {
        int rows = matrix.length;
        int cols = matrix[0].length;
        double[] out = new double[rows];
        for (int i = 0; i < rows; i++) {
            double sum = 0.0;
            for (int j = 0; j < cols; j++) {
                sum += matrix[i][j] * vec[j];
            }
            out[i] = sum;
        }
        return out;
    }

    public static double[][] multiply(double[][] a, double[][] b) {
        int rows = a.length;
        int inner = a[0].length;
        int cols = b[0].length;
        double[][] out = new double[rows][cols];
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                double sum = 0.0;
                for (int k = 0; k < inner; k++) {
                    sum += a[i][k] * b[k][j];
                }
                out[i][j] = sum;
            }
        }
        return out;
    }

    public static double[][] diagonal(int n, double value) {
        double[][] out = new double[n][n];
        for (int i = 0; i < n; i++) {
            out[i][i] = value;
        }
        return out;
    }

    public static double[][] transpose(double[][] matrix) {
        int rows = matrix.length;
        int cols = matrix[0].length;
        double[][] out = new double[cols][rows];
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                out[j][i] = matrix[i][j];
            }
        }
        return out;
    }

    public static double[][] add(double[][] a, double[][] b) {
        int rows = a.length;
        int cols = a[0].length;
        double[][] out = new double[rows][cols];
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                out[i][j] = a[i][j] + b[i][j];
            }
        }
        return out;
    }

    public static double[] addVectors(double[] a, double[] b) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] + b[i];
        }
        return out;
    }

    public static double[][] subtract(double[][] a, double[][] b) {
        int rows = a.length;
        int cols = a[0].length;
        double[][] out = new double[rows][cols];
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                out[i][j] = a[i][j] - b[i][j];
            }
        }
        return out;
    }

    public static double[] subtractVectors(double[] a, double[] b) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] - b[i];
        }
        return out;
    }

    public static double[][] invert2x2(double[][] m) {
        double a = m[0][0];
        double b = m[0][1];
        double c = m[1][0];
        double d = m[1][1];
        double det = a * d - b * c;
        if (Math.abs(det) < 1.0E-9) {
            return new double[][]{{1.0, 0.0}, {0.0, 1.0}};
        }
        double invDet = 1.0 / det;
        return new double[][]{{d * invDet, -b * invDet}, {-c * invDet, a * invDet}};
    }
}
