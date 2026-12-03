package myau.util.rotation.augustus;

import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.Vec3;

public interface Noise3RotationProvider {
    Rotation computeRotation(
        EntityLivingBase target,
        EntityPlayerSP player,
        float currentYaw,
        float currentPitch,
        double targetYaw,
        double targetPitch,
        Vec3 aimDelta,
        Vec3 aimPoint
    );

    void reset();
}
