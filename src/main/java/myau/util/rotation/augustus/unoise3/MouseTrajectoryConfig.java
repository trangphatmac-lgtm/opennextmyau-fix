package myau.util.rotation.augustus.unoise3;

public class MouseTrajectoryConfig {
    public double deceleration;
    public double targetDistance;
    public double reverseDeceleration;
    public double targetVelocity;
    public double stepSize = 1.0;
    public double currentVelocity;
    public double maxAcceleration;

    public MouseTrajectoryConfig() {
    }

    public MouseTrajectoryConfig(
        double targetDistance,
        double currentVelocity,
        double targetVelocity,
        double deceleration,
        double maxAcceleration,
        double reverseDeceleration
    ) {
        this.targetDistance = targetDistance;
        this.currentVelocity = currentVelocity;
        this.targetVelocity = targetVelocity;
        this.deceleration = deceleration;
        this.maxAcceleration = maxAcceleration;
        this.reverseDeceleration = reverseDeceleration;
    }

    public MouseTrajectoryConfig copy() {
        MouseTrajectoryConfig copy = new MouseTrajectoryConfig();
        copy.targetVelocity = this.targetVelocity;
        copy.targetDistance = this.targetDistance;
        copy.maxAcceleration = this.maxAcceleration;
        copy.reverseDeceleration = this.reverseDeceleration;
        copy.deceleration = this.deceleration;
        copy.currentVelocity = this.currentVelocity;
        copy.stepSize = this.stepSize;
        return copy;
    }
}
