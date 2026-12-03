package myau.module.modules.scaffold2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import myau.Myau;
import myau.mixin.IAccessorEntityLivingBase;
import myau.module.modules.NoSlow;
import myau.module.modules.Timer;
import myau.util.PacketUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;

public final class Scaffold2Extras {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private Scaffold2Extras() {
    }

    public static boolean willJumpThisTick(boolean inputJump) {
        if (mc.thePlayer == null || !inputJump || !mc.thePlayer.onGround) {
            return false;
        }
        if (mc.thePlayer.isInWater() || mc.thePlayer.isInLava()) {
            return false;
        }
        return ((IAccessorEntityLivingBase) mc.thePlayer).getJumpTicks() <= 1;
    }

    public static final class EdgeSafetyAction {
        public static final EdgeSafetyAction NONE = new EdgeSafetyAction(false, 0, false, false);

        public final boolean jump;
        public final int sneakTime;
        public final boolean stopInput;
        public final boolean stepBack;

        public EdgeSafetyAction(boolean jump, int sneakTime, boolean stopInput, boolean stepBack) {
            this.jump = jump;
            this.sneakTime = sneakTime;
            this.stopInput = stopInput;
            this.stepBack = stepBack;
        }
    }

    @FunctionalInterface
    public interface EdgeSafetyProvider {
        EdgeSafetyAction checkEdge(PlacementEngine.BlockPlacement target, RotationSystem.Rotation currentRot);
    }

    public static EdgeSafetyAction evaluateEdgeSafety(
        PlacementEngine.BlockPlacement target,
        RotationSystem.Rotation rot,
        EdgeSafetyProvider provider,
        boolean clutchEnabled,
        float clutchSpeed,
        RotationSystem.SmootherConfig smootherConfig,
        RotationSystem.ScaffoldRotationManager rotMgr,
        int blockCount
    ) {
        if (PlayerSimulation.isCloseToEdge(mc.thePlayer)) {
            int ticksNeeded = clutchEnabled
                ? (int) Math.ceil(rotMgr.getServerRotation().angleTo(rot) / Math.max(1.0F, clutchSpeed))
                : RotationSystem.estimateTicksToTarget(smootherConfig, rotMgr, rotMgr.getServerRotation(), rot);
            boolean outOfBlocks = blockCount <= 0;
            if (outOfBlocks || ticksNeeded >= 1) {
                return new EdgeSafetyAction(false, Math.max(1, ticksNeeded), false, false);
            }
        }
        if (provider == null) {
            return EdgeSafetyAction.NONE;
        }
        EdgeSafetyAction action = provider.checkEdge(target, rot);
        return action != null ? action : EdgeSafetyAction.NONE;
    }

    public static final class PredictionController {
        private static final int MAX_HISTORY = 4;
        private final ArrayDeque<Vec3> offsets = new ArrayDeque<>(5);

        public void reset() {
            this.offsets.clear();
        }

        public Vec3 findPredictedEdge(Geometry.Line line) {
            Vec3 base = VecMath.add(line.nearestPointTo(PlayerSimulation.getPosition(mc.thePlayer)), 0.0, -0.1, 0.0);
            Vec3 edge = MoveInput.findEdgePoint(base, VecMath.add(base, VecMath.withLength(line.direction, 3.0)));
            return edge == null ? null : VecMath.withY(edge, mc.thePlayer.posY);
        }

