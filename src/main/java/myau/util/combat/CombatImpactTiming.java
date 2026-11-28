package myau.util.combat;

import java.util.Arrays;

public final class CombatImpactTiming {
    private static final int NONE = Integer.MIN_VALUE;
    private final int[] swings = new int[5];
    private final int[] damages = new int[5];
    private int lastSwing = Integer.MIN_VALUE;
    private int lastDamage = Integer.MIN_VALUE;
    private int swingCount;
    private int swingIndex;
    private int damageCount;
    private int damageIndex;
    private final int[] episodes = new int[4];
    private int episodeStart = Integer.MIN_VALUE;
    private int episodeCount;
    private int episodeIndex;
    private int preparedEpisode = Integer.MIN_VALUE;
    private boolean forecastReady;
    private double expectedRestart;
    private double forecastStart;
    private double forecastEnd;

    public void swing(int tick) {
        if (this.lastSwing != tick) {
            long interval = (long)tick - this.lastSwing;
            boolean resumed = this.swingCount >= 2 && this.lastSwing != Integer.MIN_VALUE && interval > Math.max(4, median(this.swings, this.swingCount) * 2 + 2);
            if (this.lastSwing == Integer.MIN_VALUE || interval < 0L || interval > 40L) {
                this.swingCount = this.swingIndex = this.damageCount = this.damageIndex = this.episodeCount = this.episodeIndex = 0;
                this.lastDamage = Integer.MIN_VALUE;
                this.episodeStart = tick;
                this.preparedEpisode = Integer.MIN_VALUE;
                this.forecastReady = false;
            } else if (resumed) {
                long length = (long)tick - this.episodeStart;
                if (length >= 8L && length <= 120L) {
                    this.episodes[this.episodeIndex++ % this.episodes.length] = (int)length;
                    this.episodeCount = Math.min(this.episodes.length, this.episodeCount + 1);
                } else {
                    this.episodeCount = this.episodeIndex = 0;
                }

                this.episodeStart = tick;
            } else {
                this.swings[this.swingIndex++ % this.swings.length] = (int)interval;
                this.swingCount = Math.min(this.swings.length, this.swingCount + 1);
            }

            this.lastSwing = tick;
        }
    }

    public void damage(int tick) {
        if (this.lastSwing != Integer.MIN_VALUE && (long)tick - this.lastSwing >= 0L && (long)tick - this.lastSwing <= 3L && this.lastDamage != tick) {
            long interval = (long)tick - this.lastDamage;
            if (this.lastDamage != Integer.MIN_VALUE && this.lastDamage >= this.episodeStart && interval >= 2L && interval <= 40L) {
                this.damages[this.damageIndex++ % this.damages.length] = (int)interval;
                this.damageCount = Math.min(this.damages.length, this.damageCount + 1);
            } else if (this.lastDamage == Integer.MIN_VALUE || this.lastDamage >= this.episodeStart) {
                this.damageCount = this.damageIndex = 0;
            }

            this.lastDamage = tick;
        }
    }

    public boolean reliable(int tick) {
        if (this.damageCount >= 2
            && this.swingCount >= 2
            && this.lastSwing != Integer.MIN_VALUE
            && this.lastDamage != Integer.MIN_VALUE
            && this.lastDamage >= this.episodeStart) {
            int period = median(this.damages, this.damageCount);
            int spread = spread(this.damages, this.damageCount);
            int swing = median(this.swings, this.swingCount);
            int expiry = Math.max(4, Math.min(20, swing * 2 + 2));
            return spread <= Math.max(2, period / 5)
                && tick >= this.lastSwing
                && (long)tick - this.lastSwing <= expiry
                && tick >= this.lastDamage
                && (long)tick - this.lastDamage <= period + 3;
        } else {
            return false;
        }
    }

    public boolean provisionalRisk(int tick, double rttTicks, double jitterTicks) {
        if (this.lastDamage != Integer.MIN_VALUE
            && this.lastSwing != Integer.MIN_VALUE
            && this.lastDamage >= this.episodeStart
            && tick >= this.lastDamage
            && tick >= this.lastSwing
            && (long)tick - this.lastDamage <= 14L
            && (long)tick - this.lastSwing <= 4L) {
            double until = this.lastDamage + 10.0 - clamp(rttTicks, 12.0) - tick;
            return until >= -2.0 - clamp(jitterTicks, 1.5) && until <= 3.0 + clamp(jitterTicks, 2.0);
        } else {
            return false;
        }
    }

    public void prepareEpisodeForecast(double rttTicks, double jitterTicks) {
        if (this.preparedEpisode != this.episodeStart) {
            this.preparedEpisode = this.episodeStart;
            this.forecastReady = false;
            if (this.episodeCount >= 2 && this.episodeStart != Integer.MIN_VALUE) {
                double period = mean(this.episodes, this.episodeCount);
                if (!(spread(this.episodes, this.episodeCount) > Math.max(3.0, period * 0.12))) {
                    this.expectedRestart = this.episodeStart + period;
                    double command = this.expectedRestart - clamp(rttTicks, 12.0);
                    this.forecastStart = command - 2.5 - clamp(jitterTicks, 2.0);
                    this.forecastEnd = command + 1.5 + clamp(jitterTicks, 1.5);
                    this.forecastReady = true;
                }
            }
        }
    }

    public boolean episodeRisk(int tick) {
        if (this.forecastReady && this.lastSwing != Integer.MIN_VALUE && tick >= this.lastSwing) {
            return !(this.expectedRestart - this.lastSwing > 24.0) && (long)tick - this.lastSwing >= 4L
                ? tick >= this.forecastStart && tick <= this.forecastEnd
                : false;
        } else {
            return false;
        }
    }

    public boolean risk(int commandTick, double rttTicks, double jitterTicks) {
        double period = mean(this.damages, this.damageCount);
        if (period <= 0.0) {
            return true;
        } else {
            double phase = positiveMod(commandTick + clamp(rttTicks, 12.0) - this.lastDamage, period);
            double before = Math.min(period * 0.4, 2.5 + clamp(jitterTicks, 2.0));
            double after = Math.min(3.0, 1.5 + clamp(jitterTicks, 1.5));
            return phase >= period - before || phase <= after;
        }
    }

    public boolean quietFor(int commandTick, int ticks, double rttTicks, double jitterTicks) {
        for (int offset = 0; offset <= Math.max(0, ticks); offset++) {
            if (this.risk(commandTick + offset, rttTicks, jitterTicks)) {
                return false;
            }
        }

        return true;
    }

    public int period() {
        return this.damageCount >= 2 ? median(this.damages, this.damageCount) : 0;
    }

    private static double mean(int[] values, int count) {
        double sum = 0.0;

        for (int i = 0; i < count; i++) {
            sum += values[i];
        }

        return count == 0 ? 0.0 : sum / count;
    }

    private static double positiveMod(double value, double period) {
        return (value % period + period) % period;
    }

    private static double clamp(double value, double max) {
        return Double.isNaN(value) ? 0.0 : Math.max(0.0, Math.min(max, value));
    }

    private static int median(int[] values, int count) {
        if (count == 0) {
            return 0;
        } else {
            int[] copy = Arrays.copyOf(values, count);
            Arrays.sort(copy);
            return copy[count / 2];
        }
    }

    private static int spread(int[] values, int count) {
        int min = Integer.MAX_VALUE;
        int max = 0;

        for (int i = 0; i < count; i++) {
            min = Math.min(min, values[i]);
            max = Math.max(max, values[i]);
        }

        return max - min;
    }
}
