package myau.util.rotation.augustus;

import java.util.ArrayList;
import myau.util.rotation.augustus.math.Vec2d;
import net.minecraft.util.MathHelper;

public class BezierCurve2D {
    public int durationTicks;
    public double[] targetPitchRange;
    public double[] targetYawRange;
    private double previousProgress;
    private double progress;
    public double speedScale = 1.0;
    public ArrayList<Vec2d> controlPoints = new ArrayList<>();
    public double targetCenterYaw = 0.0;
    public boolean stationary = false;

    public Vec2d evaluate(double t) {
        if (this.stationary || this.controlPoints.isEmpty()) {
            return Vec2d.ZERO;
        }
        ArrayList<Vec2d> points = new ArrayList<>(this.controlPoints);
        while (points.size() > 1) {
            ArrayList<Vec2d> next = new ArrayList<>(points.size() - 1);
            Vec2d prev = null;
            for (Vec2d cur : points) {
                if (prev != null) {
                    next.add(prev.lerp(cur, t));
                }
                prev = cur;
            }
            points = next;
        }
        return points.get(0);
    }

    public void advanceProgress(double delta) {
        this.setProgress(MathHelper.clamp_double(this.progress + delta, 0.0, 1.0));
    }

    public double getPreviousProgress() {
        return this.previousProgress;
    }

    public double getProgress() {
        return this.progress;
    }

    public void setProgress(double progress) {
        this.previousProgress = this.progress;
        this.progress = progress;
    }
}