        public Vec3 predictPosition(
            Geometry.Line line,
            boolean enabled,
            float backoff,
            float cutoffDist,
            int warmupPlacements,
            BridgeLineTracker tracker
        ) {
            if (line == null || !enabled) {
                return null;
            }
            if (PlayerSimulation.isCloseToEdge(mc.thePlayer, cutoffDist)) {
                return null;
            }
            Vec3 edge = this.findPredictedEdge(line);
            if (edge == null) {
                return null;
            }
            Vec3 playerPos = PlayerSimulation.getPosition(mc.thePlayer);
            Vec3 toEdge = VecMath.sub(edge, playerPos);
            if (toEdge.dotProduct(line.direction) <= 0.0) {
                return null;
            }
            Vec3 backedOff = backoff <= 0.0F ? edge : VecMath.sub(edge, VecMath.withLength(line.direction, backoff));
            if (this.offsets.isEmpty()) {
                Vec3 onLine = line.nearestPointTo(playerPos);
                Vec3 lateral = VecMath.withY(VecMath.sub(playerPos, onLine), 0.0);
                return VecMath.add(backedOff, lateral);
            }
            Vec3 avgOffset = VecMath.average(this.offsets);
            float angle = (float) Math.atan2(line.direction.zCoord, line.direction.xCoord);
            Vec3 learned = VecMath.add(edge, avgOffset.rotateYaw(-angle));
            double weight = warmupPlacements <= 0 ? 1.0 : VecMath.clamp((double) this.offsets.size() / warmupPlacements, 0.0, 1.0);
            return VecMath.lerp(backedOff, learned, weight);
        }

        public void recordPlacement(Geometry.Line line, Vec3 edgeBeforePlace, boolean enabled) {
            if (line == null || !enabled || edgeBeforePlace == null) {
                return;
            }
            float angle = (float) Math.atan2(line.direction.zCoord, line.direction.xCoord);
            Vec3 rel = VecMath.sub(PlayerSimulation.getPosition(mc.thePlayer), edgeBeforePlace).rotateYaw(angle);
            this.offsets.addLast(rel);
            if (this.offsets.size() > MAX_HISTORY) {
                this.offsets.removeFirst();
            }
        }
    }

    public static final class SprintControlController {
        private static final long BLINK_TIMEOUT_MS = 329L;

        private final RotationSystem.RotationJitter jitter = new RotationSystem.RotationJitter();
        private final List<Packet<?>> blinkQueue = new CopyOnWriteArrayList<>();
        private boolean placedThisTick = false;
        private boolean blinking = false;
        private boolean flushing = false;
        private long blinkStartMs = 0L;

        public void onEnable() {
            this.placedThisTick = false;
            this.clearBlink();
        }

        public void onDisable() {
            this.flushBlink();
        }

        public void onWorldLoad() {
            this.clearBlink();
        }

        public void onBlockPlaced() {
            this.placedThisTick = true;
        }

        public void onTickStart() {
            if (this.placedThisTick) {
                this.placedThisTick = false;
            }
            if (this.blinking && mc.thePlayer != null
                && (mc.thePlayer.onGround || System.currentTimeMillis() - this.blinkStartMs > BLINK_TIMEOUT_MS)) {
                this.flushBlink();
            }
        }

        public void onJump(boolean enabled, int mode, boolean blinkJump) {
            if (enabled && mode == 5 && blinkJump && mc.thePlayer != null && PlayerSimulation.isMovingInput(mc.thePlayer)) {
                this.flushBlink();
                this.blinking = true;
                this.blinkStartMs = System.currentTimeMillis();
            }
        }

        public boolean onSendPacket(Packet<?> packet, boolean cancelled) {
            if (this.flushing || cancelled || !this.blinking) {
                return false;
            }
            if (packet instanceof C08PacketPlayerBlockPlacement) {
                this.flushBlink();
                return false;
            }
            this.blinkQueue.add(packet);
            return true;
        }

        public void onReceivePacket(Packet<?> packet, boolean cancelled) {
            if (!this.flushing && !cancelled && packet instanceof S08PacketPlayerPosLook) {
                this.flushBlink();
            }
        }

