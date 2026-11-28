package myau.util.combat;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class AdaptiveBlockCycle {
    private static final int NO_TICK = Integer.MIN_VALUE;
    private static final int MAX_INTERVAL = 40;
    private static final int ATTACK_TICKS = 1;
    private static final int MAX_ATTACK_WAIT_TICKS = 3;
    private static final int PREVENTION_REARM_TICKS = 4;
    private static final int MAX_PREVENTION_LEDGER = 128;
    private static final int PREVENTION_LEDGER_TTL = 200;
    private final Map<Integer, AdaptiveBlockCycle.Threat> threats = new HashMap<>();
    private final Map<Integer, AdaptiveBlockCycle.PreventionEntry> preventionLedger = new HashMap<>();
    private final int[] damageIntervals = new int[3];
    private int damageCount;
    private int damageIndex;
    private int lastDamage = Integer.MIN_VALUE;
    private int damageAttacker;
    private int lastStep = Integer.MIN_VALUE;
    private int lastEvent = Integer.MIN_VALUE;
    private AdaptiveBlockCycle.Phase phase = AdaptiveBlockCycle.Phase.IDLE;
    private long phaseStart;
    private int holdLimit;
    private int minimumHold;
    private int releaseLimit;
    private boolean permitted;
    private boolean pendingAttack;
    private boolean attackObserved;
    private boolean rhythmTiming;
    private boolean restartPrediction = true;
    private double networkRtt;
    private double networkJitter;
    private boolean learnedRisk;
    private boolean learnedQuiet;
    private int learnedCount;
    private int restartCount;

    public void configureRestartPrediction(boolean enabled) {
        this.restartPrediction = enabled;
    }

    public void reset() {
        this.threats.clear();
        this.preventionLedger.clear();
        this.clearDamage();
        this.phase = AdaptiveBlockCycle.Phase.IDLE;
        this.phaseStart = 0L;
        this.lastStep = this.lastEvent = Integer.MIN_VALUE;
        this.holdLimit = this.minimumHold = this.releaseLimit = 0;
        this.learnedCount = this.restartCount = 0;
        this.learnedRisk = this.learnedQuiet = false;
        this.permitted = this.pendingAttack = this.attackObserved = false;
    }

    public void recordSwing(int entityId, int tick) {
        this.observeClock(tick);
        AdaptiveBlockCycle.Threat threat = this.threats.get(entityId);
        if (threat == null) {
            threat = new AdaptiveBlockCycle.Threat();
            this.threats.put(entityId, threat);
        }

        threat.swing(tick);
    }

    public void recordDamage(int tick) {
        this.observeClock(tick);
        Integer attacker = this.uniqueRecentAttacker(tick);
        if (attacker != null && tick != this.lastDamage) {
            if (this.lastDamage != Integer.MIN_VALUE && attacker != this.damageAttacker) {
                this.clearDamage();
            }

            long gap = (long)tick - this.lastDamage;
            if (this.lastDamage != Integer.MIN_VALUE && gap >= 2L && gap <= 40L) {
                this.damageIntervals[this.damageIndex] = (int)gap;
                this.damageIndex = (this.damageIndex + 1) % this.damageIntervals.length;
                this.damageCount = Math.min(this.damageIntervals.length, this.damageCount + 1);
            } else if (this.lastDamage != Integer.MIN_VALUE) {
                this.damageCount = this.damageIndex = 0;
            }

            this.lastDamage = tick;
            this.damageAttacker = attacker;
            this.threats.get(attacker).impact.damage(tick);
        }
    }

    public void configureTiming(boolean enabled, double rttTicks, double jitterTicks) {
        this.rhythmTiming = enabled;
        this.networkRtt = bounded(rttTicks, 12.0);
        this.networkJitter = bounded(jitterTicks, 2.0);

        for (AdaptiveBlockCycle.Threat threat : this.threats.values()) {
            threat.impact.prepareEpisodeForecast(this.networkRtt, this.networkJitter);
        }
    }

    public void step(
        int tick,
        int[] qualifiedDangerIds,
        boolean permitted,
        boolean attackRequested,
        int baseMaximumHoldTicks,
        int minimumReleaseTicks,
        int preblockTicks,
        double leadTicks,
        double paddingTicks,
        boolean predict
    ) {
        this.observeClock(tick);
        if (!permitted) {
            this.threats.clear();
            this.clearDamage();
            this.phase = AdaptiveBlockCycle.Phase.IDLE;

            for (AdaptiveBlockCycle.PreventionEntry entry : this.preventionLedger.values()) {
                entry.lastPresent = tick;
                entry.awaySince = Integer.MIN_VALUE;
            }

            this.pendingAttack = this.permitted = this.attackObserved = false;
            this.lastStep = tick;
        } else if (tick != this.lastStep) {
            this.lastStep = tick;
            this.permitted = true;
            int base = Math.max(1, Math.min(10, baseMaximumHoldTicks));
            int padding = (int)Math.ceil(bounded(paddingTicks, 3.0));
            int hardHold = base + padding;
            int release = Math.max(1, Math.min(20, minimumReleaseTicks));
            double lead = bounded(leadTicks, 4.0);
            Set<Integer> present = new HashSet<>();
            if (qualifiedDangerIds != null) {
                for (int id : qualifiedDangerIds) {
                    present.add(id);
                }
            }

            this.observeAbsence(tick, present);
            Iterator<Entry<Integer, AdaptiveBlockCycle.Threat>> it = this.threats.entrySet().iterator();

            while (it.hasNext()) {
                if (!present.contains(it.next().getKey())) {
                    it.remove();
                }
            }

            if (present.isEmpty() || !this.threats.containsKey(this.damageAttacker)) {
                this.clearDamage();
            }

            boolean danger = false;
            boolean urgent = false;
            boolean learnedAll = !present.isEmpty();
            boolean quietAll = true;
            this.learnedCount = this.restartCount = 0;

            for (int id : present) {
                AdaptiveBlockCycle.Threat threat = this.threats.get(id);
                if (threat == null) {
                    threat = new AdaptiveBlockCycle.Threat();
                    this.threats.put(id, threat);
                }

                boolean preventiveArrival = this.preventiveArrival(id, tick);
                threat.prepare(tick, hardHold, preventiveArrival ? Math.max(0, preblockTicks) : 0, padding, lead, predict);
                boolean learned = this.rhythmTiming && predict && threat.impact.reliable(tick);
                learnedAll &= learned;
                boolean restart = this.rhythmTiming && this.restartPrediction && predict && threat.impact.episodeRisk(tick);
                boolean currentDanger = danger | restart;
                urgent |= restart;
                quietAll &= !restart;
                if (restart) {
                    this.restartCount++;
                }

                if (learned) {
                    this.learnedCount++;
                    boolean risk = threat.impact.risk(tick, this.networkRtt, this.networkJitter);
                    danger = currentDanger | risk;
                    urgent |= risk;
                    quietAll &= threat.impact.quietFor(tick, release + 2, this.networkRtt, this.networkJitter);
                } else {
                    boolean recovery = this.rhythmTiming && predict && threat.impact.provisionalRisk(tick, this.networkRtt, this.networkJitter);
                    danger = currentDanger | (threat.active(tick, predict) || recovery);
                    urgent |= threat.urgent(tick, predict) || recovery;
                }
            }

            this.learnedRisk = learnedAll && danger;
            this.learnedQuiet = learnedAll && quietAll;
            if (this.phase == AdaptiveBlockCycle.Phase.BLOCK || this.phase == AdaptiveBlockCycle.Phase.RELEASE) {
                this.pendingAttack |= attackRequested;
            }

            if (this.phase == AdaptiveBlockCycle.Phase.BLOCK) {
                this.holdLimit = Math.min(this.holdLimit, hardHold);
                long age = tick - this.phaseStart;
                boolean outputGap = this.pendingAttack
                    && age >= this.minimumHold
                    && (learnedAll ? quietAll : !urgent || !this.rhythmTiming && this.damageOutputWindow(tick, release, lead, predict));
                if (!danger || age >= this.holdLimit || outputGap) {
                    this.phase = AdaptiveBlockCycle.Phase.RELEASE;
                    this.phaseStart = tick;
                    this.releaseLimit = release;
                }
            } else if (this.phase == AdaptiveBlockCycle.Phase.RELEASE) {
                if (tick - this.phaseStart >= this.releaseLimit) {
                    this.phase = AdaptiveBlockCycle.Phase.ATTACK;
                    this.phaseStart = tick;
                    this.pendingAttack = false;
                    this.attackObserved = attackRequested;
                }
            } else {
                if (this.phase == AdaptiveBlockCycle.Phase.ATTACK) {
                    long age = tick - this.phaseStart;
                    if (this.rhythmTiming && danger && urgent && age >= 1L) {
                        this.phase = AdaptiveBlockCycle.Phase.IDLE;
                    } else {
                        if (!this.attackObserved && attackRequested) {
                            this.attackObserved = true;
                            return;
                        }

                        if (age < 1L || !this.attackObserved && age < 3L) {
                            return;
                        }

                        this.phase = AdaptiveBlockCycle.Phase.IDLE;
                    }
                }

                if (danger) {
                    this.phase = AdaptiveBlockCycle.Phase.BLOCK;
                    this.phaseStart = tick;
                    this.holdLimit = hardHold;
                    this.minimumHold = Math.min(2, base);
                    this.pendingAttack = attackRequested;
                } else if (attackRequested) {
                    this.phase = AdaptiveBlockCycle.Phase.ATTACK;
                    this.phaseStart = tick;
                    this.pendingAttack = false;
                    this.attackObserved = attackRequested;
                }
            }
        }
    }

    private void observeAbsence(int tick, Set<Integer> present) {
        Iterator<Entry<Integer, AdaptiveBlockCycle.PreventionEntry>> it = this.preventionLedger.entrySet().iterator();

        while (it.hasNext()) {
            Entry<Integer, AdaptiveBlockCycle.PreventionEntry> row = it.next();
            if (!present.contains(row.getKey())) {
                AdaptiveBlockCycle.PreventionEntry entry = row.getValue();
                if (entry.awaySince == Integer.MIN_VALUE) {
                    entry.awaySince = tick;
                }

                if ((long)tick - entry.lastPresent >= 200L && (long)tick - entry.awaySince >= 4L) {
                    it.remove();
                }
            }
        }
    }

    private boolean preventiveArrival(int id, int tick) {
        AdaptiveBlockCycle.PreventionEntry entry = this.preventionLedger.get(id);
        if (entry != null) {
            boolean rearmed = entry.awaySince != Integer.MIN_VALUE && (long)tick - entry.awaySince >= 4L;
            entry.lastPresent = tick;
            entry.awaySince = Integer.MIN_VALUE;
            return rearmed;
        } else {
            if (this.preventionLedger.size() >= 128) {
                Integer oldestId = null;
                long oldestTick = Long.MAX_VALUE;

                for (Entry<Integer, AdaptiveBlockCycle.PreventionEntry> row : this.preventionLedger.entrySet()) {
                    AdaptiveBlockCycle.PreventionEntry old = row.getValue();
                    if (old.awaySince != Integer.MIN_VALUE && (long)tick - old.awaySince >= 4L && old.lastPresent < oldestTick) {
                        oldestId = row.getKey();
                        oldestTick = old.lastPresent;
                    }
                }

                if (oldestId == null) {
                    return false;
                }

                this.preventionLedger.remove(oldestId);
            }

            this.preventionLedger.put(id, new AdaptiveBlockCycle.PreventionEntry(tick));
            return true;
        }
    }

    private boolean damageOutputWindow(int tick, int release, double lead, boolean predict) {
        if (predict && this.lastDamage != Integer.MIN_VALUE && stable(this.damageIntervals, this.damageCount, 2)) {
            Integer attacker = this.uniqueRecentAttacker(tick);
            if (attacker != null && attacker == this.damageAttacker) {
                int interval = median(this.damageIntervals, this.damageCount);
                long end = (long)this.lastDamage + interval - (int)Math.ceil(lead) - release - 1L - 1L;
                return tick >= this.lastDamage && tick <= end;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private Integer uniqueRecentAttacker(int tick) {
        Integer candidate = null;

        for (Entry<Integer, AdaptiveBlockCycle.Threat> entry : this.threats.entrySet()) {
            long age = (long)tick - entry.getValue().lastSwing;
            if (entry.getValue().lastSwing != Integer.MIN_VALUE && age >= 0L && age <= 3L) {
                if (candidate != null) {
                    return null;
                }

                candidate = entry.getKey();
            }
        }

        return candidate;
    }

    private void clearDamage() {
        this.damageCount = this.damageIndex = 0;
        this.lastDamage = Integer.MIN_VALUE;
    }

    private void observeClock(int tick) {
        if (this.lastEvent != Integer.MIN_VALUE && tick < this.lastEvent) {
            this.reset();
        }

        this.lastEvent = tick;
    }

    private static double bounded(double value, double maximum) {
        return !Double.isNaN(value) && !(value <= 0.0) ? Math.min(maximum, value) : 0.0;
    }

    private static boolean stable(int[] intervals, int count, int required) {
        if (count < required) {
            return false;
        } else {
            int low = Integer.MAX_VALUE;
            int high = 0;

            for (int i = 0; i < count; i++) {
                low = Math.min(low, intervals[i]);
                high = Math.max(high, intervals[i]);
            }

            return high - low <= Math.max(1.0, median(intervals, count) * 0.25);
        }
    }

    private static int median(int[] intervals, int count) {
        int[] copy = Arrays.copyOf(intervals, count);
        Arrays.sort(copy);
        return copy[count / 2];
    }

    public boolean isBlocking() {
        return this.phase == AdaptiveBlockCycle.Phase.BLOCK;
    }

    public AdaptiveBlockCycle.Phase getPhase() {
        return this.phase;
    }

    public String phase() {
        return this.phase.name();
    }

    public boolean allowsAttack() {
        return this.permitted
            && (
                this.phase == AdaptiveBlockCycle.Phase.ATTACK
                    || this.phase == AdaptiveBlockCycle.Phase.IDLE
                    || this.rhythmTiming && this.phase == AdaptiveBlockCycle.Phase.BLOCK && this.getHoldTicks() == 0
            );
    }

    public boolean hasAttackOpportunity() {
        return this.permitted && this.phase == AdaptiveBlockCycle.Phase.ATTACK;
    }

    public int getHoldTicks() {
        return this.phase == AdaptiveBlockCycle.Phase.BLOCK ? (int)Math.max(0L, this.lastStep - this.phaseStart) : 0;
    }

    public int getHoldLimitTicks() {
        return this.holdLimit;
    }

    public int getTrackedThreatCount() {
        return this.threats.size();
    }

    public int getPreventionLedgerSize() {
        return this.preventionLedger.size();
    }

    public double getDamageIntervalTicks() {
        return this.damageCount >= 2 ? median(this.damageIntervals, this.damageCount) : 0.0;
    }

    public String getDebugStatus() {
        return this.phase.name()
            + " | hold "
            + this.getHoldTicks()
            + "/"
            + this.holdLimit
            + "t threats "
            + this.threats.size()
            + " learned "
            + this.learnedCount
            + " restarts "
            + this.restartCount
            + " risk "
            + this.learnedRisk
            + " quiet "
            + this.learnedQuiet
            + " damage-cycle "
            + this.getDamageIntervalTicks()
            + "t";
    }

    public static enum Phase {
        IDLE,
        BLOCK,
        RELEASE,
        ATTACK;
    }

    private static final class PreventionEntry {
        int lastPresent;
        int awaySince = Integer.MIN_VALUE;

        PreventionEntry(int tick) {
            this.lastPresent = tick;
        }
    }

    private static final class Threat {
        final CombatImpactTiming impact = new CombatImpactTiming();
        final int[] intervals = new int[3];
        int count;
        int index;
        int lastSwing = Integer.MIN_VALUE;
        boolean entered;
        boolean fresh;
        long preblockEnd = Long.MIN_VALUE;
        long confirmedEnd = Long.MIN_VALUE;
        long predictionStart = Long.MAX_VALUE;
        long predictionEnd = Long.MIN_VALUE;
        long expectedSwing = Long.MAX_VALUE;

        private Threat() {
        }

        void swing(int tick) {
            if (this.lastSwing != tick) {
                long gap = (long)tick - this.lastSwing;
                if (this.lastSwing != Integer.MIN_VALUE && gap >= 1L && gap <= 40L) {
                    this.intervals[this.index] = (int)gap;
                    this.index = (this.index + 1) % this.intervals.length;
                    this.count = Math.min(this.intervals.length, this.count + 1);
                } else {
                    this.count = this.index = 0;
                }

                this.lastSwing = tick;
                this.impact.swing(tick);
                this.fresh = true;
            }
        }

        void prepare(int tick, int hardHold, int preblockTicks, int padding, double lead, boolean predict) {
            if (!this.entered) {
                this.entered = true;
                int duration = preblockTicks <= 0 ? 0 : Math.min(hardHold, Math.min(3, preblockTicks) + padding);
                this.preblockEnd = (long)tick + duration;
            }

            if (this.fresh) {
                this.fresh = false;
                this.confirmedEnd = (long)this.lastSwing + Math.min(hardHold, 2 + padding);
                this.predictionStart = Long.MAX_VALUE;
                this.predictionEnd = Long.MIN_VALUE;
                this.expectedSwing = Long.MAX_VALUE;
                if (predict && AdaptiveBlockCycle.stable(this.intervals, this.count, 3)) {
                    int interval = AdaptiveBlockCycle.median(this.intervals, this.count);
                    this.expectedSwing = (long)this.lastSwing + interval;
                    int early = (int)Math.ceil(Math.min(lead, (double)Math.max(0, interval - 1)));
                    this.predictionStart = this.expectedSwing - early;
                    this.predictionEnd = this.expectedSwing + 1L + Math.min(1, padding);
                }
            }
        }

        boolean active(int tick, boolean predict) {
            return tick < this.preblockEnd
                || this.lastSwing != Integer.MIN_VALUE && tick >= this.lastSwing && tick < this.confirmedEnd
                || predict && tick >= this.predictionStart && tick < this.predictionEnd;
        }

        boolean urgent(int tick, boolean predict) {
            long age = (long)tick - this.lastSwing;
            return this.lastSwing != Integer.MIN_VALUE && age >= 0L && age <= 1L
                || predict && tick >= this.predictionStart && tick < this.predictionEnd && tick >= this.expectedSwing - 1L;
        }
    }
}
