package myau.util.rotation.augustus.math;

import java.util.ArrayList;
import net.minecraft.util.MathHelper;

public class BoundedHistoryList<T> {
    private final int maxSize;
    private final ArrayList<T> entries;

    public BoundedHistoryList(int maxSize) {
        this.maxSize = maxSize;
        this.entries = new ArrayList<>(maxSize);
    }

    public boolean isFull() {
        return this.entries.size() == this.maxSize;
    }

    public T getFromEnd(int offsetFromEnd) {
        return this.get(this.entries.size() - offsetFromEnd - 1);
    }

    public int size() {
        return this.entries.size();
    }

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    public void add(T value) {
        this.entries.add(value);
        if (this.entries.size() > this.maxSize) {
            this.entries.remove(0);
        }
    }

    public void clear() {
        this.entries.clear();
    }

    public int getMaxSize() {
        return this.maxSize;
    }

    public ArrayList<T> getEntries() {
        return this.entries;
    }

    public T get(int index) {
        return this.entries.get(MathHelper.clamp_int(index, 0, this.entries.size() - 1));
    }

    public T getOldest() {
        return this.entries.get(0);
    }
}