        public RotationSystem.Rotation onMovementInputKeepY(
            boolean enabled,
            int mode,
            int jumpForwardChance,
            float maxFlick,
            float rotationVariance,
            MoveInput.DirectionalInput input,
            boolean inputJump,
            RotationSystem.ScaffoldRotationManager rotMgr
        ) {
            if (!enabled || mode != 5 || mc.thePlayer == null || this.placedThisTick) {
                return null;
            }
            if (!input.isMoving() || !willJumpThisTick(inputJump)) {
                return null;
            }
            RotationSystem.RotationPlan plan = rotMgr.getEffectivePlan();
            if (plan == null || plan.movementCorrection == RotationSystem.MovementCorrection.OFF) {
                return null;
            }
            if (ThreadLocalRandom.current().nextInt(100) >= jumpForwardChance) {
                return null;
            }
            float moveYaw = PlayerSimulation.getDirectionYaw(mc.thePlayer, input);
            RotationSystem.Rotation cur = rotMgr.getCurrentRotation();
            if (cur == null) {
                cur = RotationSystem.fromEntity(mc.thePlayer);
            }
            if (Math.abs(RotationSystem.angleDiff(moveYaw, cur.yaw)) > maxFlick) {
                return null;
            }
            float pitch = (float) ThreadLocalRandom.current().nextDouble(60.0, 70.0);
            float yaw = this.jitter.apply(moveYaw, rotationVariance);
            RotationSystem.Rotation snapped = new RotationSystem.Rotation(yaw, pitch).normalize(rotMgr);
            rotMgr.setCurrentRotation(snapped);
            return snapped;
        }

        public void applySprintState(boolean enabled, int mode, MoveInput.DirectionalInput input) {
            if (!enabled || mc.thePlayer == null) {
                return;
            }
            switch (mode) {
                case 1: // FORCE_SPRINT
                    if (input.isMoving()) {
                        mc.thePlayer.setSprinting(true);
                    }
                    break;
                case 2: // FORCE_NO_SPRINT
                    mc.thePlayer.setSprinting(false);
                    break;
                case 3: // NO_SPRINT_ON_PLACE
                    if (this.placedThisTick && !willJumpThisTick(mc.thePlayer.movementInput.jump)) {
                        mc.thePlayer.setSprinting(false);
                    }
                    break;
                case 4: // NO_SPRINT_ON_GROUND
                    mc.thePlayer.setSprinting(!mc.thePlayer.onGround);
                    break;
                case 5: // KEEP_Y
                    if (!input.isMoving()) {
                        return;
                    }
                    if (this.placedThisTick && !willJumpThisTick(mc.thePlayer.movementInput.jump)) {
                        mc.thePlayer.setSprinting(false);
                        return;
                    }
                    float minForward = 0.8F;
                    if (Myau.moduleManager != null) {
                        NoSlow noSlow = (NoSlow) Myau.moduleManager.modules.get(NoSlow.class);
                        if (noSlow != null && noSlow.isEnabled() && noSlow.isAnyActive()) {
                            minForward = 0.1F;
                        }
                    }
                    if (mc.thePlayer.movementInput.moveForward >= minForward) {
                        mc.thePlayer.setSprinting(true);
                    }
                    break;
                default:
                    break;
            }
        }

        private void clearBlink() {
            this.blinking = false;
            this.flushing = false;
            this.blinkQueue.clear();
        }

        public void flushBlink() {
            this.blinking = false;
            if (this.blinkQueue.isEmpty()) {
                return;
            }
            List<Packet<?>> batch = new ArrayList<>(this.blinkQueue);
            this.blinkQueue.clear();
            if (mc.getNetHandler() != null) {
                this.flushing = true;
                try {
                    for (Packet<?> p : batch) {
                        PacketUtil.sendPacketNoEvent(p);
                    }
                } finally {
                    this.flushing = false;
                }
            }
        }
    }

    public static final class ClutchController {
        public static final double CLUTCH_REACH = 4.5;
        public static final double ESSENTIAL_STUCK_REACH = 5.0;
        private static final int TIMER_MODE_HYPIXEL = 1;

        private boolean clutchActive = false;
        private boolean stuckActive = false;
        private boolean stuckTimedOut = false;
        private long accumulatedStuckNanos = 0L;
        private long lastFreezeTickNanos = 0L;
        private boolean savedTimerEnabled = false;
        private int savedTimerMode = 0;

        public boolean isClutchActive() {
            return this.clutchActive;
        }

        public boolean isStuckActive() {
            return this.stuckActive;
        }

        public void reset() {
            this.clutchActive = false;
            this.stuckActive = false;
            this.stuckTimedOut = false;
            this.accumulatedStuckNanos = 0L;
            this.lastFreezeTickNanos = 0L;
        }

