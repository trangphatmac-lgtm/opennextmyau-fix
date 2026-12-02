package myau.mixin;

import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SideOnly(Side.CLIENT)
@Mixin(C17PacketCustomPayload.class)
public interface IAccessorC17PacketCustomPayload {
    @Accessor("data")
    PacketBuffer getData();

    @Accessor("data")
    void setData(PacketBuffer data);
}
