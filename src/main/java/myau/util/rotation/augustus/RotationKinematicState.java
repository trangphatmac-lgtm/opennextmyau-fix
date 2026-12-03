package myau.util.rotation.augustus;

import myau.util.rotation.augustus.math.Vec2d;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;

public class RotationKinematicState {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private double yaw;
    private int createdTick;
    private double[] targetYawBounds;
    private Vec2d angularVelocity;
    private double pitch;

    public RotationKinematicState(Vec2d angularVelocity, double yaw, double pitch) {
        this.yaw = MathHelper.wrapAngleTo180_double(yaw);
        this.pitch = MathHelper.clamp_double(pitch, -90.0, 90.0);
        this.angularVelocity = angularVelocity;
        if (mc != null && mc.thePlayer != null) {
            this.createdTick = mc.thePlayer.ticksExisted;
        }
    }

    public int getCreatedTick() {
        return this.createdTick;
    }

    public double getYaw() {
        return this.yaw;
    }

    public double getPitch() {
        return this.pitch;
    }

    public void setAngles(double yaw, double pitch) {
        this.yaw = MathHelper.wrapAngleTo180_double(yaw);
        this.pitch = pitch;
    }

    public Vec2d getAngularVelocity() {
        return this.angularVelocity;
    }

    public void setAngularVelocity(Vec2d angularVelocity) {
        this.angularVelocity = angularVelocity;
    }

    public double[] getTargetYawBounds() {
        return this.targetYawBounds;
    }

    public void setTargetYawBounds(double[] targetYawBounds) {
        this.targetYawBounds = targetYawBounds;
    }
}
