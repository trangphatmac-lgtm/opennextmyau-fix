package myau.util.combat;

import java.util.ArrayDeque;

public final class BlockDebugTracker {
    private static final long MS = 1000000L;
    private static final long HISTORY = 10000000000L;
    private static final long WAIT = 150000000L;
    private final BlockUseTimeline timeline;
    private final ArrayDeque<BlockDebugTracker.Swing> swings = new ArrayDeque<>();
    private final ArrayDeque<BlockDebugTracker.Snapshot> snapshots = new ArrayDeque<>();
    private final ArrayDeque<BlockDebugTracker.Loss> losses = new ArrayDeque<>();
    private final ArrayDeque<BlockDebugTracker.Hurt> pending = new ArrayDeque<>();
    private float lastHealth = Float.NaN;
    private float lastAbsorption = Float.NaN;
    private final ArrayDeque<Long> explosions = new ArrayDeque<>();
    private int received;
    private int melee;
    private int localBlocked;
    private int blocked;
    private int released;
    private int uncertain;
    private int sourceUnknown;
    private int excluded;
    private String lastReason = "NONE";

    public BlockDebugTracker(BlockUseTimeline timeline) {
        this.timeline = timeline;
    }

    public void swing(int id, long receivedAt) {
        this.swings.addLast(new BlockDebugTracker.Swing(id, receivedAt));
        trim(this.swings, 512);
    }

    public void snapshot(long now, int[] threateningIds, boolean environmentalOrProjectile, boolean localUse) {
        this.snapshots.addLast(new BlockDebugTracker.Snapshot(now, threateningIds, environmentalOrProjectile, localUse));

        while (!this.snapshots.isEmpty() && now - this.snapshots.peekFirst().time > 10000000000L) {
            this.snapshots.removeFirst();
        }

        trim(this.snapshots, 256);
    }

    public void baselineHealth(float health) {
        if (Float.isNaN(this.lastHealth)) {
            this.lastHealth = health;
        }
    }

    public void health(long wireTime, float health, boolean trusted) {
        if (!Float.isNaN(this.lastHealth) && health < this.lastHealth - 0.001F) {
            this.losses.addLast(new BlockDebugTracker.Loss(wireTime, trusted));
        }

        this.lastHealth = health;
        trim(this.losses, 128);
    }

    public void absorption(long observedAt, float amount, boolean trustedTime) {
        if (!Float.isNaN(this.lastAbsorption) && amount < this.lastAbsorption - 0.001F) {
            this.losses.addLast(new BlockDebugTracker.Loss(observedAt, trustedTime));
        }

        this.lastAbsorption = amount;
        trim(this.losses, 128);
    }

    public void explosion(long wireTime) {
        this.explosions.addLast(wireTime);
        trim(this.explosions, 32);
    }

    public void hurt(long receivedAt, long appliedAt, int pingMs, int uncertaintyMs, boolean trustedReceipt) {
        this.received++;
        if (this.pending.size() >= 64) {
            this.pending.removeFirst();
            this.sourceUnknown++;
        }

        this.pending
            .addLast(
                new BlockDebugTracker.Hurt(receivedAt, appliedAt, pingMs, Math.max(25, Math.min(250, uncertaintyMs)), trustedReceipt)
            );
    }

    public void flush(long now) {
        while (!this.pending.isEmpty() && now - this.pending.peekFirst().applied >= 150000000L) {
            this.classify(this.pending.removeFirst());
        }

        while (!this.swings.isEmpty() && now - this.swings.peekFirst().time > 10000000000L) {
            this.swings.removeFirst();
        }

        while (!this.losses.isEmpty() && now - this.losses.peekFirst().time > 10000000000L) {
            this.losses.removeFirst();
        }
    }

