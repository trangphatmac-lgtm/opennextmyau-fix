package myau.util.rotation.augustus;

public class Rotation {
    public float yaw;
    public float pitch;

    public Rotation() {
        this.yaw = 0.0F;
        this.pitch = 0.0F;
    }

    public Rotation(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public Rotation(float[] angles) {
        this.yaw = angles[0];
        this.pitch = angles[1];
    }

    public Rotation(Rotation other) {
        this.yaw = other.yaw;
        this.pitch = other.pitch;
    }

    public Rotation subtract(Rotation other) {
        return new Rotation(this.yaw - other.yaw, this.pitch - other.pitch);
    }

    public Rotation absDelta(Rotation other) {
        return new Rotation(Math.abs(this.yaw - other.yaw), Math.abs(this.pitch - other.pitch));
    }

    public double manhattanDistance(Rotation other) {
        return (double) (Math.abs(this.yaw - other.yaw) + Math.abs(this.pitch - other.pitch));
    }

    public boolean isWithinBounds(Rotation min, Rotation max) {
        return this.yaw >= min.yaw && this.pitch >= min.pitch && this.yaw <= max.yaw && this.pitch <= max.pitch;
    }

    public float[] toArray() {
        return new float[]{this.yaw, this.pitch};
    }

    public boolean equalsRotation(Rotation other) {
        return other != null && other.yaw == this.yaw && other.pitch == this.pitch;
    }

    @Override
    public String toString() {
        return "Yaw: " + this.yaw + "   Pitch: " + this.pitch;
    }
}
