package myau.util.rotation.augustus.simulation;

import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;

public class PlayerTickSnapshot {
    public Vec3 position;
    public Vec3 motion;
    public float yaw;
    public float pitch;
    public float moveStrafe;
    public float moveForward;
    public boolean onGround;
    public boolean sprinting;
    public boolean sneaking;
    public boolean jumping;
    public int ticksExisted;
    public float aiMoveSpeed;
    public AxisAlignedBB boundingBox;

    public PlayerTickSnapshot(EntityPlayerSP player) {
        this.position = McGeometryHelper.getInterpolatedPos(player, 1.0F);
        this.motion = new Vec3(player.motionX, player.motionY, player.motionZ);
        this.yaw = player.rotationYaw;
        this.pitch = player.rotationPitch;
        this.moveStrafe = player.movementInput.moveStrafe;
        this.moveForward = player.movementInput.moveForward;
        this.onGround = player.onGround;
        this.sprinting = player.isSprinting();
        this.sneaking = player.movementInput.sneak;
        this.jumping = player.movementInput.jump;
        this.ticksExisted = player.ticksExisted;
        this.aiMoveSpeed = player.getAIMoveSpeed();
        this.boundingBox = player.getEntityBoundingBox();
    }

    public PlayerTickSnapshot(Vec3 position, int ticksExisted) {
        this.position = position;
        this.ticksExisted = ticksExisted;
    }
}
