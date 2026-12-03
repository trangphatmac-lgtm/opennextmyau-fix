package myau.util.rotation.augustus.math;

import java.util.ArrayList;

public class DoubleSampleWindow {
    public int maxSize;
    public ArrayList<Double> samples;

    public DoubleSampleWindow(int maxSize) {
        this.maxSize = maxSize;
        this.samples = new ArrayList<>(maxSize);
    }

    public void add(double value) {
        this.samples.add(value);
        if (this.samples.size() > this.maxSize) {
            this.samples.remove(0);
        }
    }

    public void clear() {
        this.samples.clear();
    }

    public int getMaxSize() {
        return this.maxSize;
    }

    public ArrayList<Double> getSamples() {
        return this.samples;
    }

    public double sum() {
        double total = 0.0;
        for (double value : this.samples) {
            total += value;
        }
        return total;
    }

    public double mean() {
        if (this.samples.isEmpty()) {
            return 0.0;
        }
        return this.sum() / (double) this.samples.size();
    }

    public double[] linearRegression() {
        int n = this.samples.size();
        if (n < 2) {
            return new double[]{0.0, this.mean()};
        }
        double meanX = (double) n / 2.0 - 0.5;
        double meanY = this.mean();
        double num = 0.0;
        double den = 0.0;
        for (int i = 0; i < n; i++) {
            double dx = (double) i - meanX;
            num += dx * (this.samples.get(i) - meanY);
            den += dx * dx;
        }
        double slope = den == 0.0 ? 0.0 : num / den;
        return new double[]{slope, meanY - slope * meanX};
    }
}