        private static Timer getTimerModule() {
            if (Myau.moduleManager == null) {
                return null;
            }
            return (Timer) Myau.moduleManager.modules.get(Timer.class);
        }

        public static boolean hasPlaceableBlockInRange(
            PlacementEngine.BlockPlacement target,
            int availableBlockCount,
            double maxReach
        ) {
            if (mc.thePlayer == null || target == null || availableBlockCount <= 0) {
                return false;
            }
            Vec3 eyePos = mc.thePlayer.getPositionEyes(1.0F);
            return VecMath.distanceToSqr(eyePos, target.getFaceHitVec()) <= maxReach * maxReach;
        }

        public static boolean hasPlaceableBlockInRange(PlacementEngine.BlockPlacement target, int availableBlockCount) {
            return hasPlaceableBlockInRange(target, availableBlockCount, CLUTCH_REACH);
        }

        public static boolean isClutching(
            boolean clutchActive,
            boolean enabled,
            float clutchDistance,
            int eyeTicks,
            int heightTicks,
            PlacementEngine.BlockPlacement placement,
            RotationSystem.Rotation target,
            RotationSystem.ScaffoldRotationManager rotMgr
        ) {
            if (!enabled || mc.thePlayer == null || target == null) {
                return false;
            }
            if (clutchActive) {
                return true;
            }
            BlockPos supportPos = placement != null ? placement.interactedBlockPos : null;
            return PlayerSimulation.isCloseToEdge(mc.thePlayer, clutchDistance)
                || (supportPos != null
                    && PlayerSimulation.isPredictedClutchDanger(mc.thePlayer, eyeTicks, heightTicks, supportPos, CLUTCH_REACH));
        }

        public static RotationSystem.RotationPlan wrapPlan(
            RotationSystem.RotationPlan plan,
            final ClutchController controller,
            final boolean enabled,
            final float clutchSpeed,
            final float clutchDistance,
            final int eyeTicks,
            final int heightTicks,
            final PlacementEngine.BlockPlacement placement,
            final RotationSystem.ScaffoldRotationManager rotMgr
        ) {
            if (!enabled) {
                return plan;
            }
            final List<RotationSystem.RotationModifier> orig = plan.modifiers;
            return RotationSystem.wrapWithModifier(plan, (p, current, target) -> {
                boolean active = controller != null && controller.isClutchActive();
                if (isClutching(active, true, clutchDistance, eyeTicks, heightTicks, placement, target, rotMgr)) {
                    float dist = current.angleTo(target);
                    float step = Math.min(clutchSpeed, dist);
                    RotationSystem.Rotation clutchOut = current.towards(target, step, step);
                    if (clutchSpeed < 180.0F && !orig.isEmpty() && clutchOut.angleTo(target) > 0.01F) {
                        RotationSystem.Rotation normalOut = target;
                        for (RotationSystem.RotationModifier mod : orig) {
                            normalOut = mod.apply(p, current, normalOut);
                        }
                        if (normalOut.angleTo(target) < clutchOut.angleTo(target)) {
                            return normalOut;
                        }
                    }
                    return clutchOut;
                }
                RotationSystem.Rotation out = target;
                for (RotationSystem.RotationModifier mod : orig) {
                    out = mod.apply(p, current, out);
                }
                return out;
            });
        }

        private boolean shouldUseStuck(
            boolean clutchStuckEnabled,
            boolean onlyStuckInEssential,
            PlacementEngine.BlockPlacement placement,
            int availableBlockCount
        ) {
            if (!clutchStuckEnabled) {
                return false;
            }
            if (!onlyStuckInEssential) {
                return true;
            }
            return hasPlaceableBlockInRange(placement, availableBlockCount, ESSENTIAL_STUCK_REACH);
        }

