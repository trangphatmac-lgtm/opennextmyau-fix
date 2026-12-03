package myau.util.rotation.augustus.math;

public class TuplePair<A, B> {
    private final A first;
    private final B second;

    public TuplePair(A first, B second) {
        this.first = first;
        this.second = second;
    }

    public A getFirst() {
        return this.first;
    }

    public B getSecond() {
        return this.second;
    }
}
