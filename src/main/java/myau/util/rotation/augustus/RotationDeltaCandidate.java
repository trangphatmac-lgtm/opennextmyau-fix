package myau.util.rotation.augustus;

public class RotationDeltaCandidate {
    private final float yawDelta;
    private final float pitchDelta;
    private final float deviation;
    private int hitCount = 0;

    public RotationDeltaCandidate(float yawDelta, float pitchDelta, float deviation) {
        this.yawDelta = yawDelta;
        this.pitchDelta = pitchDelta;
        this.deviation = deviation;
    }

    public static int incrementHitCount(RotationDeltaCandidate candidate) {
        return candidate.hitCount++;
    }

    public static double computeRotationDistance(RotationDeltaCandidate candidate, Rotation a, Rotation b) {
        return candidate.distanceBetween(a, b);
    }

    private double distanceBetween(Rotation a, Rotation b) {
        float dy = a.yaw - b.yaw;
        float dp = a.pitch - b.pitch;
        return Math.sqrt((double) (dp * dp + dy * dy));
    }

    public float getYawDelta() {
        return this.yawDelta;
    }

    public float getPitchDelta() {
        return this.pitchDelta;
    }

    public int getHitCount() {
        return this.hitCount;
    }

    public void setHitCount(int hitCount) {
        this.hitCount = hitCount;
    }

    public boolean exceedsThreshold(double minYaw, double minPitch) {
        return (double) Math.abs(this.yawDelta) > minYaw && (double) Math.abs(this.pitchDelta) > minPitch;
    }

    public boolean isDeviationBelow(float minRadius) {
        return this.deviation < minRadius;
    }

    public float computeDistanceToSegment(Rotation last, Rotation prev, Rotation base) {
        return (float) AugustusRotationEngine.computeAngleBetweenRotations(
            new Rotation(base.yaw + this.yawDelta, base.pitch + this.pitchDelta),
            last,
            prev
        );
    }

    public double computeHitScore(float yaw, float pitch) {
        return (double) (this.hitCount * 10);
    }
}
