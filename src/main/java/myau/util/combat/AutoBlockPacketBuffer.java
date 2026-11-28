package myau.util.combat;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;

/**
 * Slinky's bounded outbound lag window. All queue operations run on the channel event loop.
 */
public final class AutoBlockPacketBuffer extends ChannelDuplexHandler {
    private static final String HANDLER_NAME = "myau_slinky_autoblock";
    private static final int MAX_PACKETS = 512;
    private final Channel channel;
    private final ArrayDeque<Entry> queue = new ArrayDeque<>();
    private volatile ChannelHandlerContext context;
    private volatile boolean flushOnAttack;
    private volatile int queued;
    private boolean holding;
    private long generation;

    public AutoBlockPacketBuffer(Channel channel) {
        this.channel = channel;
        channel.eventLoop().execute(() -> {
            if (channel.isActive() && channel.pipeline().get("packet_handler") != null
                    && channel.pipeline().get(HANDLER_NAME) == null) {
                // Outbound traversal is reversed: buffer -> counter observer -> packet encoder.
                channel.pipeline().addBefore("packet_handler", HANDLER_NAME, this);
            }
        });
    }

    @Override
    public void handlerAdded(ChannelHandlerContext context) {
        this.context = context;
    }

    public void begin(int lagTicks) {
        int timeout = Math.max(1, Math.min(10, lagTicks)) * 50 + 100;
        this.channel.eventLoop().execute(() -> {
            ChannelHandlerContext ctx = this.context;
            if (ctx == null) {
                return;
            }
            if (!ctx.channel().isActive()) {
                this.drop();
            } else if (!this.holding) {
                this.holding = true;
                long token = ++this.generation;
                ctx.executor().schedule(() -> {
                    if (this.generation == token) {
                        this.flushOwn(ctx);
                    }
                }, timeout, TimeUnit.MILLISECONDS);
            }
        });
    }

    public void release() {
        this.channel.eventLoop().execute(() -> {
            ChannelHandlerContext ctx = this.context;
            if (ctx != null) {
                this.flushOwn(ctx);
            }
        });
    }

    public void detach(boolean flush) {
        this.channel.eventLoop().execute(() -> {
            ChannelHandlerContext ctx = this.context;
            if (ctx != null) {
                if (flush && ctx.channel().isActive()) {
                    this.flushOwn(ctx);
                } else {
                    this.drop();
                }
                if (ctx.pipeline().context(this) != null) {
                    ctx.pipeline().remove(this);
                }
            }
        });
    }

    public int size() {
        return this.queued;
    }

    public void setFlushOnAttack(boolean enabled) {
        this.flushOnAttack = enabled;
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
        if (this.holding && message instanceof Packet) {
            if (this.flushOnAttack && message instanceof C02PacketUseEntity
                    && ((C02PacketUseEntity) message).getAction() == C02PacketUseEntity.Action.ATTACK) {
                this.flushOwn(ctx);
            } else if (this.queue.size() < MAX_PACKETS) {
                this.queue.addLast(new Entry(message, promise));
                this.queued = this.queue.size();
                return;
            } else {
                this.flushOwn(ctx);
            }
        }
        ctx.write(message, promise);
    }

    private void flushOwn(ChannelHandlerContext ctx) {
        this.holding = false;
        this.generation++;
        if (!ctx.channel().isActive()) {
            this.drop();
            return;
        }
        Entry entry;
        while ((entry = this.queue.pollFirst()) != null) {
            ctx.write(entry.message, entry.promise);
        }
        this.queued = 0;
        ctx.flush();
    }

    private void drop() {
        this.holding = false;
        this.generation++;
        Entry entry;
        while ((entry = this.queue.pollFirst()) != null) {
            ReferenceCountUtil.release(entry.message);
            entry.promise.trySuccess();
        }
        this.queued = 0;
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        this.drop();
        super.channelInactive(ctx);
    }

    @Override
    public void close(ChannelHandlerContext ctx, ChannelPromise promise) throws Exception {
        this.drop();
        ctx.close(promise);
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        this.drop();
        this.context = null;
    }

    private static final class Entry {
        private final Object message;
        private final ChannelPromise promise;

        private Entry(Object message, ChannelPromise promise) {
            this.message = message;
            this.promise = promise;
        }
    }
}