        public boolean update(
            boolean clutchEnabled,
            boolean clutchStuckEnabled,
            boolean onlyStuckInEssential,
            int eyeTicks,
            int heightTicks,
            float groundDistance,
            float stuckTimeSeconds,
            PlacementEngine.BlockPlacement placement,
            int availableBlockCount
        ) {
            if (!clutchEnabled || mc.thePlayer == null || mc.theWorld == null || availableBlockCount <= 0) {
                this.stopClutch(true);
                this.stuckTimedOut = false;
                return false;
            }

            boolean groundBeyond = PlayerSimulation.isGroundBeyondDistance(mc.thePlayer, groundDistance);
            if (!groundBeyond) {
                this.stopClutch(true);
                this.stuckTimedOut = false;
                return false;
            }

            long now = System.nanoTime();
            long maxStuckNanos = (long) (stuckTimeSeconds * 1_000_000_000.0);

            if (this.clutchActive) {
                if (clutchStuckEnabled) {
                    if (this.stuckActive) {
                        this.accumulatedStuckNanos += Math.max(0L, now - this.lastFreezeTickNanos);
                        this.lastFreezeTickNanos = now;
                        if (this.accumulatedStuckNanos >= maxStuckNanos) {
                            this.stopClutch(true);
                            this.stuckTimedOut = true;
                            return false;
                        }
                    }
                    if (this.shouldUseStuck(true, onlyStuckInEssential, placement, availableBlockCount)) {
                        if (!this.stuckActive) {
                            this.startStuck(now);
                        } else {
                            this.ensureTimerHypixelMode();
                        }
                    } else {
                        this.stopStuck(true);
                    }
                } else {
                    this.stopStuck(true);
                }
                return true;
            }

            if (!this.stuckTimedOut) {
                BlockPos supportPos = placement != null ? placement.interactedBlockPos : null;
                boolean danger = PlayerSimulation.isPredictedClutchDanger(
                    mc.thePlayer,
                    eyeTicks,
                    heightTicks,
                    supportPos,
                    CLUTCH_REACH
                );
                if (danger) {
                    this.clutchActive = true;
                    this.accumulatedStuckNanos = 0L;
                    this.lastFreezeTickNanos = now;
                    if (this.shouldUseStuck(clutchStuckEnabled, onlyStuckInEssential, placement, availableBlockCount)) {
                        this.startStuck(now);
                    }
                    return true;
                }
            }

            return false;
        }

        private void startStuck(long nowNanos) {
            Timer timer = getTimerModule();
            if (timer == null) {
                return;
            }
            this.savedTimerEnabled = timer.isEnabled();
            this.savedTimerMode = timer.mode.getValue();
            this.lastFreezeTickNanos = nowNanos;
            this.stuckActive = true;
            this.ensureTimerHypixelMode();
        }

        private void ensureTimerHypixelMode() {
            Timer timer = getTimerModule();
            if (timer == null) {
                return;
            }
            if (timer.mode.getValue() != TIMER_MODE_HYPIXEL) {
                timer.mode.setValue(TIMER_MODE_HYPIXEL);
            }
            if (!timer.isEnabled()) {
                Myau.moduleManager.setModuleEnabled(timer, true, true);
            }
        }

        public void stopClutch(boolean restoreTimerState) {
            this.clutchActive = false;
            this.accumulatedStuckNanos = 0L;
            this.lastFreezeTickNanos = 0L;
            this.stopStuck(restoreTimerState);
        }

        public void stopStuck(boolean restoreTimerState) {
            if (!this.stuckActive) {
                return;
            }
            this.stuckActive = false;
            Timer timer = getTimerModule();
            if (timer != null) {
                boolean shouldRemainEnabled = restoreTimerState && this.savedTimerEnabled;
                if (!shouldRemainEnabled && timer.isEnabled()) {
                    Myau.moduleManager.setModuleEnabled(timer, false, true);
                }
                if (timer.mode.getValue() != this.savedTimerMode) {
                    timer.mode.setValue(this.savedTimerMode);
                }
                if (shouldRemainEnabled && !timer.isEnabled()) {
                    Myau.moduleManager.setModuleEnabled(timer, true, true);
                }
            }
            this.savedTimerEnabled = false;
            this.savedTimerMode = 0;
        }
    }

    public static final class SafeWalkOnEdgeController {
        private int keepTicks = 0;
        private int sneakTicks = 0;
        private double rolledDistance = 0.1;
        private Vec3 lastSafeBlockCenter = null;

