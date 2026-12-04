package myau.util.rotation.augustus.unoise3;

import java.util.function.BooleanSupplier;
import myau.property.properties.BooleanProperty;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;

public class RotationSilenceController {
    private final BooleanProperty allowForSilence;
    private final BooleanProperty synchronizeSilence;
    private final RandomizedRangeConfig silentInterval;
    private final RandomizedRangeConfig nonSilentInterval;
    private final RandomizedRangeConfig silenceStrength;
    private final RandomizedRangeConfig silenceDecreaseFactor;
    private final BooleanProperty keepTicking;
    private final BooleanProperty shutUp;

    private boolean silentActive = false;
    private double currentDecreaseFactor = 0.0;
    private int remainingIntervalTicks = 0;

    public RotationSilenceController(UNoise3SettingContext parentCtx, boolean isGlobal) {
        UNoise3SettingContext ctx = parentCtx.child("silence");
        PropertyCollector collector = ctx.getCollector();

        if (!isGlobal) {
            this.allowForSilence = collector.addBoolean(ctx.key("enable"), false, ctx.getVisibility());
            this.synchronizeSilence = collector.addBoolean(
                ctx.key("synchronize"),
                true,
                PropertyCollector.and(ctx.getVisibility(), this.allowForSilence::getValue)
            );
        } else {
            this.allowForSilence = null;
            this.synchronizeSilence = null;
        }

        BooleanSupplier detailVis = PropertyCollector.and(
            ctx.getVisibility(),
            () -> isGlobal || (this.allowForSilence.getValue() && !this.synchronizeSilence.getValue())
        );

        this.silentInterval = collector.addRandomizedIntRange(ctx.key("silent-interval-length"), 1, 1, 1, 20, true, detailVis);
        this.nonSilentInterval = collector.addRandomizedIntRange(ctx.key("loud-interval"), 3, 5, 0, 40, true, detailVis);
        this.silenceStrength = collector.addRandomizedFloatRange(ctx.key("strength"), 1.0F, 1.0F, 0.0F, 1.0F, false, detailVis);
        this.silenceDecreaseFactor = collector.addRandomizedFloatRange(ctx.key("decrease-factor"), 0.0F, 0.0F, 0.0F, 1.0F, false, detailVis);
        this.keepTicking = collector.addBoolean(ctx.key("keep-ticking"), true, detailVis);
        this.shutUp = collector.addBoolean(ctx.key("silent-off-target"), false, detailVis);
    }

    public void reset() {
        this.silenceStrength.setLastValue(0.0);
        this.remainingIntervalTicks = this.nonSilentInterval.nextInt(true);
        if (this.remainingIntervalTicks <= 1) {
            this.remainingIntervalTicks = 2;
        }
        this.silentActive = false;
    }

    public boolean shouldSilenceOffTarget(boolean globalValue) {
        return this.synchronizeSilence != null && this.synchronizeSilence.getValue()
            ? globalValue
            : this.shutUp.getValue();
    }

    public boolean shouldKeepTicking(boolean globalValue) {
        return this.synchronizeSilence != null && this.synchronizeSilence.getValue()
            ? globalValue
            : this.keepTicking.getValue();
    }

    public double computeSilenceFactor(double globalFactor) {
        if (this.allowForSilence != null && !this.allowForSilence.getValue()) {
            return 0.0;
        }
        if (this.allowForSilence != null && this.synchronizeSilence.getValue()) {
            return globalFactor;
        }

        if (this.remainingIntervalTicks > 0) {
            this.remainingIntervalTicks--;
        }

        if (this.remainingIntervalTicks == 0) {
            this.silentActive = !this.silentActive;
            boolean enteringSilent = false;
            if (this.silentActive) {
                enteringSilent = true;
            } else {
                this.remainingIntervalTicks = this.nonSilentInterval.nextInt(true);
                if (this.remainingIntervalTicks == 0) {
                    enteringSilent = true;
                    this.silentActive = true;
                }
            }
            if (enteringSilent) {
                this.remainingIntervalTicks = this.silentInterval.nextInt(true);
                this.currentDecreaseFactor = this.silenceDecreaseFactor.nextValue(true);
                this.silenceStrength.nextValue(true);
            }
        }

        if (!this.silentActive) {
            return 0.0;
        }
        int lastLen = Math.max(1, this.silentInterval.getLastIntValue());
        return (1.0 - (double) this.remainingIntervalTicks / (double) lastLen * this.currentDecreaseFactor)
            * this.silenceStrength.getLastValue();
    }
}
