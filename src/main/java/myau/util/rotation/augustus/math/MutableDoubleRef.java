package myau.util.rotation.augustus.math;

public class MutableDoubleRef {
    private double value;

    public MutableDoubleRef(double value) {
        this.value = value;
    }

    public double getValue() {
        return this.value;
    }

    public void setValue(double value) {
        this.value = value;
    }
}