        public void reset(float distMin, float distMax) {
            this.lastSafeBlockCenter = null;
            this.keepTicks = 0;
            this.sneakTicks = 0;
            this.rolledDistance = RotationSystem.randomDouble(distMin, distMax);
        }

        public static final class InputMutation {
            public MoveInput.DirectionalInput input;
            public boolean jump;
            public boolean sneak;

            public InputMutation(MoveInput.DirectionalInput input, boolean jump, boolean sneak) {
                this.input = input;
                this.jump = jump;
                this.sneak = sneak;
            }
        }

        public void onMovementInput(
            InputMutation mut,
            float distMin,
            float distMax,
            int keepMin,
            int keepMax,
            int mode, // 0=STOP, 1=INVERT, 2=CENTER
            int sneakMin,
            int sneakMax,
            boolean jumpOnEdge,
            boolean safeWalkClipActive
        ) {
            if (mc.thePlayer == null) {
                return;
            }
            boolean onGroundNotSneaking = mc.thePlayer.onGround && !mut.sneak;
            if (onGroundNotSneaking && PlayerSimulation.isCloseToEdge(
                mc.thePlayer,
                mut.input,
                Math.min(PlayerSimulation.getHorizontalSpeed(mc.thePlayer), this.rolledDistance)
            )) {
                boolean returningToSafe = false;
                if (this.lastSafeBlockCenter != null) {
                    PlayerSimulation.SimulationSnapshot next = PlayerSimulation.getLocalCache(safeWalkClipActive).getSnapshot(1);
                    double curDistSq = VecMath.horizontalDistanceSqr(
                        VecMath.sub(this.lastSafeBlockCenter, PlayerSimulation.getPosition(mc.thePlayer))
                    );
                    double nextDistSq = VecMath.horizontalDistanceSqr(
                        VecMath.sub(this.lastSafeBlockCenter, next.pos)
                    );
                    if (nextDistSq <= curDistSq) {
                        returningToSafe = true;
                    }
                }
                if (!returningToSafe) {
                    if (this.keepTicks == 0) {
                        this.rolledDistance = RotationSystem.randomDouble(distMin, distMax);
                        this.keepTicks = RotationSystem.randomInt(keepMin, keepMax);
                    }
                    if (this.sneakTicks == 0) {
                        this.sneakTicks = RotationSystem.randomInt(sneakMin, sneakMax);
                    }
                } else {
                    return;
                }
            }

            if (this.keepTicks > 0) {
                this.keepTicks--;
                if (mode == 1) { // INVERT
                    mut.input = mut.input.invert();
                    mut.jump = false;
                } else if (mode == 2 || PlayerSimulation.getHorizontalSpeed(mc.thePlayer) > 0.05) { // CENTER or fast
                    Vec3 safe = this.lastSafeBlockCenter != null
                        ? this.lastSafeBlockCenter
                        : VecMath.atBottomCenterOf(new BlockPos(mc.thePlayer));
                    float relYaw = MoveInput.relativeYawFromVec(
                        VecMath.sub(safe, PlayerSimulation.getPosition(mc.thePlayer)),
                        mc.thePlayer.rotationYaw
                    );
                    mut.input = MoveInput.applyAngleToInput(MoveInput.NONE, relYaw, 20.0F);
                } else if (mode == 0) { // STOP
                    mut.input = MoveInput.NONE;
                    mut.jump = false;
                }
                if (jumpOnEdge) {
                    mut.jump = true;
                }
            }

            if (this.sneakTicks > 0) {
                this.sneakTicks--;
                mut.sneak = true;
            }

            Vec3 curBlockCenter = VecMath.atBottomCenterOf(new BlockPos(mc.thePlayer));
            if (!PlayerSimulation.isOverAir(mc.thePlayer, curBlockCenter)) {
                this.lastSafeBlockCenter = curBlockCenter;
            }
        }
    }

    public static final class SneakController {
        private int placedSinceSneak = 0;
        private int blocksBetweenSneaks = 0;
        private double edgeDist = 0.01;

