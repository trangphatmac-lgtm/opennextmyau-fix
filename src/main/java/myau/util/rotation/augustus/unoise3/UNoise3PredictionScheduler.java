package myau.util.rotation.augustus.unoise3;

import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;

public class UNoise3PredictionScheduler {
    public final UNoise3MovementFilter movementFilter;

    private final RandomizedRangeConfig reactionTime;
    private final RandomizedRangeConfig timeOffset;
    private final RandomizedRangeConfig predictionFailTicksRange;
    private final RandomizedRangeConfig playerPredictionFailTicksRange;
    private final RandomizedRangeConfig targetPredictionFailTicksRange;
    private final RandomizedRangeConfig inputKnowledgeOffsetRange;
    private final RandomizedRangeConfig inputOffsetRange;
    private final RandomizedRangeConfig lookaheadRange;

    public int lookaheadTicks = 0;
    public int lookaheadEndTick = 0;
    public int baseSnapshotTick = 0;
    public boolean forceRecompute = false;
    public UNoise3PredictionEntry[] yawPredictions;
    public UNoise3PredictionEntry[] pitchPredictions;

    private int reactionDelayTicks = 0;
    private int predictionFailTicks = 0;
    private int playerFailTicks = 0;
    private int targetFailTicks = 0;
    private int inputKnowledgeOffset = 0;
    private int inputOffset = 0;

    public UNoise3PredictionScheduler(UNoise3SettingContext ctx) {
        this.movementFilter = new UNoise3MovementFilter(ctx);
        PropertyCollector collector = ctx.getCollector();
        this.reactionTime = collector.addRandomizedIntRange(ctx.key("reaction-time"), 3, 5, 0, 8, true, ctx.getVisibility());
        this.timeOffset = collector.addRandomizedIntRange(ctx.key("time-offset"), 0, 0, 0, 3, true, ctx.getVisibility());
        this.predictionFailTicksRange = collector.addRandomizedIntRange(ctx.key("prediction-fail-ticks"), 0, 0, -3, 3, true, ctx.getVisibility());
        this.playerPredictionFailTicksRange = collector.addRandomizedIntRange(ctx.key("player-prediction-fail-ticks"), 0, 0, -3, 3, true, ctx.getVisibility());
        this.targetPredictionFailTicksRange = collector.addRandomizedIntRange(ctx.key("target-prediction-fail-ticks"), 0, 0, -3, 3, true, ctx.getVisibility());
        this.inputKnowledgeOffsetRange = collector.addRandomizedIntRange(ctx.key("input-knowledge-offset"), 0, 0, 0, 3, true, ctx.getVisibility());
        this.inputOffsetRange = collector.addRandomizedIntRange(ctx.key("input-offset"), 0, 0, -3, 3, true, ctx.getVisibility());
        this.lookaheadRange = collector.addRandomizedIntRange(ctx.key("lookahead-time"), 0, 0, 0, 3, true, ctx.getVisibility());
    }

    public void updatePredictions(EntityPlayerSP player, EntityLivingBase entity) {
        if (player.ticksExisted - this.baseSnapshotTick >= this.reactionDelayTicks
            || (this.lookaheadTicks > 0 && this.lookaheadEndTick <= player.ticksExisted)
            || this.forceRecompute) {
            this.baseSnapshotTick = player.ticksExisted - this.timeOffset.nextInt(true);
            this.reactionDelayTicks = this.reactionTime.nextInt(true);
            this.predictionFailTicks = this.predictionFailTicksRange.nextInt(true);
            this.playerFailTicks = this.playerPredictionFailTicksRange.nextInt(true);
            this.targetFailTicks = this.targetPredictionFailTicksRange.nextInt(true);
            this.inputKnowledgeOffset = this.inputKnowledgeOffsetRange.nextInt(true);
            this.inputOffset = this.inputOffsetRange.nextInt(true);
            this.lookaheadTicks = this.lookaheadRange.nextInt(true);
            this.lookaheadEndTick = this.lookaheadTicks > 0 ? this.lookaheadTicks + player.ticksExisted : 0;
            this.forceRecompute = false;
        }

        int targetTick = this.lookaheadTicks > 0 ? this.lookaheadEndTick : player.ticksExisted + this.predictionFailTicks;
        int knowTick = player.ticksExisted - this.inputKnowledgeOffset;

        this.yawPredictions = this.movementFilter.predictYawEntries(player, entity, this.baseSnapshotTick, knowTick, this.inputOffset, targetTick);
        this.pitchPredictions = this.movementFilter.predictPitchEntries(player, entity, this.baseSnapshotTick, knowTick, this.inputOffset, targetTick);

        this.predictionFailTicks = decrementTowardZero(this.predictionFailTicks);
        this.playerFailTicks = decrementTowardZero(this.playerFailTicks);
        this.targetFailTicks = decrementTowardZero(this.targetFailTicks);
    }

    private static int decrementTowardZero(int v) {
        return (int) (Math.signum((float) v) * (float) (Math.abs(v) - 1));
    }

    public void resetSnapshotTick(int currentTick) {
        this.baseSnapshotTick = currentTick - this.timeOffset.nextInt(true);
    }
}
