package myau.util.combat;

import java.util.ArrayDeque;

public final class BlockUseTimeline {
    private static final int LIMIT = 256;
    private static final long HISTORY_NS = 10000000000L;
    private static final BlockUseTimeline NETWORK = new BlockUseTimeline();
    private final ArrayDeque<BlockUseTimeline.Change> changes = new ArrayDeque<>();

    public static BlockUseTimeline network() {
        return NETWORK;
    }

    public synchronized void record(long now, boolean blocking) {
        BlockUseTimeline.State state = blocking
            ? BlockUseTimeline.State.BLOCKING
            : BlockUseTimeline.State.RELEASED;
        if (this.changes.isEmpty() || this.changes.peekLast().state != state) {
            this.changes.addLast(new BlockUseTimeline.Change(now, state));

            while (this.changes.size() > 256) {
                this.changes.removeFirst();
            }

            while (this.changes.size() > 1 && now - this.changes.peekFirst().sentAt > 10000000000L) {
                BlockUseTimeline.Change first = this.changes.removeFirst();
                if (now - this.changes.peekFirst().sentAt <= 10000000000L) {
                    this.changes.addFirst(first);
                    break;
                }
            }
        }
    }

    public synchronized BlockUseTimeline.State atHurt(long receivedAt, int pingMs) {
        if (pingMs >= 0 && pingMs <= 2000) {
            long cutoff = receivedAt - pingMs * 1000000L;
            BlockUseTimeline.State result = BlockUseTimeline.State.UNKNOWN;

            for (BlockUseTimeline.Change change : this.changes) {
                if (change.sentAt > cutoff) {
                    break;
                }

                result = change.state;
            }

            return result;
        } else {
            return BlockUseTimeline.State.UNKNOWN;
        }
    }

    public synchronized BlockUseTimeline.State estimateAtHurt(long receivedAt, int pingMs, int uncertaintyMs) {
        if (pingMs >= 0 && pingMs <= 2000) {
            long centre = receivedAt - pingMs * 1000000L;
            long width = Math.max(0, Math.min(500, uncertaintyMs)) * 1000000L;
            long first = centre - width;
            long last = centre + width;
            BlockUseTimeline.State state = BlockUseTimeline.State.UNKNOWN;

            for (BlockUseTimeline.Change change : this.changes) {
                if (change.sentAt > first) {
                    if (change.sentAt <= last) {
                        return BlockUseTimeline.State.UNKNOWN;
                    }
                    break;
                }

                state = change.state;
            }

            return state;
        } else {
            return BlockUseTimeline.State.UNKNOWN;
        }
    }

    public synchronized void reset() {
        this.changes.clear();
    }

    private static final class Change {
        final long sentAt;
        final BlockUseTimeline.State state;

        Change(long sentAt, BlockUseTimeline.State state) {
            this.sentAt = sentAt;
            this.state = state;
        }
    }

    public static enum State {
        UNKNOWN,
        RELEASED,
        BLOCKING;
    }
}