        public void reset(int blocksMin, int blocksMax, float distMin, float distMax) {
            this.placedSinceSneak = 0;
            this.blocksBetweenSneaks = RotationSystem.randomInt(blocksMin, blocksMax);
            this.edgeDist = RotationSystem.randomDouble(distMin, distMax);
        }

        public void onBlockPlaced(boolean enabled, int blocksMin, int blocksMax, float distMin, float distMax) {
            if (!enabled) {
                return;
            }
            this.placedSinceSneak++;
            if (this.placedSinceSneak > this.blocksBetweenSneaks) {
                this.placedSinceSneak = 0;
                this.blocksBetweenSneaks = RotationSystem.randomInt(blocksMin, blocksMax);
                this.edgeDist = RotationSystem.randomDouble(distMin, distMax);
            }
        }

        public boolean shouldSneak(boolean enabled, boolean onlyOnGround, boolean downBridging, MoveInput.DirectionalInput input) {
            if (!enabled || mc.thePlayer == null || downBridging) {
                return false;
            }
            if (!mc.thePlayer.onGround && onlyOnGround) {
                return false;
            }
            boolean eligible = !mc.thePlayer.capabilities.isFlying && this.placedSinceSneak == 0;
            return eligible && PlayerSimulation.isCloseToEdge(mc.thePlayer, input, this.edgeDist);
        }
    }

    public static final class TellyController {
        private int groundTicks = 0;
        private int jumpDelay = 0;

        public void reset(int delayMin, int delayMax) {
            this.groundTicks = 0;
            this.jumpDelay = RotationSystem.randomInt(delayMin, delayMax);
        }

        public void onTick(boolean enabled) {
            if (enabled && mc.thePlayer != null && mc.thePlayer.onGround) {
                this.groundTicks++;
            }
        }

        public void onJump(boolean enabled, int delayMin, int delayMax) {
            if (enabled) {
                this.groundTicks = 0;
                this.jumpDelay = RotationSystem.randomInt(delayMin, delayMax);
            }
        }

        public boolean isStraightAimTick(int straightTicks) {
            return PlayerSimulation.getAirTicks() <= straightTicks && this.groundTicks >= this.jumpDelay;
        }

        public boolean shouldAutoJump(
            boolean enabled,
            int jumpAimMode, // 0=REVERSE (Look down), 1=RESET (Free look)
            int straightTicks,
            int blockCount,
            RotationSystem.ScaffoldRotationManager rotMgr
        ) {
            if (!enabled || mc.thePlayer == null) {
                return false;
            }
            if (!PlayerSimulation.isMovingInput(mc.thePlayer) || blockCount <= 0 || !mc.thePlayer.onGround) {
                return false;
            }
            if (jumpAimMode == 0) {
                return true;
            }
            boolean aimReady = rotMgr.getCurrentRotation() == null || straightTicks == 0;
            return aimReady && this.groundTicks >= this.jumpDelay;
        }
    }

    public static final class StabilizeMovementController {
        public static MoveInput.DirectionalInput stabilize(
            boolean enabled,
            MoveInput.DirectionalInput input,
            boolean inputJump,
            Geometry.Line bridgeLine
        ) {
            if (!enabled || mc.thePlayer == null || bridgeLine == null) {
                return input;
            }
            if (inputJump && mc.thePlayer.onGround) {
                return input;
            }
            Vec3 playerPos = PlayerSimulation.getPosition(mc.thePlayer);
            Vec3 onLine = bridgeLine.nearestPointTo(playerPos);
            Vec3 toLine = VecMath.sub(onLine, playerPos);
            Vec3 horizVel = VecMath.withY(PlayerSimulation.getVelocity(mc.thePlayer), 0.0);
            boolean movingTowardLine = toLine.dotProduct(horizVel) > 0.0;
            double threshold = movingTowardLine ? 0.075 : 0.2;
            if (VecMath.distanceToSqr(onLine, playerPos) < threshold * threshold) {
                return input;
            }
            float relYaw = MoveInput.relativeYawFromVec(toLine, mc.thePlayer.rotationYaw);
            MoveInput.DirectionalInput corr = MoveInput.applyAngleToInput(MoveInput.NONE, relYaw, 0.0F);
            boolean hasFB = input.forwards || input.backwards;
            boolean hasLR = input.left || input.right;
            return new MoveInput.DirectionalInput(
                hasFB ? input.forwards : corr.forwards,
                hasFB ? input.backwards : corr.backwards,
                hasLR ? input.left : corr.left,
                hasLR ? input.right : corr.right
            );
        }
    }

