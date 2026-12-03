package myau.util.rotation.augustus.unoise3;

import java.util.function.DoubleSupplier;

public class TickDelayedPointCache<T> {
    private int remainingDelayTicks;
    private final DoubleSupplier delaySupplier;
    private T cachedValue;

    public TickDelayedPointCache(DoubleSupplier delaySupplier) {
        this.delaySupplier = delaySupplier;
    }

    public T getCachedValue() {
        return this.cachedValue;
    }

    public void resetDelay() {
        this.remainingDelayTicks = 0;
    }

    public void update(T value) {
        if (this.remainingDelayTicks == 0) {
            this.cachedValue = value;
            this.remainingDelayTicks = (int) this.delaySupplier.getAsDouble();
        } else if (this.remainingDelayTicks > 0) {
            this.remainingDelayTicks--;
        }
    }
}
