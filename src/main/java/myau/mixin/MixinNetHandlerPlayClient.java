package myau.mixin;

import myau.Myau;
import myau.module.modules.NoRotate;
import myau.util.combat.BlockHitCounter;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S0CPacketSpawnPlayer;
import net.minecraft.network.play.server.S0FPacketSpawnMob;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.network.play.server.S09PacketHeldItemChange;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@SideOnly(Side.CLIENT)
@Mixin(NetHandlerPlayClient.class)
public abstract class MixinNetHandlerPlayClient {
    @Inject(
        method = "handleAnimation",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS0BPacketAnimation(S0BPacketAnimation packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handleEntityStatus",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS19PacketEntityStatus(S19PacketEntityStatus packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handleUpdateHealth",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS06PacketUpdateHealth(S06PacketUpdateHealth packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handleEntityMetadata",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS1CPacketEntityMetadata(S1CPacketEntityMetadata packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handleExplosion",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS27PacketExplosion(S27PacketExplosion packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handleHeldItemChange",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS09PacketHeldItemChange(S09PacketHeldItemChange packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handleRespawn",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void observeS07PacketRespawn(S07PacketRespawn packet, CallbackInfo ci) {
        BlockHitCounter.onAppliedPacket(packet);
    }

    @Inject(
        method = "handlePlayerPosLook",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/EntityPlayer;setPositionAndRotation(DDDFF)V"),
        locals = LocalCapture.CAPTURE_FAILSOFT,
        cancellable = true
    )
    private void onHandlePlayerPosLook(
        S08PacketPlayerPosLook packetIn,
        CallbackInfo ci,
        EntityPlayer player,
        double x,
        double y,
        double z,
        float yaw,
        float pitch
    ) {
        NoRotate noRotate = (NoRotate) Myau.moduleManager.modules.get(NoRotate.class);
        if (noRotate.isEnabled() && noRotate.handlePosLook(player, x, y, z, yaw, pitch)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSpawnPlayer", at = @At("RETURN"))
    private void onAugustusSpawnPlayer(S0CPacketSpawnPlayer packet, CallbackInfo ci) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world != null) {
            AugustusEntityTracker.onEntitySpawnPacket(world.getEntityByID(packet.getEntityID()), packet.getX(), packet.getY(), packet.getZ());
        }
    }

    @Inject(method = "handleSpawnMob", at = @At("RETURN"))
    private void onAugustusSpawnMob(S0FPacketSpawnMob packet, CallbackInfo ci) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world != null) {
            AugustusEntityTracker.onEntitySpawnPacket(world.getEntityByID(packet.getEntityID()), packet.getX(), packet.getY(), packet.getZ());
        }
    }

    @Inject(
        method = "handleEntityMovement",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void onAugustusEntityMovement(S14PacketEntity packet, CallbackInfo ci) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world != null) {
            AugustusEntityTracker.onEntityRelativeMovePacket(packet.getEntity(world), packet.func_149062_c(), packet.func_149061_d(), packet.func_149064_e());
        }
    }

    @Inject(
        method = "handleEntityTeleport",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
            shift = At.Shift.AFTER
        )
    )
    private void onAugustusEntityTeleport(S18PacketEntityTeleport packet, CallbackInfo ci) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world != null) {
            AugustusEntityTracker.onEntityTeleportPacket(world.getEntityByID(packet.getEntityId()), packet.getX(), packet.getY(), packet.getZ());
        }
    }
}