    private void classify(BlockDebugTracker.Hurt hurt) {
        BlockDebugTracker.Snapshot nearest = null;
        long distance = Long.MAX_VALUE;

        for (BlockDebugTracker.Snapshot s : this.snapshots) {
            long d = Math.abs(s.time - hurt.wire);
            if (d < distance) {
                nearest = s;
                distance = d;
            }
        }

        if (hurt.trusted && nearest != null && distance <= 75000000L) {
            boolean healthMatched = false;

            for (BlockDebugTracker.Loss loss : this.losses) {
                if (loss.trusted && !loss.claimed && !loss.ambiguous && Math.abs(loss.time - hurt.wire) <= 125000000L) {
                    boolean shared = false;

                    for (BlockDebugTracker.Hurt other : this.pending) {
                        if (Math.abs(other.wire - loss.time) <= 125000000L) {
                            shared = true;
                            break;
                        }
                    }

                    if (!shared) {
                        healthMatched = true;
                        loss.claimed = true;
                        break;
                    }

                    loss.ambiguous = true;
                }
            }

            if (!healthMatched) {
                this.lastReason = "NO_MATCHED_DAMAGE";
                this.sourceUnknown++;
            } else {
                boolean candidate = false;

                for (BlockDebugTracker.Swing swing : this.swings) {
                    long age = hurt.wire - swing.time;
                    if (age >= -75000000L && age <= 250000000L) {
                    for (int id : nearest.threats) {
                        if (id == swing.id) {
                                candidate = true;
                            break;
                            }
                    }
                    if (candidate) {
                            break;
                        }
                    }
                }

                boolean hazard = nearest.hazard;

                for (BlockDebugTracker.Snapshot snapshot : this.snapshots) {
                    if (snapshot.hazard && Math.abs(snapshot.time - hurt.wire) <= 100000000L) {
                        hazard = true;
                    }
                }

                for (long explosion : this.explosions) {
                    if (Math.abs(hurt.wire - explosion) <= 200000000L) {
                        hazard = true;
                        break;
                    }
                }

                if (!candidate) {
                    this.lastReason = hazard ? "HAZARD_WITHOUT_ATTACKER" : "NO_MATCHED_ATTACKER";
                    if (hazard) {
                        this.excluded++;
                    } else {
                        this.sourceUnknown++;
                    }
                } else if (hazard) {
                    this.lastReason = "CONFLICTING_SOURCES";
                    this.sourceUnknown++;
                } else {
                    this.lastReason = "MELEE";
                    this.melee++;
                    if (nearest.local) {
                        this.localBlocked++;
                    }

                    BlockUseTimeline.State state = this.timeline.estimateAtHurt(hurt.wire, hurt.ping, hurt.uncertainty);
                    if (state == BlockUseTimeline.State.BLOCKING) {
                        this.blocked++;
                    } else if (state == BlockUseTimeline.State.RELEASED) {
                        this.released++;
                    } else {
                        this.uncertain++;
                    }
                }
            }
        } else {
            this.lastReason = !hurt.trusted ? "UNTRUSTED_RECEIPT" : "STALE_GEOMETRY";
            this.sourceUnknown++;
        }
    }

    public void resetCounts() {
        this.received = this.melee = this.localBlocked = this.blocked = this.released = this.uncertain = this.sourceUnknown = this.excluded = 0;
        this.pending.clear();
        this.losses.clear();
        this.lastReason = "NONE";
    }

    public void resetWorld() {
        this.resetWorld(true);
    }

    public void resetWorld(boolean resetCounts) {
        if (resetCounts) {
            this.resetCounts();
        } else {
            this.pending.clear();
        }
        this.swings.clear();
        this.snapshots.clear();
        this.losses.clear();
        this.lastHealth = this.lastAbsorption = Float.NaN;
        this.explosions.clear();
    }

    public int received() {
        return this.received;
    }

    public int melee() {
        return this.melee;
    }

    public int localBlocked() {
        return this.localBlocked;
    }

    public int blocked() {
        return this.blocked;
    }

    public int released() {
        return this.released;
    }

    public int uncertain() {
        return this.uncertain;
    }

    public int sourceUnknown() {
        return this.sourceUnknown;
    }

    public int excluded() {
        return this.excluded;
    }

    public int pending() {
        return this.pending.size();
    }

    public String lastReason() {
        return this.lastReason;
    }

    public String[] summary() {
        int possible = this.melee + this.sourceUnknown;
        int low = possible == 0 ? 0 : Math.round(100.0F * this.blocked / possible);
        int high = possible == 0 ? 0 : Math.round(100.0F * (this.blocked + this.uncertain + this.sourceUnknown) / possible);
        int coverage = possible == 0 ? 0 : Math.round(100.0F * (this.blocked + this.released) / possible);
        String rate = this.melee == 0 ? "--" : (low == high ? low + "%" : low + "–" + high + "%");
        return new String[]{
            "近战线索 " + this.melee + " | 来源不明 " + this.sourceUnknown + " | 排除线索 " + this.excluded,
            "格挡估计 " + this.blocked + "挡 / " + this.released + "未 / " + this.uncertain + "不明 | " + rate,
            "判定覆盖 " + coverage + "% | 本地举剑 " + this.localBlocked + "/" + this.melee + " | 待处理 " + this.pending.size()
        };
    }

    private static <T> void trim(ArrayDeque<T> values, int maximum) {
        while (values.size() > maximum) {
            values.removeFirst();
        }
    }

    private static final class Hurt {
        final long wire;
        final long applied;
        final int ping;
        final int uncertainty;
        final boolean trusted;

        Hurt(long wire, long applied, int ping, int uncertainty, boolean trusted) {
            this.wire = wire;
            this.applied = applied;
            this.ping = ping;
            this.uncertainty = uncertainty;
            this.trusted = trusted;
        }
    }

    private static final class Loss {
        final long time;
        final boolean trusted;
        boolean claimed;
        boolean ambiguous;

        Loss(long time, boolean trusted) {
            this.time = time;
            this.trusted = trusted;
        }
    }

    private static final class Snapshot {
        final long time;
        final int[] threats;
        final boolean hazard;
        final boolean local;

        Snapshot(long time, int[] threats, boolean hazard, boolean local) {
            this.time = time;
            this.threats = threats.clone();
            this.hazard = hazard;
            this.local = local;
        }
    }

    private static final class Swing {
        final int id;
        final long time;

        Swing(int id, long time) {
            this.id = id;
            this.time = time;
        }
    }
}
