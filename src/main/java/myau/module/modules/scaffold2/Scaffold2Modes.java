package myau.module.modules.scaffold2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public final class Scaffold2Modes {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private Scaffold2Modes() {
    }

    public interface Host {
        BlockPos resolveTargetBlock(BlockPos feetPos);

        MoveInput.DirectionalInput getLastMovementInput();

        int getAvailableBlockCount();

        boolean passesMinDistance(MovingObjectPosition hit);

        boolean ensureBlockReady();

        RotationSystem.ScaffoldRotationManager getRotationManager();

        SilentHotbar getSilentHotbar();

        RotationSystem.MovementCorrection getMovementCorrection();

        boolean isDownActive();

        boolean isDownBridgingAir();

        boolean isTellyEnabled();

        int getTellyJumpAimMode();

        int getTellyStraightTicks();

        Scaffold2Extras.TellyController getTellyController();

        int getNormalRotationMode();

        int getExpandLength();

        EnumSet<GodBridgeAction> getGodBridgeActions();

        int getGodBridgeForceSneakBelow();

        int getGodBridgeSneakMin();

        int getGodBridgeSneakMax();

        float getBreezilyEdgeMin();

        float getBreezilyEdgeMax();

        int getHkyRotStyle();

        float getHkyRotOffset();

        boolean isHkyAimCheck();

        boolean isHkyStrictAimCheck();

        int getHkyStraightJumpBlocks();

        int getHkyDiagJumpBlocks();

        int getHkyStraightAirDelay();

        int getHkyDiagAirDelay();

        boolean isHkyOnRightClick();

        float getHkyIdleAimSpeed();

        boolean isSafeWalkClipActive();
    }

    public enum GodBridgeAction {
        JUMP,
        SNEAK,
        STOP_INPUT,
        BACKWARDS
    }

    public static Comparator<BlockPos> defaultComparator(Vec3 pos, Geometry.Line bridgeLine) {
        return bridgeLine != null ? PlacementEngine.comparatorByLine(bridgeLine) : PlacementEngine.comparatorByPoint(pos);
    }

    // -------------------------------------------------------------------------
    // 1. NormalScaffoldMode
    // -------------------------------------------------------------------------
    public static final class NormalMode {
        private double randomOffset = ThreadLocalRandom.current().nextDouble(-0.02, 0.02);

        public void onJump() {
            this.randomOffset = ThreadLocalRandom.current().nextDouble(-0.01, 0.01);
        }

        private PlacementEngine.HitVecStrategy createStrategy(
            Host host,
            Vec3 pos,
            boolean sneaking,
            Geometry.Line bridgeLine
        ) {
            Vec3 eyePos = VecMath.add(pos, 0.0, PlacementEngine.EyePosition.eyeHeight(sneaking), 0.0);
            RotationSystem.ScaffoldRotationManager rotMgr = host.getRotationManager();
            switch (host.getNormalRotationMode()) {
                case 0:
                    return PlacementEngine.CenterHitVecStrategy.INSTANCE;
                case 1:
                    return PlacementEngine.RandomHitVecStrategy.INSTANCE;
                case 2:
                    return new PlacementEngine.StabilizedHitVecStrategy(eyePos, bridgeLine, rotMgr);
                case 3:
                    return new PlacementEngine.NearestRotationHitVecStrategy(eyePos, rotMgr);
                case 4:
                    return new PlacementEngine.EdgePointHitVecStrategy(eyePos, rotMgr);
                default:
                    return new PlacementEngine.StabilizedHitVecStrategy(eyePos, bridgeLine, rotMgr);
            }
        }

        public PlacementEngine.BlockPlacement findPlacement(
            Host host,
            Vec3 pos,
            boolean sneaking,
            Geometry.Line bridgeLine,
            ItemStack stack
        ) {
            Comparator<BlockPos> comp = defaultComparator(pos, bridgeLine);
            boolean down = host.isDownActive();
            List<BlockPos> offsets = down ? PlacementEngine.BlockSearchOrder.DOWN.getOffsets() : PlacementEngine.BlockSearchOrder.NORMAL.getOffsets();
            PlacementEngine.HitVecStrategy strategy = this.createStrategy(host, pos, sneaking, bridgeLine);
            PlacementEngine.SearchConfig cfg = new PlacementEngine.SearchConfig(
                offsets,
                comp,
                strategy,
                down,
                stack,
                new PlacementEngine.EyePosition(pos, sneaking)
            );
            return PlacementEngine.findPlacement(host.resolveTargetBlock(VecMath.toBlockPos(pos)), cfg, host.getRotationManager());
        }

        public RotationSystem.Rotation getTargetRotation(Host host, PlacementEngine.BlockPlacement placement) {
            if (host.isTellyEnabled() && host.getTellyController().isStraightAimTick(host.getTellyStraightTicks())) {
                if (host.getTellyJumpAimMode() == 0) { // REVERSE / Look down
                    float snappedYaw = (float) (Math.rint(RotationSystem.fromEntity(mc.thePlayer).yaw / 45.0F) * 45.0);
                    float pitch = mc.thePlayer.rotationPitch < 45.0F ? 45.0F : mc.thePlayer.rotationPitch;
                    return new RotationSystem.Rotation(snappedYaw, pitch);
                }
                return null; // RESET / Free look
            }
            return placement == null ? null : placement.rotation;
        }

        public MovingObjectPosition getHitResult(Host host, PlacementEngine.BlockPlacement placement, RotationSystem.Rotation rot) {
            if (placement == null) {
                return null;
            }
            MovingObjectPosition hit = PlacementEngine.raycast(rot);
            if (hit != null && placement.matchesHit(hit)) {
                return hit;
            }
            return host.isDownActive() ? placement.toFallbackHit() : null;
        }
    }

    // -------------------------------------------------------------------------
    // 2. ExpandScaffoldMode
    // -------------------------------------------------------------------------
    public static final class ExpandMode {
        private static final float DEG_TO_RAD = 0.017453292F;

        public PlacementEngine.BlockPlacement findPlacement(
            Host host,
            Vec3 pos,
            boolean sneaking,
            ItemStack stack
        ) {
            Comparator<BlockPos> comp = Comparator.comparingDouble(bp -> {
                Vec3 playerPos = PlayerSimulation.getPosition(mc.thePlayer);
                return -VecMath.distanceSqToBox(PlacementEngine.getBlockBounds(bp).offset(bp.getX(), bp.getY(), bp.getZ()), playerPos);
            });
            PlacementEngine.SearchConfig cfg = new PlacementEngine.SearchConfig(
                PlacementEngine.BlockSearchOrder.NO_OFFSET.getOffsets(),
                comp,
                PlacementEngine.CenterHitVecStrategy.INSTANCE,
                true,
                stack,
                new PlacementEngine.EyePosition(pos, sneaking)
            );
            int maxLen = host.getExpandLength();
            float yaw = mc.thePlayer.rotationYaw;
            BlockPos base = VecMath.toBlockPos(pos);
            for (int i = 0; i <= maxLen; i++) {
                BlockPos expanded = base.add(
                    (int) (-((float) Math.sin(yaw * DEG_TO_RAD)) * (float) i),
                    0,
                    (int) (((float) Math.cos(yaw * DEG_TO_RAD)) * (float) i)
                );
                PlacementEngine.BlockPlacement found = PlacementEngine.findPlacement(
                    host.resolveTargetBlock(expanded), cfg, host.getRotationManager()
                );
                if (found != null) {
                    return found;
                }
            }
            return null;
        }

        public RotationSystem.Rotation getTargetRotation(PlacementEngine.BlockPlacement placement) {
            return placement == null
                ? null
                : RotationSystem.Rotation.lookingAt(VecMath.atCenterOf(placement.placedBlock), mc.thePlayer.getPositionEyes(1.0F));
        }

        public MovingObjectPosition getHitResult(PlacementEngine.BlockPlacement placement, RotationSystem.Rotation rot) {
            if (placement == null) {
                return null;
            }
            MovingObjectPosition hit = PlacementEngine.raycast(rot);
            if (hit != null && placement.matchesHit(hit)) {
                return hit;
            }
            return placement.toFallbackHit();
        }
    }

    // -------------------------------------------------------------------------
    // 3. GodBridgeScaffoldMode
    // -------------------------------------------------------------------------
    public static final class GodBridgeMode implements Scaffold2Extras.EdgeSafetyProvider {
        private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);
        private boolean flipSide = false;
        private Host activeHost = null;

        public void bindHost(Host host) {
            this.activeHost = host;
        }

        public PlacementEngine.BlockPlacement findPlacement(
            Host host,
            Vec3 pos,
            boolean sneaking,
            ItemStack stack
        ) {
            PlacementEngine.SearchConfig cfg = new PlacementEngine.SearchConfig(
                PlacementEngine.BlockSearchOrder.NORMAL.getOffsets(),
                PlacementEngine.comparatorByPoint(pos),
                PlacementEngine.CenterHitVecStrategy.INSTANCE,
                false,
                stack,
                new PlacementEngine.EyePosition(pos, sneaking)
            );
            return PlacementEngine.findPlacement(host.resolveTargetBlock(VecMath.toBlockPos(pos)), cfg, host.getRotationManager());
        }

        public RotationSystem.Rotation getTargetRotation(Host host, PlacementEngine.BlockPlacement placement) {
            MoveInput.DirectionalInput lastInput = host.getLastMovementInput();
            if (lastInput.equals(MoveInput.NONE)) {
                if (placement == null) {
                    return null;
                }
                float snapped = (float) (Math.floor(placement.rotation.yaw / 90.0F) * 90.0);
                return new RotationSystem.Rotation(snapped + 45.0F, 75.0F);
            }
            float moveBackYaw = (float) (Math.rint((PlayerSimulation.getDirectionYaw(mc.thePlayer, lastInput) + 180.0F) / 45.0F) * 45.0);
            if (moveBackYaw % 90.0F == 0.0F) {
                if (mc.thePlayer.onGround) {
                    this.flipSide = Math.floor(mc.thePlayer.posX + (float) Math.cos(moveBackYaw * DEG_TO_RAD) * 0.5) != Math.floor(mc.thePlayer.posX)
                        || Math.floor(mc.thePlayer.posZ + (float) Math.sin(moveBackYaw * DEG_TO_RAD) * 0.5) != Math.floor(mc.thePlayer.posZ);
                    EnumFacing facing = EnumFacing.fromAngle(moveBackYaw);
                    BlockPos ahead = VecMath.toBlockPos(PlayerSimulation.getPosition(mc.thePlayer).addVector(
                        facing.getFrontOffsetX() * 0.6,
                        facing.getFrontOffsetY() * 0.6,
                        facing.getFrontOffsetZ() * 0.6
                    ));
                    boolean airUnder = PlacementEngine.isAir(new BlockPos(mc.thePlayer).add(0, -1, 0));
                    boolean airAhead = PlacementEngine.isAir(ahead.add(0, -1, 0));
                    if (airUnder && airAhead) {
                        this.flipSide = !this.flipSide;
                    }
                }
                return new RotationSystem.Rotation(moveBackYaw + (this.flipSide ? 45 : -45), 75.7F);
            }
            return new RotationSystem.Rotation(moveBackYaw, 75.6F);
        }

        private boolean jumpTooHigh() {
            double vy = 0.42F;
            if (mc.thePlayer.isPotionActive(Potion.jump)) {
                vy += (mc.thePlayer.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 0.1F;
            }
            double total = 0.0;
            while (vy > 0.0) {
                total += vy;
                vy = (vy - 0.08) * 0.98;
            }
            return total >= 2.0;
        }

        private GodBridgeAction pickRandom(EnumSet<GodBridgeAction> set) {
            if (set.isEmpty()) {
                return null;
            }
            List<GodBridgeAction> list = new ArrayList<>(set);
            return list.get(ThreadLocalRandom.current().nextInt(list.size()));
        }

        @Override
        public Scaffold2Extras.EdgeSafetyAction checkEdge(PlacementEngine.BlockPlacement target, RotationSystem.Rotation rot) {
            Host host = this.activeHost;
            if (host == null) {
                return Scaffold2Extras.EdgeSafetyAction.NONE;
            }
            PlayerSimulation.SimulationSnapshot snap = PlayerSimulation.getLocalCache(host.isSafeWalkClipActive()).getSnapshot(1);
            if (!snap.clipLedged) {
                return Scaffold2Extras.EdgeSafetyAction.NONE;
            }
            Vec3 simEye = VecMath.add(snap.pos, 0.0, mc.thePlayer.getEyeHeight(), 0.0);
            MovingObjectPosition hit = PlacementEngine.raycastFrom(
                PlacementEngine.getReachDistance(), false, false, simEye, rot.toDirectionVec()
            );
            if (target == null) {
                return Scaffold2Extras.EdgeSafetyAction.NONE;
            }
            if (target.matchesHit(hit) && host.passesMinDistance(hit)) {
                return Scaffold2Extras.EdgeSafetyAction.NONE;
            }
            EnumSet<GodBridgeAction> configured = host.getGodBridgeActions();
            GodBridgeAction action = host.getAvailableBlockCount() < host.getGodBridgeForceSneakBelow()
                ? GodBridgeAction.SNEAK
                : this.pickRandom(configured);
            if (action == GodBridgeAction.JUMP && this.jumpTooHigh()) {
                EnumSet<GodBridgeAction> copy = EnumSet.copyOf(configured);
                copy.remove(GodBridgeAction.JUMP);
                GodBridgeAction fallback = this.pickRandom(copy);
                action = fallback != null ? fallback : GodBridgeAction.SNEAK;
            }
            if (action == null) {
                return Scaffold2Extras.EdgeSafetyAction.NONE;
            }
            switch (action) {
                case JUMP:
                    return new Scaffold2Extras.EdgeSafetyAction(true, 0, false, false);
                case SNEAK:
                    return new Scaffold2Extras.EdgeSafetyAction(
                        false,
                        RotationSystem.randomInt(host.getGodBridgeSneakMin(), host.getGodBridgeSneakMax()),
                        false,
                        false
                    );
                case STOP_INPUT:
                    return new Scaffold2Extras.EdgeSafetyAction(false, 0, true, false);
                case BACKWARDS:
                    return new Scaffold2Extras.EdgeSafetyAction(false, 0, false, true);
                default:
                    return Scaffold2Extras.EdgeSafetyAction.NONE;
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. BreezilyScaffoldMode
    // -------------------------------------------------------------------------
    public static final class BreezilyMode {
        private double currentEdgeThreshold = 0.45;
        private long lastAirTimeMs = 0L;
        private float strafeDir = 0.0F;

        public void reset() {
            this.currentEdgeThreshold = 0.45;
            this.lastAirTimeMs = 0L;
            this.strafeDir = 0.0F;
        }

        public MoveInput.DirectionalInput onMovementInput(Host host, MoveInput.DirectionalInput input) {
            if (mc.thePlayer == null || !input.forwards || mc.thePlayer.isSneaking()) {
                return input;
            }
            if (PlacementEngine.isAir(new BlockPos(mc.thePlayer).add(0, -1, 0))) {
                this.lastAirTimeMs = System.currentTimeMillis();
            } else if (System.currentTimeMillis() - this.lastAirTimeMs > 500L) {
                return input;
            }

            double fracX = mc.thePlayer.posX - Math.floor(mc.thePlayer.posX);
            double fracZ = mc.thePlayer.posZ - Math.floor(mc.thePlayer.posZ);
            double upper = 1.0 - this.currentEdgeThreshold;
            float nextDir = 0.0F;
            switch (EnumFacing.fromAngle(mc.thePlayer.rotationYaw)) {
                case SOUTH:
                    if (fracX > upper) nextDir = 1.0F;
                    if (fracX < this.currentEdgeThreshold) nextDir = -1.0F;
                    break;
                case NORTH:
                    if (fracX > upper) nextDir = -1.0F;
                    if (fracX < this.currentEdgeThreshold) nextDir = 1.0F;
                    break;
                case EAST:
                    if (fracZ > upper) nextDir = -1.0F;
                    if (fracZ < this.currentEdgeThreshold) nextDir = 1.0F;
                    break;
                case WEST:
                    if (fracZ > upper) nextDir = 1.0F;
                    if (fracZ < this.currentEdgeThreshold) nextDir = -1.0F;
                    break;
                default:
                    break;
            }
            if (this.strafeDir != nextDir && nextDir != 0.0F) {
                this.strafeDir = nextDir;
                this.currentEdgeThreshold = RotationSystem.randomDouble(host.getBreezilyEdgeMin(), host.getBreezilyEdgeMax());
            }
            return new MoveInput.DirectionalInput(
                input.forwards,
                input.backwards,
                this.strafeDir == -1.0F,
                this.strafeDir == 1.0F
            );
        }

        public PlacementEngine.BlockPlacement findPlacement(
            Host host,
            Vec3 pos,
            boolean sneaking,
            ItemStack stack
        ) {
            PlacementEngine.SearchConfig cfg = new PlacementEngine.SearchConfig(
                PlacementEngine.BlockSearchOrder.NORMAL.getOffsets(),
                PlacementEngine.comparatorByPoint(pos),
                PlacementEngine.CenterHitVecStrategy.INSTANCE,
                false,
                stack,
                new PlacementEngine.EyePosition(pos, sneaking)
            );
            return PlacementEngine.findPlacement(host.resolveTargetBlock(VecMath.toBlockPos(pos)), cfg, host.getRotationManager());
        }

        public RotationSystem.Rotation getTargetRotation(Host host, PlacementEngine.BlockPlacement placement) {
            MoveInput.DirectionalInput lastInput = host.getLastMovementInput();
            if (lastInput.equals(MoveInput.NONE)) {
                if (placement == null) {
                    return null;
                }
                float snapped = (float) (Math.floor(placement.rotation.yaw / 90.0F) * 90.0);
                return new RotationSystem.Rotation(snapped + 45.0F, 75.0F);
            }
            float moveBackYaw = (float) (Math.rint((PlayerSimulation.getDirectionYaw(mc.thePlayer, lastInput) + 180.0F) / 45.0F) * 45.0);
            if (moveBackYaw % 90.0F == 0.0F) {
                return new RotationSystem.Rotation(moveBackYaw, 80.0F);
            }
            return new RotationSystem.Rotation(moveBackYaw, 75.6F);
        }
    }

    // -------------------------------------------------------------------------
    // 5. HypixelKeepYScaffoldMode
    // -------------------------------------------------------------------------
    public static final class HypixelKeepYMode {
        private int keepY = 0;
        private boolean jumpHeldReset = false;
        private int groundPlacedCount = 0;
        private boolean foundInCurrentJump = false;
        private boolean waitingAirDelay = false;
        private int airDelayTicks = 0;
        private boolean rotatedInAir = false;
        private long lastPlaceAttemptMs = 0L;
        private float activeYawSpeed = 99.0F;

        private final RotationSystem.RotationModifier speedModifier =
            (plan, current, target) -> current.towards(target, this.activeYawSpeed, 39.0F);

        public void onEnable() {
            if (mc.thePlayer != null) {
                this.keepY = MathHelper.floor_double(mc.thePlayer.posY) - 1;
                this.jumpHeldReset = false;
                this.groundPlacedCount = 0;
                this.foundInCurrentJump = false;
                this.waitingAirDelay = !mc.thePlayer.onGround;
                this.airDelayTicks = this.waitingAirDelay ? -1 : 0;
                this.rotatedInAir = false;
                this.lastPlaceAttemptMs = System.currentTimeMillis() - 600L;
            }
        }

        public void onJump() {
            this.foundInCurrentJump = false;
        }

        public void onBlockPlaced() {
            if (mc.thePlayer != null) {
                if (mc.thePlayer.onGround) {
                    this.groundPlacedCount++;
                } else {
                    this.groundPlacedCount = 0;
                }
            }
        }

        public void onTickStart(Host host) {
            if (mc.thePlayer == null) {
                return;
            }
            int underY = MathHelper.floor_double(mc.thePlayer.posY) - 1;
            if (!this.isKeepYActive(host)) {
                this.keepY = underY;
                this.jumpHeldReset = false;
            } else if (mc.gameSettings.keyBindJump.isKeyDown()) {
                this.keepY = underY;
                this.jumpHeldReset = true;
            } else if (this.jumpHeldReset || mc.thePlayer.onGround) {
                this.keepY = underY;
                this.jumpHeldReset = false;
            }
            if (this.waitingAirDelay) {
                this.airDelayTicks++;
            }
        }

        public boolean shouldAutoJump(Host host, MoveInput.DirectionalInput input) {
            if (mc.thePlayer == null || mc.currentScreen != null) {
                return false;
            }
            if (!this.isKeepYActive(host) || !input.isMoving() || !mc.thePlayer.onGround) {
                return false;
            }
            return host.getAvailableBlockCount() > 0 && this.groundPlacedCount >= this.getJumpBlocks(host);
        }

        private boolean isKeepYActive(Host host) {
            if (mc.thePlayer.isPotionActive(Potion.jump)) {
                return false;
            }
            return !host.isHkyOnRightClick() || mc.gameSettings.keyBindUseItem.isKeyDown();
        }

        private float getMoveYaw(Host host) {
            MoveInput.DirectionalInput input = host.getLastMovementInput();
            return input != null && input.isMoving()
                ? PlayerSimulation.getDirectionYaw(mc.thePlayer, input)
                : mc.thePlayer.rotationYaw;
        }

        private boolean isDiagonal(Host host, boolean wide) {
            float yaw = this.getMoveYaw(host) % 360.0F;
            if (yaw < 0.0F) {
                yaw += 360.0F;
            }
            float mod = yaw % 90.0F;
            return mod > (wide ? 10.0F : 20.0F) && mod < (wide ? 80.0F : 70.0F);
        }

        private int getJumpBlocks(Host host) {
            return this.isDiagonal(host, false) ? host.getHkyDiagJumpBlocks() : host.getHkyStraightJumpBlocks();
        }

        private int getAirDelay(Host host) {
            return this.isDiagonal(host, false) ? host.getHkyDiagAirDelay() : host.getHkyStraightAirDelay();
        }

        private int getEffectiveRotStyle(Host host) {
            return this.isDiagonal(host, false) ? 2 : host.getHkyRotStyle(); // 2 = NORMAL
        }

        private long getPingMs() {
            if (mc.getNetHandler() == null || mc.thePlayer == null) {
                return 0L;
            }
            NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
            return info == null ? 0L : Math.max(0, info.getResponseTime());
        }

        private boolean rayHitsBlock(Host host, BlockPos pos, EnumFacing side, float yaw, float pitch) {
            MovingObjectPosition hit = PlacementEngine.raycast(new RotationSystem.Rotation(yaw, pitch), 4.0);
            if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                if (!hit.getBlockPos().equals(pos)) {
                    return false;
                }
                return !host.isHkyStrictAimCheck() || hit.sideHit == side;
            }
            return false;
        }

        private Vec3 computeOffsetPoint(Host host, BlockPos pos, EnumFacing side) {
            Vec3 center = new Vec3(
                pos.getX() + 0.5 + side.getFrontOffsetX() * 0.5,
                pos.getY() + 0.5 + side.getFrontOffsetY() * 0.5,
                pos.getZ() + 0.5 + side.getFrontOffsetZ() * 0.5
            );
            Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
            double tx = side.getFrontOffsetX() != 0 ? center.xCoord : MathHelper.clamp_double(eyes.xCoord, pos.getX(), pos.getX() + 1.0);
            double ty = side.getFrontOffsetY() != 0 ? center.yCoord : MathHelper.clamp_double(eyes.yCoord, pos.getY(), pos.getY() + 1.0);
            double tz = side.getFrontOffsetZ() != 0 ? center.zCoord : MathHelper.clamp_double(eyes.zCoord, pos.getZ(), pos.getZ() + 1.0);
            double f = host.getHkyRotOffset();
            return new Vec3(
                center.xCoord + (tx - center.xCoord) * f,
                center.yCoord + (ty - center.yCoord) * f,
                center.zCoord + (tz - center.zCoord) * f
            );
        }

        private RotationSystem.Rotation styleRotation(
            Host host,
            BlockPos pos,
            EnumFacing side,
            RotationSystem.Rotation base,
            boolean idleLookDown
        ) {
            float pitch = base.pitch;
            float moveYaw = this.getMoveYaw(host);
            switch (this.getEffectiveRotStyle(host)) {
                case 0: { // DIAGONAL
                    boolean diagHits = this.rayHitsBlock(host, pos, side, moveYaw - 135.0F, pitch)
                        || this.rayHitsBlock(host, pos, side, moveYaw + 135.0F, pitch);
                    boolean backHits = this.rayHitsBlock(host, pos, side, moveYaw - 180.0F, pitch);
                    float yaw;
                    if (!idleLookDown && !diagHits && !backHits) {
                        yaw = base.yaw;
                    } else if (!idleLookDown && this.isDiagonal(host, true)) {
                        yaw = backHits ? moveYaw - 180.0F : base.yaw;
                    } else if (!idleLookDown && !diagHits) {
                        yaw = moveYaw - 180.0F;
                    } else {
                        BlockPos under = new BlockPos(
                            Math.floor(mc.thePlayer.posX),
                            Math.floor(mc.thePlayer.posY) - 1.0,
                            Math.floor(mc.thePlayer.posZ)
                        );
                        double dx = under.getX() + 0.5 - mc.thePlayer.posX;
                        double dz = under.getZ() + 0.5 - mc.thePlayer.posZ;
                        float rel = MathHelper.wrapAngleTo180_float((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0) - moveYaw);
                        if (rel > 0.0F) {
                            yaw = moveYaw + 135.0F;
                            if (host.isHkyStrictAimCheck() && !this.rayHitsBlock(host, pos, side, yaw, pitch)) {
                                yaw = moveYaw - 135.0F;
                            }
                        } else {
                            yaw = moveYaw - 135.0F;
                            if (host.isHkyStrictAimCheck() && !this.rayHitsBlock(host, pos, side, yaw, pitch)) {
                                yaw = moveYaw + 135.0F;
                            }
                        }
                    }
                    return new RotationSystem.Rotation(yaw, pitch);
                }
                case 1: { // BACK
                    if (idleLookDown) {
                        return new RotationSystem.Rotation(moveYaw - 180.0F, pitch);
                    }
                    boolean diagHits = this.rayHitsBlock(host, pos, side, moveYaw - 135.0F, pitch)
                        || this.rayHitsBlock(host, pos, side, moveYaw + 135.0F, pitch);
                    boolean useBase = !this.rayHitsBlock(host, pos, side, moveYaw - 180.0F, pitch)
                        && (host.isHkyStrictAimCheck() || !diagHits);
                    return new RotationSystem.Rotation(useBase ? base.yaw : moveYaw - 180.0F, pitch);
                }
                case 2: { // NORMAL
                    float yaw = base.yaw;
                    if (this.rayHitsBlock(host, pos, side, moveYaw - 180.0F, pitch)) {
                        yaw = moveYaw - 180.0F;
                    } else if (this.rayHitsBlock(host, pos, side, moveYaw - 135.0F, pitch)) {
                        yaw = moveYaw - 135.0F;
                    } else if (this.rayHitsBlock(host, pos, side, moveYaw + 135.0F, pitch)) {
                        yaw = moveYaw + 135.0F;
                    }
                    return new RotationSystem.Rotation(yaw, pitch);
                }
                case 3: { // OFFSET
                    RotationSystem.Rotation off = RotationSystem.Rotation.lookingAt(
                        this.computeOffsetPoint(host, pos, side),
                        mc.thePlayer.getPositionEyes(1.0F)
                    );
                    if (host.isHkyStrictAimCheck() && !this.rayHitsBlock(host, pos, side, off.yaw, off.pitch)) {
                        return new RotationSystem.Rotation(base.yaw, off.pitch);
                    }
                    return off;
                }
                default:
                    return base;
            }
        }

        private RotationSystem.Rotation getIdleUnderFeetRotation(Host host) {
            BlockPos under = new BlockPos(mc.thePlayer.posX, mc.thePlayer.posY - 1.0, mc.thePlayer.posZ);
            RotationSystem.Rotation base = RotationSystem.Rotation.lookingAt(
                new Vec3(under.getX() + 0.5, under.getY() + 1.0, under.getZ() + 0.5),
                mc.thePlayer.getPositionEyes(1.0F)
            );
            return this.styleRotation(host, under, EnumFacing.UP, base, true);
        }

        public PlacementEngine.BlockPlacement findPlacement(
            Host host,
            Vec3 pos,
            boolean sneaking,
            Geometry.Line bridgeLine,
            ItemStack stack
        ) {
            BlockPos feet = VecMath.toBlockPos(pos);
            BlockPos target;
            if (this.isKeepYActive(host)) {
                if (this.keepY > mc.thePlayer.posY - 1.0) {
                    return null;
                }
                target = new BlockPos(feet.getX(), this.keepY, feet.getZ());
            } else {
                target = host.resolveTargetBlock(feet);
            }
            PlacementEngine.SearchConfig cfg = new PlacementEngine.SearchConfig(
                PlacementEngine.BlockSearchOrder.NORMAL.getOffsets(),
                defaultComparator(pos, bridgeLine),
                PlacementEngine.CenterHitVecStrategy.INSTANCE,
                false,
                stack,
                new PlacementEngine.EyePosition(pos, sneaking)
            );
            PlacementEngine.BlockPlacement found = PlacementEngine.findPlacement(target, cfg, host.getRotationManager());
            if (found != null && !this.foundInCurrentJump) {
                this.waitingAirDelay = true;
                this.foundInCurrentJump = true;
                this.airDelayTicks = 0;
            }
            return found;
        }

        public RotationSystem.Rotation getTargetRotation(Host host, PlacementEngine.BlockPlacement placement) {
            if (mc.thePlayer == null) {
                return null;
            }
            if (mc.thePlayer.onGround) {
                this.rotatedInAir = false;
            }
            if (System.currentTimeMillis() - this.lastPlaceAttemptMs > this.getPingMs() + 500L && host.getAvailableBlockCount() > 0) {
                this.activeYawSpeed = host.getHkyIdleAimSpeed();
                return this.getIdleUnderFeetRotation(host);
            }
            if (placement == null) {
                return host.getRotationManager().getCurrentRotation();
            }
            boolean keepYActive = this.isKeepYActive(host);
            if (this.rotatedInAir) {
                this.activeYawSpeed = 39.0F;
            } else if (keepYActive) {
                this.activeYawSpeed = (float) ThreadLocalRandom.current().nextDouble(84.0, 99.0);
            } else {
                this.activeYawSpeed = host.getHkyIdleAimSpeed();
            }
            if (keepYActive && !mc.thePlayer.onGround) {
                this.rotatedInAir = true;
            }
            return this.styleRotation(host, placement.interactedBlockPos, placement.direction, placement.rotation, false);
        }

        public RotationSystem.RotationPlan buildPlan(RotationSystem.Rotation target, RotationSystem.RotationPlan base) {
            return new RotationSystem.RotationPlan(
                target,
                Collections.singletonList(this.speedModifier),
                base.ticksUntilReset,
                base.resetThreshold,
                base.considerInventory,
                base.movementCorrection
            );
        }

        public MovingObjectPosition getHitResult(Host host, PlacementEngine.BlockPlacement placement, RotationSystem.Rotation rot) {
            if (placement == null) {
                return null;
            }
            if (this.isKeepYActive(host) && this.airDelayTicks < this.getAirDelay(host) && this.groundPlacedCount >= this.getJumpBlocks(host)) {
                return null;
            }
            this.waitingAirDelay = false;
            this.lastPlaceAttemptMs = System.currentTimeMillis();
            MovingObjectPosition hit = PlacementEngine.raycast(rot);
            if (hit != null && placement.matchesHit(hit)) {
                return hit;
            }
            if (!host.isHkyAimCheck()) {
                return placement.toFallbackHit();
            }
            if (!host.isHkyStrictAimCheck()
                && hit != null
                && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && hit.getBlockPos().equals(placement.interactedBlockPos)) {
                return placement.toFallbackHit();
            }
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // 6. HypixelSprintScaffoldMode
    // -------------------------------------------------------------------------
    public static final class HypixelSprintMode {
        private static final float[] YAW_OFFSETS = buildOffsets(180.0F);
        private static final float[] PITCH_OFFSETS = buildOffsets(90.0F);

        private float currentYaw = 0.0F;
        private float currentPitch = 83.0F;
        private float targetYaw = 0.0F;
        private float targetPitch = 83.0F;
        private boolean aimedAtTarget = false;
        private boolean rotatedThisTick = false;
        private boolean hasRunOnce = false;
        private int placeCooldown = 0;

        private static float[] buildOffsets(float max) {
            List<Float> list = new ArrayList<>();
            list.add(0.0F);
            for (float a = 1.0F; a <= 20.0F; a += 1.0F) {
                list.add(-a);
                list.add(a);
            }
            for (float a = 22.0F; a <= max; a += 2.0F) {
                list.add(-a);
                list.add(a);
            }
            float[] arr = new float[list.size()];
            for (int i = 0; i < arr.length; i++) {
                arr[i] = list.get(i);
            }
            return arr;
        }

        public void onEnable() {
            this.aimedAtTarget = false;
            this.rotatedThisTick = false;
            this.hasRunOnce = false;
            this.placeCooldown = 0;
            if (mc.thePlayer != null) {
                this.currentYaw = mc.thePlayer.rotationYaw;
                this.currentPitch = 83.0F;
                this.targetYaw = this.getMoveYaw360() - 180.0F;
                this.targetPitch = 83.0F;
            }
        }

        public void onDisable(Host host) {
            host.getRotationManager().setCurrentRotation(null);
        }

        public float getCurrentYaw() {
            return this.currentYaw;
        }

        public RotationSystem.Rotation getCurrentRotation() {
            return new RotationSystem.Rotation(this.currentYaw, this.currentPitch, true);
        }

        public void syncRotation(RotationSystem.Rotation rot) {
            if (rot == null) {
                return;
            }
            this.currentYaw = rot.yaw;
            this.currentPitch = rot.pitch;
            this.targetYaw = rot.yaw;
            this.targetPitch = rot.pitch;
            this.aimedAtTarget = false;
            this.rotatedThisTick = true;
            this.hasRunOnce = true;
            this.placeCooldown = 0;
        }

        private float getMoveYaw360() {
            float yaw = mc.thePlayer.rotationYaw;
            boolean f = mc.gameSettings.keyBindForward.isKeyDown();
            boolean b = mc.gameSettings.keyBindBack.isKeyDown();
            boolean l = mc.gameSettings.keyBindLeft.isKeyDown();
            boolean r = mc.gameSettings.keyBindRight.isKeyDown();
            if (f && !b) {
                if (l && !r) yaw -= 45.0F;
                else if (r && !l) yaw += 45.0F;
            } else if (b && !f) {
                yaw += 180.0F;
                if (l && !r) yaw += 45.0F;
                else if (r && !l) yaw -= 45.0F;
            } else {
                if (l && !r) yaw -= 90.0F;
                else if (r && !l) yaw += 90.0F;
            }
            float mod = yaw % 360.0F;
            return mod < 0.0F ? mod + 360.0F : mod;
        }

        public MoveInput.DirectionalInput onMovementInput(Host host, MoveInput.DirectionalInput input) {
            if (host.getMovementCorrection() == RotationSystem.MovementCorrection.SILENT && input.isMoving()) {
                return MoveInput.transformSilentInput(input, mc.thePlayer.rotationYaw, this.currentYaw);
            }
            return input;
        }

        public void onRenderHeadUpdate() {
            if (mc.thePlayer != null) {
                float backYaw = this.getMoveYaw360() - 180.0F;
                mc.thePlayer.rotationYawHead = backYaw;
                mc.thePlayer.renderYawOffset = backYaw;
            }
        }

        public RotationSystem.Rotation onPreMotion(Host host) {
            if (mc.thePlayer == null || mc.theWorld == null || mc.playerController == null) {
                return null;
            }
            if (this.placeCooldown > 0) {
                this.placeCooldown--;
            }
            this.rotatedThisTick = false;
            boolean hasBlock = host.ensureBlockReady();
            BlockPos below = new BlockPos(mc.thePlayer).down();
            if (hasBlock && PlacementEngine.isAir(below)) {
                this.tryPlace(host, below);
            }
            float idleYaw = this.getMoveYaw360() + 45.0F;
            float diff = Math.abs(MathHelper.wrapAngleTo180_float(idleYaw - this.currentYaw));
            int snapTick = 10 - (diff > 60.0F ? 2 : 1);
            if (this.placeCooldown == snapTick && !mc.gameSettings.keyBindJump.isKeyDown() && this.hasRunOnce) {
                this.currentYaw = idleYaw;
            }
            if (mc.thePlayer.onGround && mc.gameSettings.keyBindJump.isKeyDown()) {
                this.currentYaw = this.getMoveYaw360();
            }
            RotationSystem.Rotation rot = this.getCurrentRotation();
            if (host.getMovementCorrection() == RotationSystem.MovementCorrection.CHANGE_LOOK) {
                RotationSystem.applyToPlayer(mc.thePlayer, rot, host.getRotationManager());
                host.getRotationManager().setCurrentRotation(null);
            } else {
                host.getRotationManager().setCurrentRotation(rot);
            }
            this.hasRunOnce = true;
            return rot;
        }

        private void stepRotation() {
            if (this.rotatedThisTick) {
                return;
            }
            this.rotatedThisTick = true;
            float maxStep = (float) (200.0 - Math.random());
            this.currentYaw += MathHelper.clamp_float(MathHelper.wrapAngleTo180_float(this.targetYaw - this.currentYaw), -maxStep, maxStep);
            float realYaw = mc.thePlayer.rotationYaw;
            this.currentYaw = realYaw + MathHelper.wrapAngleTo180_float(this.currentYaw - realYaw);
            this.currentPitch += MathHelper.clamp_float(MathHelper.wrapAngleTo180_float(this.targetPitch - this.currentPitch), -maxStep, maxStep);
            this.aimedAtTarget = Math.abs(MathHelper.wrapAngleTo180_float(this.currentYaw - this.targetYaw)) <= 0.1F
                && Math.abs(MathHelper.wrapAngleTo180_float(this.currentPitch - this.targetPitch)) <= 0.1F;
        }

        private void tryPlace(Host host, BlockPos targetPos) {
            MovingObjectPosition support = this.findSupportBlock(targetPos);
            if (support == null) {
                return;
            }
            RotationSystem.Rotation rot = this.searchRotationForHit(support);
            if (rot == null) {
                this.aimedAtTarget = false;
                this.rotatedThisTick = true;
                return;
            }
            this.targetYaw = rot.yaw;
            this.targetPitch = rot.pitch;
            this.stepRotation();
            if (mc.gameSettings.keyBindJump.isKeyDown() && mc.thePlayer.onGround) {
                this.aimedAtTarget = false;
            }
            if (this.aimedAtTarget) {
                double reach = mc.playerController.getBlockReachDistance();
                if (mc.thePlayer.getPositionEyes(1.0F).squareDistanceTo(VecMath.atCenterOf(support.getBlockPos())) <= reach * reach) {
                    PlacementEngine.rightClickSimple(support, host.getSilentHotbar());
                    mc.thePlayer.swingItem();
                }
                this.placeCooldown = 10;
            }
        }

        private MovingObjectPosition findSupportBlock(BlockPos targetPos) {
            if (!PlacementEngine.isReplaceable(PlacementEngine.getBlockStateOrAir(targetPos), targetPos)) {
                return null;
            }
            BlockPos bestPos = null;
            EnumFacing bestSide = null;
            double bestDistSq = Double.MAX_VALUE;
            for (int x = -3; x <= 3; x++) {
                for (int y = -2; y <= 0; y++) {
                    for (int z = -3; z <= 3; z++) {
                        BlockPos bp = targetPos.add(x, y, z);
                        if (!PlacementEngine.isAir(bp)) {
                            EnumFacing side = facingBetween(bp, targetPos);
                            if (side != EnumFacing.DOWN) {
                                double distSq = mc.thePlayer.getDistanceSqToCenter(bp);
                                if (distSq < bestDistSq) {
                                    bestDistSq = distSq;
                                    bestPos = bp;
                                    bestSide = side;
                                }
                            }
                        }
                    }
                }
            }
            return bestPos == null ? null : new MovingObjectPosition(VecMath.atCenterOf(bestPos), bestSide, bestPos);
        }

        private static EnumFacing facingBetween(BlockPos from, BlockPos to) {
            int dx = to.getX() - from.getX();
            int dy = to.getY() - from.getY();
            int dz = to.getZ() - from.getZ();
            if (Math.abs(dx) >= Math.abs(dy) && Math.abs(dx) >= Math.abs(dz)) {
                return dx > 0 ? EnumFacing.EAST : EnumFacing.WEST;
            }
            if (Math.abs(dy) >= Math.abs(dx) && Math.abs(dy) >= Math.abs(dz)) {
                return dy > 0 ? EnumFacing.UP : EnumFacing.DOWN;
            }
            return dz > 0 ? EnumFacing.SOUTH : EnumFacing.NORTH;
        }

        private RotationSystem.Rotation searchRotationForHit(MovingObjectPosition support) {
            float baseYaw = this.getMoveYaw360() + 90.0F;
            Entity view = mc.getRenderViewEntity();
            Vec3 eyes = view.getPositionEyes(1.0F);
            for (float yawOff : YAW_OFFSETS) {
                for (float pitch : PITCH_OFFSETS) {
                    float yaw = baseYaw + yawOff;
                    float clampedPitch = MathHelper.clamp_float(pitch, -90.0F, 90.0F);
                    MovingObjectPosition hit = PlacementEngine.raycastFrom(
                        4.5, true, false, eyes, VecMath.directionFromRotation(clampedPitch, yaw)
                    );
                    if (hit != null
                        && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                        && hit.getBlockPos().equals(support.getBlockPos())
                        && hit.sideHit == support.sideHit) {
                        return new RotationSystem.Rotation(yaw, clampedPitch);
                    }
                }
            }
            return null;
        }
    }
}
