package myau.util.rotation.augustus.math;

import java.util.ArrayList;

public class StatisticalSampleBuffer {
    private final int maxSize;
    private final ArrayList<Double> samples;

    public StatisticalSampleBuffer(int maxSize) {
        this.maxSize = Math.max(1, maxSize);
        this.samples = new ArrayList<>(this.maxSize);
    }

    public int getMaxSize() {
        return this.maxSize;
    }

    public void add(double value) {
        this.samples.add(value);
        if (this.samples.size() > this.maxSize) {
            this.samples.remove(0);
        }
    }

    public double sum() {
        double total = 0.0;
        for (double v : this.samples) {
            total += v;
        }
        return total;
    }

    public void clear() {
        this.samples.clear();
    }
}
