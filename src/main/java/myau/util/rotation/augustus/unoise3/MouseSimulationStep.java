package myau.util.rotation.augustus.unoise3;

public class MouseSimulationStep {
    public double acceleration;
    public double position;
    public double velocity;

    public MouseSimulationStep(double velocity, double position, double acceleration) {
        this.velocity = velocity;
        this.position = position;
        this.acceleration = acceleration;
    }
}
