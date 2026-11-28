package myau.util.combat;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;

/** Observes packets after outbound buffers and before inbound delay handlers. */
public final class BlockCounterNetworkObserver extends ChannelDuplexHandler {
    public static final String HANDLER_NAME = "myau_block_counter";
    private int slot = -1;

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        if (message instanceof Packet) {
            BlockHitCounter.onNetworkPacket((Packet<?>) message);
        }
        context.fireChannelRead(message);
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        if (BlockHitCounter.isActive()) {
            if (message instanceof C08PacketPlayerBlockPlacement) {
                C08PacketPlayerBlockPlacement use = (C08PacketPlayerBlockPlacement) message;
                if (use.getPlacedBlockDirection() == 255) {
                    BlockUseTimeline.network().record(System.nanoTime(),
                            use.getStack() != null && use.getStack().getItem() instanceof ItemSword);
                }
            } else if (message instanceof C07PacketPlayerDigging
                    && ((C07PacketPlayerDigging) message).getStatus() == C07PacketPlayerDigging.Action.RELEASE_USE_ITEM) {
                BlockUseTimeline.network().record(System.nanoTime(), false);
            } else if (message instanceof C09PacketHeldItemChange) {
                int nextSlot = ((C09PacketHeldItemChange) message).getSlotId();
                if (nextSlot != this.slot) {
                    BlockUseTimeline.network().record(System.nanoTime(), false);
                }
                this.slot = nextSlot;
            }
        } else {
            this.slot = -1;
        }
        context.write(message, promise);
    }
}
