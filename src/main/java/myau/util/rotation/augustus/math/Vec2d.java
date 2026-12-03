package myau.util.rotation.augustus.math;

public class Vec2d {
    public static final Vec2d ZERO = new Vec2d(0.0, 0.0);
    public double x;
    public double y;

    public Vec2d(double x, double y) {
        this.x = x;
        this.y = y;
    }

    public Vec2d(Vec2d other) {
        this(other.x, other.y);
    }

    public Vec2d perpendicular() {
        double px = 1.0 / this.x;
        double py;
        if (!Double.isFinite(px)) {
            py = 0.0;
            px = 1.0;
        } else {
            py = -this.x * px / this.y;
            if (!Double.isFinite(py)) {
                py = 1.0;
                px = 0.0;
            }
        }
        return new Vec2d(px, py);
    }

    public Vec2d add(Vec2d other) {
        return new Vec2d(this.x + other.x, this.y + other.y);
    }

    public Vec2d subtract(Vec2d other) {
        return new Vec2d(this.x - other.x, this.y - other.y);
    }

    public Vec2d scale(double factor) {
        return new Vec2d(this.x * factor, this.y * factor);
    }

    public double length() {
        return Math.sqrt(this.x * this.x + this.y * this.y);
    }

    public Vec2d normalize() {
        return this.scale(1.0 / this.length());
    }

    public double dot(Vec2d other) {
        return this.x * other.x + this.y * other.y;
    }

    public double angleDegrees(Vec2d other) {
        double denom = this.length() * other.length();
        if (denom == 0.0) {
            return 0.0;
        }
        double cos = Math.max(-1.0, Math.min(1.0, this.dot(other) / denom));
        double deg = Math.acos(cos) * 180.0 / Math.PI;
        return deg > 180.0 ? 180.0 - deg : deg;
    }

    public Vec2d lerp(Vec2d other, double t) {
        return new Vec2d(MathStatisticsUtil.lerp(this.x, other.x, t), MathStatisticsUtil.lerp(this.y, other.y, t));
    }

    public Vec2d rotate(double radians) {
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        return new Vec2d(this.x * cos - this.y * sin, this.x * sin + this.y * cos);
    }

    public Vec2d swapXY() {
        return new Vec2d(this.y, this.x);
    }

    public boolean equalsVec(Vec2d other) {
        return this.x == other.x && this.y == other.y;
    }
}