    public static final class StrafeController {
        private int movingTicks = 0;

        public void onEnable() {
            this.movingTicks = 0;
        }

        public void onDisable(boolean enabled, boolean hypixel) {
            if (enabled && hypixel && mc.thePlayer != null) {
                PlayerSimulation.setVelocity(
                    mc.thePlayer,
                    VecMath.multiply(PlayerSimulation.getVelocity(mc.thePlayer), 0.5, 1.0, 0.5)
                );
            }
        }

        public void onTick(boolean enabled, boolean onlyOnGround, boolean hypixel, float speed) {
            if (!enabled || mc.thePlayer == null) {
                return;
            }
            if (PlayerSimulation.isMovingInput(mc.thePlayer)) {
                this.movingTicks++;
            } else {
                this.movingTicks = 0;
            }
            if (onlyOnGround && !mc.thePlayer.onGround) {
                return;
            }
            if (hypixel) {
                double s = 0.207;
                PotionEffect eff = mc.thePlayer.getActivePotionEffect(Potion.moveSpeed);
                if (eff != null && eff.getAmplifier() >= 0) {
                    s = 0.295;
                }
                if (mc.thePlayer.ticksExisted % 20 == 0 || this.movingTicks <= 7) {
                    s = 0.09800000190734863;
                }
                PlayerSimulation.setVelocity(
                    mc.thePlayer,
                    PlayerSimulation.withStrafe(PlayerSimulation.getVelocity(mc.thePlayer), s)
                );
            } else {
                PlayerSimulation.setVelocity(
                    mc.thePlayer,
                    PlayerSimulation.withStrafe(PlayerSimulation.getVelocity(mc.thePlayer), speed)
                );
            }
        }
    }

    public static void applyAcceleration(boolean enabled, boolean onlyOnGround, float multiplier) {
        if (!enabled || mc.thePlayer == null) {
            return;
        }
        if (onlyOnGround && !mc.thePlayer.onGround) {
            return;
        }
        PlayerSimulation.setVelocity(
            mc.thePlayer,
            VecMath.multiply(PlayerSimulation.getVelocity(mc.thePlayer), multiplier, 1.0, multiplier)
        );
    }

    public static void applyStrafeOnJump(
        boolean enabled,
        float straightMin,
        float straightMax,
        float diagMin,
        float diagMax
    ) {
        if (!enabled || mc.thePlayer == null) {
            return;
        }
        boolean straight = (float) (Math.rint((PlayerSimulation.getCurrentDirectionYaw(mc.thePlayer) + 180.0F) / 45.0F) * 45.0) % 90.0F == 0.0F;
        double speed = straight
            ? RotationSystem.randomDouble(straightMin, straightMax)
            : RotationSystem.randomDouble(diagMin, diagMax);
        PlayerSimulation.setVelocity(
            mc.thePlayer,
            PlayerSimulation.withStrafe(PlayerSimulation.getVelocity(mc.thePlayer), speed)
        );
    }

    public static void applyWatchdogTower(boolean enabled) {
        if (!enabled || mc.thePlayer == null) {
            return;
        }
        if (!mc.gameSettings.keyBindJump.isKeyDown()) {
            return;
        }
        boolean movingFast = Math.abs(mc.thePlayer.moveForward) >= 0.8F || Math.abs(mc.thePlayer.moveStrafing) >= 0.8F;
        if (mc.thePlayer.onGround && !movingFast) {
            mc.thePlayer.jump();
        }
        if (PlayerSimulation.getHorizontalSpeed(mc.thePlayer) == 0.0) {
            int air = PlayerSimulation.getAirTicks();
            if (air == 4) {
                mc.thePlayer.motionY -= 0.03;
            } else if (air == 5) {
                mc.thePlayer.motionY -= 0.5;
            }
        }
    }
}
