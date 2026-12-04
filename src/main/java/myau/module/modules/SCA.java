package myau.module.modules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import myau.event.EventTarget;
import myau.event.events.JumpEvent;
import myau.event.events.LivingUpdateEvent;
import myau.event.events.LoadWorldEvent;
import myau.event.events.MoveInputEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.Render3DEvent;
import myau.event.events.RightClickDelayEvent;
import myau.event.events.SafeWalkEvent;
import myau.event.events.SendPacketEvent;
import myau.event.events.SwapItemEvent;
import myau.event.events.UpdateEvent;
import myau.management.ISilentRotationHook;
import myau.module.Module;
import myau.module.modules.scaffold2.BridgeLineTracker;
import myau.module.modules.scaffold2.Geometry;
import myau.module.modules.scaffold2.MoveInput;
import myau.module.modules.scaffold2.PlacementEngine;
import myau.module.modules.scaffold2.PlayerSimulation;
import myau.module.modules.scaffold2.RotationSystem;
import myau.module.modules.scaffold2.Scaffold2Extras;
import myau.module.modules.scaffold2.Scaffold2Modes;
import myau.module.modules.scaffold2.SilentHotbar;
import myau.module.modules.scaffold2.VecMath;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.property.properties.ModeProperty;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class SCA extends Module implements Scaffold2Modes.Host {
    private static final Minecraft mc = Minecraft.getMinecraft();

    // ==================== Core Settings ====================
    public final ModeProperty technique = new ModeProperty(
        "technique", 0, new String[]{"NORMAL", "EXPAND", "GODBRIDGE", "BREEZILY", "HYPIXEL_KEEP_Y", "HYPIXEL_SPRINT"}
    );
    public final IntProperty delayMin = new IntProperty("delay-min", 0, 0, 40);
    public final IntProperty delayMax = new IntProperty("delay-max", 0, 0, 40);
    public final FloatProperty minDistance = new FloatProperty("min-distance", 0.0F, 0.0F, 0.25F);

    public final ModeProperty sameY = new ModeProperty("same-y", 0, new String[]{"OFF", "ON", "FALLING", "HYPIXEL", "HYPIXEL2"});
    public final BooleanProperty spaceClimb = new BooleanProperty("space-climb", false, () -> this.sameY.getValue() == 1);

    public final ModeProperty tower = new ModeProperty("tower", 0, new String[]{"NONE", "WATCHDOG"});

    public final ModeProperty safeWalk = new ModeProperty("safe-walk", 1, new String[]{"NONE", "SAFE", "ON_EDGE"});
    public final FloatProperty safeEdgeDistMin = new FloatProperty("safe-edge-distance-min", 0.1F, 0.05F, 0.5F, () -> this.safeWalk.getValue() == 2);
    public final FloatProperty safeEdgeDistMax = new FloatProperty("safe-edge-distance-max", 0.15F, 0.05F, 0.5F, () -> this.safeWalk.getValue() == 2);
    public final IntProperty safeEdgeKeepMin = new IntProperty("safe-edge-keep-min", 1, 1, 20, () -> this.safeWalk.getValue() == 2);
    public final IntProperty safeEdgeKeepMax = new IntProperty("safe-edge-keep-max", 2, 1, 20, () -> this.safeWalk.getValue() == 2);
    public final ModeProperty safeEdgeMode = new ModeProperty("safe-edge-mode", 0, new String[]{"STOP", "INVERT", "CENTER"}, () -> this.safeWalk.getValue() == 2);
    public final IntProperty safeEdgeSneakMin = new IntProperty("safe-edge-sneak-min", 0, 0, 20, () -> this.safeWalk.getValue() == 2);
    public final IntProperty safeEdgeSneakMax = new IntProperty("safe-edge-sneak-max", 0, 0, 20, () -> this.safeWalk.getValue() == 2);
    public final BooleanProperty safeEdgeJump = new BooleanProperty("safe-edge-jump", false, () -> this.safeWalk.getValue() == 2);

    public final ModeProperty swing = new ModeProperty("swing", 0, new String[]{"DO_NOT_HIDE", "HIDE_BOTH", "HIDE_CLIENT", "HIDE_SERVER"});
    public final BooleanProperty edgeSafety = new BooleanProperty("edge-safety", true);
    public final BooleanProperty edgeSafetyOnlyWhenClimbing = new BooleanProperty("edge-safety-only-when-climbing", false, this.edgeSafety::getValue);
    public final BooleanProperty autoF5 = new BooleanProperty("auto-f5", false);
    public final BooleanProperty disableOnDeath = new BooleanProperty("disable-on-death", true);

    // ==================== Normal Mode Settings ====================
    public final ModeProperty rotationMode = new ModeProperty(
        "rotation-mode", 2, new String[]{"CENTER", "RANDOM", "STABILIZED", "NEAREST_ROTATION", "EDGE_POINT"},
        () -> this.technique.getValue() == 0
    );
    public final BooleanProperty stabilizeMovement = new BooleanProperty("stabilize-movement", true, () -> this.technique.getValue() == 0);
    public final BooleanProperty sneak = new BooleanProperty("sneak", false, () -> this.technique.getValue() == 0);
    public final IntProperty sneakBlocksMin = new IntProperty("sneak-blocks-min", 0, 0, 10, () -> this.technique.getValue() == 0 && this.sneak.getValue());
    public final IntProperty sneakBlocksMax = new IntProperty("sneak-blocks-max", 0, 0, 10, () -> this.technique.getValue() == 0 && this.sneak.getValue());
    public final FloatProperty sneakEdgeMin = new FloatProperty("sneak-edge-min", 0.01F, 0.01F, 1.3F, () -> this.technique.getValue() == 0 && this.sneak.getValue());
    public final FloatProperty sneakEdgeMax = new FloatProperty("sneak-edge-max", 0.05F, 0.01F, 1.3F, () -> this.technique.getValue() == 0 && this.sneak.getValue());
    public final BooleanProperty sneakOnGround = new BooleanProperty("sneak-on-ground", true, () -> this.technique.getValue() == 0 && this.sneak.getValue());

    public final BooleanProperty telly = new BooleanProperty("telly", false, () -> this.technique.getValue() == 0);
    public final ModeProperty tellyJumpAim = new ModeProperty(
        "telly-jump-aim", 1, new String[]{"LOOK_DOWN", "FREE_LOOK"},
        () -> this.technique.getValue() == 0 && this.telly.getValue()
    );
    public final IntProperty tellyStraightTicks = new IntProperty("telly-straight-ticks", 0, 0, 5, () -> this.technique.getValue() == 0 && this.telly.getValue());
    public final IntProperty tellyJumpDelayMin = new IntProperty("telly-jump-delay-min", 0, 0, 10, () -> this.technique.getValue() == 0 && this.telly.getValue());
    public final IntProperty tellyJumpDelayMax = new IntProperty("telly-jump-delay-max", 0, 0, 10, () -> this.technique.getValue() == 0 && this.telly.getValue());
    public final BooleanProperty down = new BooleanProperty("down", false, () -> this.technique.getValue() == 0);

    // ==================== Expand Mode Settings ====================
    public final IntProperty expandLength = new IntProperty("expand-length", 4, 1, 10, () -> this.technique.getValue() == 1);

    // ==================== GodBridge Mode Settings ====================
    public final BooleanProperty godbridgeJump = new BooleanProperty("godbridge-jump", true, () -> this.technique.getValue() == 2);
    public final BooleanProperty godbridgeSneak = new BooleanProperty("godbridge-sneak", false, () -> this.technique.getValue() == 2);
    public final BooleanProperty godbridgeStopInput = new BooleanProperty("godbridge-stop-input", false, () -> this.technique.getValue() == 2);
    public final BooleanProperty godbridgeBackwards = new BooleanProperty("godbridge-backwards", false, () -> this.technique.getValue() == 2);
    public final IntProperty godbridgeForceSneakBelow = new IntProperty("godbridge-force-sneak-below", 3, 0, 10, () -> this.technique.getValue() == 2);
    public final IntProperty godbridgeSneakMin = new IntProperty("godbridge-sneak-min", 1, 1, 10, () -> this.technique.getValue() == 2);
    public final IntProperty godbridgeSneakMax = new IntProperty("godbridge-sneak-max", 1, 1, 10, () -> this.technique.getValue() == 2);

    // ==================== Breezily Mode Settings ====================
    public final FloatProperty breezilyEdgeMin = new FloatProperty("breezily-edge-min", 0.45F, 0.25F, 0.5F, () -> this.technique.getValue() == 3);
    public final FloatProperty breezilyEdgeMax = new FloatProperty("breezily-edge-max", 0.5F, 0.25F, 0.5F, () -> this.technique.getValue() == 3);

    // ==================== HypixelKeepY Mode Settings ====================
    public final ModeProperty hkyRotStyle = new ModeProperty(
        "hypixel-keep-y-rotation-style", 0, new String[]{"DIAGONAL", "BACK", "NORMAL", "OFFSET"},
        () -> this.technique.getValue() == 4
    );
    public final FloatProperty hkyRotOffset = new FloatProperty("hypixel-keep-y-rotation-offset", 0.15F, 0.0F, 1.0F, () -> this.technique.getValue() == 4 && this.hkyRotStyle.getValue() == 3);
    public final BooleanProperty hkyAimCheck = new BooleanProperty("hypixel-keep-y-aim-check", true, () -> this.technique.getValue() == 4);
    public final BooleanProperty hkyStrictAimCheck = new BooleanProperty("hypixel-keep-y-strict-aim-check", true, () -> this.technique.getValue() == 4);
    public final IntProperty hkyStraightJumpBlocks = new IntProperty("hypixel-keep-y-straight-jump-blocks", 0, 0, 3, () -> this.technique.getValue() == 4);
    public final IntProperty hkyDiagJumpBlocks = new IntProperty("hypixel-keep-y-diagonal-jump-blocks", 0, 0, 3, () -> this.technique.getValue() == 4);
    public final IntProperty hkyStraightAirDelay = new IntProperty("hypixel-keep-y-straight-air-delay", 1, 0, 4, () -> this.technique.getValue() == 4);
    public final IntProperty hkyDiagAirDelay = new IntProperty("hypixel-keep-y-diagonal-air-delay", 1, 0, 4, () -> this.technique.getValue() == 4);
    public final BooleanProperty hkyOnRightClick = new BooleanProperty("hypixel-keep-y-on-right-click", false, () -> this.technique.getValue() == 4);
    public final FloatProperty hkyIdleAimSpeed = new FloatProperty("hypixel-keep-y-idle-aim-speed", 100.0F, 1.0F, 180.0F, () -> this.technique.getValue() == 4);

    // ==================== Rotation Settings ====================
    public final ModeProperty angleSmooth = new ModeProperty("angle-smooth", 0, new String[]{"LINEAR", "ACCELERATION", "SIGMOID"});
    public final FloatProperty linearHSpeedMin = new FloatProperty("linear-horizontal-speed-min", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 0);
    public final FloatProperty linearHSpeedMax = new FloatProperty("linear-horizontal-speed-max", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 0);
    public final FloatProperty linearVSpeedMin = new FloatProperty("linear-vertical-speed-min", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 0);
    public final FloatProperty linearVSpeedMax = new FloatProperty("linear-vertical-speed-max", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 0);

    public final FloatProperty accelYawMin = new FloatProperty("acceleration-yaw-min", 20.0F, 1.0F, 180.0F, () -> this.angleSmooth.getValue() == 1);
    public final FloatProperty accelYawMax = new FloatProperty("acceleration-yaw-max", 25.0F, 1.0F, 180.0F, () -> this.angleSmooth.getValue() == 1);
    public final FloatProperty accelPitchMin = new FloatProperty("acceleration-pitch-min", 20.0F, 1.0F, 180.0F, () -> this.angleSmooth.getValue() == 1);
    public final FloatProperty accelPitchMax = new FloatProperty("acceleration-pitch-max", 25.0F, 1.0F, 180.0F, () -> this.angleSmooth.getValue() == 1);
    public final BooleanProperty accelError = new BooleanProperty("acceleration-error", true, () -> this.angleSmooth.getValue() == 1);
    public final FloatProperty accelErrorYaw = new FloatProperty("acceleration-error-yaw", 0.1F, 0.01F, 1.0F, () -> this.angleSmooth.getValue() == 1 && this.accelError.getValue());
    public final FloatProperty accelErrorPitch = new FloatProperty("acceleration-error-pitch", 0.1F, 0.01F, 1.0F, () -> this.angleSmooth.getValue() == 1 && this.accelError.getValue());
    public final BooleanProperty constError = new BooleanProperty("constant-error", true, () -> this.angleSmooth.getValue() == 1);
    public final FloatProperty constErrorYaw = new FloatProperty("constant-error-yaw", 0.1F, 0.01F, 1.0F, () -> this.angleSmooth.getValue() == 1 && this.constError.getValue());
    public final FloatProperty constErrorPitch = new FloatProperty("constant-error-pitch", 0.1F, 0.01F, 1.0F, () -> this.angleSmooth.getValue() == 1 && this.constError.getValue());
    public final BooleanProperty sigmoidDecel = new BooleanProperty("sigmoid-deceleration", false, () -> this.angleSmooth.getValue() == 1);
    public final FloatProperty sigmoidDecelSharpness = new FloatProperty("sigmoid-deceleration-sharpness", 10.0F, 0.0F, 20.0F, () -> this.angleSmooth.getValue() == 1 && this.sigmoidDecel.getValue());
    public final FloatProperty sigmoidDecelHalfDist = new FloatProperty("sigmoid-deceleration-half-distance", 0.3F, 0.0F, 1.0F, () -> this.angleSmooth.getValue() == 1 && this.sigmoidDecel.getValue());

    public final FloatProperty sigmoidHSpeedMin = new FloatProperty("sigmoid-horizontal-speed-min", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 2);
    public final FloatProperty sigmoidHSpeedMax = new FloatProperty("sigmoid-horizontal-speed-max", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 2);
    public final FloatProperty sigmoidVSpeedMin = new FloatProperty("sigmoid-vertical-speed-min", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 2);
    public final FloatProperty sigmoidVSpeedMax = new FloatProperty("sigmoid-vertical-speed-max", 180.0F, 0.0F, 180.0F, () -> this.angleSmooth.getValue() == 2);
    public final FloatProperty sigmoidSharpness = new FloatProperty("sigmoid-sharpness", 10.0F, 0.0F, 20.0F, () -> this.angleSmooth.getValue() == 2);
    public final FloatProperty sigmoidHalfDist = new FloatProperty("sigmoid-half-distance", 0.3F, 0.0F, 1.0F, () -> this.angleSmooth.getValue() == 2);

    public final ModeProperty moveCorrection = new ModeProperty("move-correction", 2, new String[]{"OFF", "STRICT", "SILENT", "CHANGE_LOOK"});
    public final FloatProperty resetThreshold = new FloatProperty("reset-threshold", 2.0F, 1.0F, 180.0F);
    public final IntProperty ticksUntilReset = new IntProperty("ticks-until-reset", 5, 1, 30);
    public final BooleanProperty considerInventory = new BooleanProperty("consider-inventory", false);
    public final FloatProperty rotationVariance = new FloatProperty("rotation-variance", 0.3F, 0.0F, 3.0F);

    // ==================== Auto Block Settings ====================
    public final BooleanProperty autoBlock = new BooleanProperty("auto-block", true);
    public final BooleanProperty alwaysHoldBlock = new BooleanProperty("always-hold-block", false, this.autoBlock::getValue);
    public final IntProperty slotResetDelay = new IntProperty("slot-reset-delay", 5, 0, 40, this.autoBlock::getValue);
    public final IntProperty minStackCount = new IntProperty("min-stack-count", 1, 0, 64, this.autoBlock::getValue);

    // ==================== Prediction Settings ====================
    public final BooleanProperty prediction = new BooleanProperty("prediction", false);
    public final FloatProperty predBackoff = new FloatProperty("prediction-backoff", 0.2F, 0.0F, 0.4F, this.prediction::getValue);
    public final FloatProperty predCutoff = new FloatProperty("prediction-cutoff", 0.05F, 0.0F, 0.3F, this.prediction::getValue);
    public final IntProperty predWarmup = new IntProperty("prediction-warmup", 2, 0, 4, this.prediction::getValue);

    // ==================== Sprint Control Settings ====================
    public final BooleanProperty sprintControl = new BooleanProperty("sprint-control", false);
    public final ModeProperty sprintMode = new ModeProperty(
        "sprint-mode", 0,
        new String[]{"DO_NOT_CHANGE", "FORCE_SPRINT", "FORCE_NO_SPRINT", "NO_SPRINT_ON_PLACE", "NO_SPRINT_ON_GROUND", "KEEP_Y"},
        this.sprintControl::getValue
    );
    public final IntProperty sprintJumpFwdChance = new IntProperty("sprint-jump-forward-chance", 100, 0, 100, () -> this.sprintControl.getValue() && this.sprintMode.getValue() == 5);
    public final FloatProperty sprintMaxFlick = new FloatProperty("sprint-max-flick", 75.0F, 0.0F, 180.0F, () -> this.sprintControl.getValue() && this.sprintMode.getValue() == 5);
    public final BooleanProperty sprintBlinkJump = new BooleanProperty("sprint-blink-jump", true, () -> this.sprintControl.getValue() && this.sprintMode.getValue() == 5);

    // ==================== Acceleration / Strafe / StrafeOnJump / Clutch ====================
    public final BooleanProperty acceleration = new BooleanProperty("acceleration", false);
    public final FloatProperty accelMultiplier = new FloatProperty("acceleration-multiplier", 0.6F, 0.1F, 3.0F, this.acceleration::getValue);
    public final BooleanProperty accelOnGround = new BooleanProperty("acceleration-on-ground", false, this.acceleration::getValue);

    public final BooleanProperty strafe = new BooleanProperty("strafe", false);
    public final FloatProperty strafeSpeed = new FloatProperty("strafe-speed", 0.247F, 0.0F, 5.0F, this.strafe::getValue);
    public final BooleanProperty strafeHypixel = new BooleanProperty("strafe-hypixel", false, this.strafe::getValue);
    public final BooleanProperty strafeOnGround = new BooleanProperty("strafe-on-ground", false, this.strafe::getValue);

    public final BooleanProperty strafeOnJump = new BooleanProperty("strafe-on-jump", false);
    public final FloatProperty sojStraightMin = new FloatProperty("strafe-on-jump-straight-min", 0.48F, 0.1F, 1.0F, this.strafeOnJump::getValue);
    public final FloatProperty sojStraightMax = new FloatProperty("strafe-on-jump-straight-max", 0.49F, 0.1F, 1.0F, this.strafeOnJump::getValue);
    public final FloatProperty sojDiagMin = new FloatProperty("strafe-on-jump-diagonal-min", 0.48F, 0.1F, 1.0F, this.strafeOnJump::getValue);
    public final FloatProperty sojDiagMax = new FloatProperty("strafe-on-jump-diagonal-max", 0.49F, 0.1F, 1.0F, this.strafeOnJump::getValue);

    public final BooleanProperty clutch = new BooleanProperty("clutch", true);
    public final FloatProperty clutchSpeed = new FloatProperty("clutch-speed", 180.0F, 1.0F, 180.0F, this.clutch::getValue);
    public final FloatProperty clutchDistance = new FloatProperty("clutch-distance", 0.2F, 0.05F, 0.6F, this.clutch::getValue);
    public final BooleanProperty clutchStuck = new BooleanProperty("clutch-stuck", false, this.clutch::getValue);
    public final BooleanProperty clutchOnlyEssential = new BooleanProperty(
        "clutch-only-essential", false, () -> this.clutch.getValue() && this.clutchStuck.getValue()
    );
    public final IntProperty clutchEyeTick = new IntProperty("clutch-eye-tick", 2, 1, 20, this.clutch::getValue);
    public final IntProperty clutchHeightTick = new IntProperty("clutch-height-tick", 3, 1, 20, this.clutch::getValue);
    public final FloatProperty clutchGroundDistance = new FloatProperty("clutch-ground-distance", 3.0F, 0.5F, 20.0F, this.clutch::getValue);
    public final FloatProperty clutchStuckTime = new FloatProperty(
        "clutch-stuck-time", 5.0F, 0.5F, 30.0F, () -> this.clutch.getValue() && this.clutchStuck.getValue()
    );

    // ==================== Runtime Subsystems & State ====================
    private final RotationSystem.ScaffoldRotationManager rotationManager = new RotationSystem.ScaffoldRotationManager();
    private final RotationSystem.RotationJitter varianceJitter = new RotationSystem.RotationJitter();
    private final SilentHotbar silentHotbar = new SilentHotbar();
    private final BridgeLineTracker bridgeLineTracker = new BridgeLineTracker();
    private final Scaffold2Extras.PredictionController predictionController = new Scaffold2Extras.PredictionController();
    private final Scaffold2Extras.SprintControlController sprintController = new Scaffold2Extras.SprintControlController();
    private final Scaffold2Extras.SafeWalkOnEdgeController safeWalkOnEdgeController = new Scaffold2Extras.SafeWalkOnEdgeController();
    private final Scaffold2Extras.SneakController sneakController = new Scaffold2Extras.SneakController();
    private final Scaffold2Extras.TellyController tellyController = new Scaffold2Extras.TellyController();
    private final Scaffold2Extras.StrafeController strafeController = new Scaffold2Extras.StrafeController();
    private final Scaffold2Extras.ClutchController clutchController = new Scaffold2Extras.ClutchController();

    private final Scaffold2Modes.NormalMode normalMode = new Scaffold2Modes.NormalMode();
    private final Scaffold2Modes.ExpandMode expandMode = new Scaffold2Modes.ExpandMode();
    private final Scaffold2Modes.GodBridgeMode godBridgeMode = new Scaffold2Modes.GodBridgeMode();
    private final Scaffold2Modes.BreezilyMode breezilyMode = new Scaffold2Modes.BreezilyMode();
    private final Scaffold2Modes.HypixelKeepYMode hypixelKeepYMode = new Scaffold2Modes.HypixelKeepYMode();
    private final Scaffold2Modes.HypixelSprintMode hypixelSprintMode = new Scaffold2Modes.HypixelSprintMode();

    private int placeDelayTicks = 0;
    private int edgeSafetySneakTicks = 0;
    private int savedCameraMode = 0;
    private boolean autoF5Applied = false;
    private int startY = 0;
    private int hypixelJumpStartY = 0;
    private int groundTicksForHypixel = 2;
    private boolean hypixel2ExtraPlaced = false;
    private boolean climbedWhileAirborne = false;
    private boolean hypixel2StepUp = false;
    private Block selectedBlock = null;
    private PlacementEngine.BlockPlacement currentTarget = null;
    private RotationSystem.Rotation currentTargetRotation = null;
    private Geometry.Line currentBridgeLine = null;
    private MoveInput.DirectionalInput lastMovementInput = MoveInput.NONE;

    private static final class SlotStack {
        final int index;
        final ItemStack stack;

        SlotStack(int index, ItemStack stack) {
            this.index = index;
            this.stack = stack;
        }
    }

    public SCA() {
        super("SCA", false, 0);
        this.godBridgeMode.bindHost(this);
    }

    @Override
    public String[] getSuffix() {
        if (this.clutchController.isClutchActive()) {
            return new String[]{this.technique.getModeString(), "CLUTCH"};
        }
        return new String[]{this.technique.getModeString()};
    }

    public int getSpoofSlot() {
        return this.silentHotbar.isEnforced() ? this.silentHotbar.getClientsideSlot() : -1;
    }

    private boolean isReady() {
        return mc.thePlayer != null && mc.theWorld != null && mc.playerController != null;
    }

    private RotationSystem.SmootherConfig buildSmootherConfig() {
        RotationSystem.SmootherConfig cfg = new RotationSystem.SmootherConfig();
        cfg.smoothMode = this.angleSmooth.getValue();
        cfg.linearHMin = this.linearHSpeedMin.getValue();
        cfg.linearHMax = this.linearHSpeedMax.getValue();
        cfg.linearVMin = this.linearVSpeedMin.getValue();
        cfg.linearVMax = this.linearVSpeedMax.getValue();
        cfg.accelYawMin = this.accelYawMin.getValue();
        cfg.accelYawMax = this.accelYawMax.getValue();
        cfg.accelPitchMin = this.accelPitchMin.getValue();
        cfg.accelPitchMax = this.accelPitchMax.getValue();
        cfg.accelErrorEnabled = this.accelError.getValue();
        cfg.accelErrorYaw = this.accelErrorYaw.getValue();
        cfg.accelErrorPitch = this.accelErrorPitch.getValue();
        cfg.constErrorEnabled = this.constError.getValue();
        cfg.constErrorYaw = this.constErrorYaw.getValue();
        cfg.constErrorPitch = this.constErrorPitch.getValue();
        cfg.sigmoidDecelEnabled = this.sigmoidDecel.getValue();
        cfg.sigmoidDecelSharpness = this.sigmoidDecelSharpness.getValue();
        cfg.sigmoidDecelHalfDist = this.sigmoidDecelHalfDist.getValue();
        cfg.sigmoidHMin = this.sigmoidHSpeedMin.getValue();
        cfg.sigmoidHMax = this.sigmoidHSpeedMax.getValue();
        cfg.sigmoidVMin = this.sigmoidVSpeedMin.getValue();
        cfg.sigmoidVMax = this.sigmoidVSpeedMax.getValue();
        cfg.sigmoidSharpness = this.sigmoidSharpness.getValue();
        cfg.sigmoidHalfDist = this.sigmoidHalfDist.getValue();
        return cfg;
    }

    private PlacementEngine.SwingMode getSwingMode() {
        PlacementEngine.SwingMode[] vals = PlacementEngine.SwingMode.values();
        int idx = this.swing.getValue();
        return idx >= 0 && idx < vals.length ? vals[idx] : PlacementEngine.SwingMode.DO_NOT_HIDE;
    }

    @Override
    public RotationSystem.MovementCorrection getMovementCorrection() {
        RotationSystem.MovementCorrection[] vals = RotationSystem.MovementCorrection.values();
        int idx = this.moveCorrection.getValue();
        return idx >= 0 && idx < vals.length ? vals[idx] : RotationSystem.MovementCorrection.SILENT;
    }

    private List<SlotStack> findValidHotbarBlocks() {
        List<SlotStack> result = new ArrayList<>(9);
        if (!this.isReady()) {
            return result;
        }
        for (int i = 0; i <= 8; i++) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (PlacementEngine.isValidBlock(stack)) {
                result.add(new SlotStack(i, stack));
            }
        }
        return result;
    }

    private Integer findBestBlockSlot() {
        List<SlotStack> candidates = this.findValidHotbarBlocks();
        int minCount = this.minStackCount.getValue();
        Comparator<SlotStack> comp = (a, b) -> PlacementEngine.BLOCK_STACK_COMPARATOR.compare(a.stack, b.stack);
        SlotStack best = candidates.stream()
            .filter(s -> s.stack.stackSize > minCount)
            .max(comp)
            .orElseGet(() -> candidates.stream().max(comp).orElse(null));
        return best != null ? best.index : null;
    }

    private static int countIfValid(ItemStack stack) {
        return PlacementEngine.isValidBlock(stack) ? stack.stackSize : 0;
    }

    @Override
    public int getAvailableBlockCount() {
        if (!this.isReady()) {
            return 0;
        }
        int total = 0;
        if (this.autoBlock.getValue()) {
            for (SlotStack s : this.findValidHotbarBlocks()) {
                total += countIfValid(s.stack);
            }
        } else {
            total += countIfValid(mc.thePlayer.inventory.getStackInSlot(this.silentHotbar.getClientsideSlot()));
        }
        return total;
    }

    private boolean resolveAutoBlock(boolean holdingValidInClientSlot) {
        if (this.autoBlock.getValue() && !holdingValidInClientSlot) {
            Integer slot = this.findBestBlockSlot();
            if (slot != null) {
                this.silentHotbar.enforce(slot, this.slotResetDelay.getValue());
                return true;
            }
            this.silentHotbar.release();
            return false;
        }
        this.silentHotbar.release();
        return holdingValidInClientSlot;
    }

    @Override
    public boolean ensureBlockReady() {
        if (!this.isReady()) {
            return false;
        }
        ItemStack clientItem = mc.thePlayer.inventory.getStackInSlot(this.silentHotbar.getClientsideSlot());
        return this.resolveAutoBlock(PlacementEngine.isValidBlock(clientItem));
    }

    @Override
    public boolean passesMinDistance(MovingObjectPosition hit) {
        if (hit == null || hit.hitVec == null) {
            return false;
        }
        Vec3 delta = VecMath.sub(hit.hitVec, mc.thePlayer.getPositionEyes(1.0F));
        EnumFacing side = hit.sideHit;
        if (side != null && side.getAxis() != EnumFacing.Axis.Y) {
            double axisDist = (side != EnumFacing.NORTH && side != EnumFacing.SOUTH) ? delta.xCoord : delta.zCoord;
            if (Math.abs(axisDist) < this.minDistance.getValue()) {
                return false;
            }
        }
        return true;
    }

    private boolean isHypixel2ExtraBlock(BlockPos pos) {
        return this.sameY.getValue() == 4 && pos.getY() == this.startY + 1;
    }

    private boolean isHypixel2AirPlaceWindow() {
        if (!(this.technique.getValue() == 0 && this.telly.getValue()) || this.hypixel2ExtraPlaced || this.hypixel2StepUp) {
            return false;
        }
        if (PlayerSimulation.isMovingInput(mc.thePlayer) && !mc.thePlayer.onGround) {
            return mc.thePlayer.motionY <= 0.0 && mc.thePlayer.posY >= this.startY + 2.0;
        }
        return false;
    }

    private BlockPos getHypixel2StepTarget() {
        if (!this.isHypixel2AirPlaceWindow()) {
            return null;
        }
        BlockPos last = this.bridgeLineTracker.getLastPlacedBlock();
        return last != null && last.getY() == this.startY ? last.up() : null;
    }

    private BlockPos computeSameYPos(BlockPos base) {
        switch (this.sameY.getValue()) {
            case 0: // OFF
                return null;
            case 1: // ON
                if (!this.spaceClimb.getValue() || (!mc.gameSettings.keyBindJump.isKeyDown() && !this.climbedWhileAirborne)) {
                    return new BlockPos(base.getX(), this.startY, base.getZ());
                }
                return null;
            case 2: // FALLING
                return mc.thePlayer.motionY < 0.2 ? new BlockPos(base.getX(), this.startY, base.getZ()) : null;
            case 3: // HYPIXEL
                if (mc.thePlayer.motionY == -0.15233518685055708 && this.groundTicksForHypixel >= 2) {
                    this.groundTicksForHypixel = 0;
                    return new BlockPos(base.getX(), this.hypixelJumpStartY, base.getZ());
                }
                return new BlockPos(base.getX(), this.hypixelJumpStartY - 1, base.getZ());
            case 4: // HYPIXEL2
                if (!mc.gameSettings.keyBindJump.isKeyDown() && !this.climbedWhileAirborne) {
                    BlockPos extra = this.getHypixel2StepTarget();
                    if (extra != null) {
                        return extra;
                    }
                    return new BlockPos(base.getX(), this.startY, base.getZ());
                }
                return null;
            default:
                return null;
        }
    }

    @Override
    public BlockPos resolveTargetBlock(BlockPos feetPos) {
        if (this.technique.getValue() == 0 && this.down.getValue() && this.isDownActive()) {
            return feetPos.add(0, -2, 0);
        }
        if (this.sameY.getValue() == 4) {
            BlockPos sy = this.computeSameYPos(feetPos);
            if (sy != null) {
                return sy;
            }
        }
        if (!mc.thePlayer.movementInput.jump
            || (PlayerSimulation.isMovingInput(mc.thePlayer) && !mc.thePlayer.isCollidedHorizontally)) {
            BlockPos sy = this.computeSameYPos(feetPos);
            return sy != null ? sy : feetPos.add(0, -1, 0);
        }
        return feetPos.add(0, -1, 0);
    }

    private RotationSystem.Rotation getEffectiveRotation() {
        RotationSystem.Rotation rot = this.rotationManager.getCurrentRotation();
        return rot != null ? rot : RotationSystem.fromEntity(mc.thePlayer);
    }

    private void onBlockSuccessfullyPlaced(BlockPos placedPos) {
        if (!this.isHypixel2ExtraBlock(placedPos)) {
            this.bridgeLineTracker.recordPlacedBlock(placedPos);
        }
        this.sneakController.onBlockPlaced(
            this.technique.getValue() == 0 && this.sneak.getValue(),
            this.sneakBlocksMin.getValue(),
            this.sneakBlocksMax.getValue(),
            this.sneakEdgeMin.getValue(),
            this.sneakEdgeMax.getValue()
        );
        this.sprintController.onBlockPlaced();
        if (this.technique.getValue() == 4) {
            this.hypixelKeepYMode.onBlockPlaced();
        }
    }

    private PlacementEngine.BlockPlacement searchPlacementForTechnique(Vec3 pos, boolean sneaking, Geometry.Line line, ItemStack stack) {
        switch (this.technique.getValue()) {
            case 0:
                return this.normalMode.findPlacement(this, pos, sneaking, line, stack);
            case 1:
                return this.expandMode.findPlacement(this, pos, sneaking, stack);
            case 2:
                return this.godBridgeMode.findPlacement(this, pos, sneaking, stack);
            case 3:
                return this.breezilyMode.findPlacement(this, pos, sneaking, stack);
            case 4:
                return this.hypixelKeepYMode.findPlacement(this, pos, sneaking, line, stack);
            case 5:
            default:
                return null;
        }
    }

    private RotationSystem.Rotation targetRotationForTechnique(PlacementEngine.BlockPlacement placement) {
        switch (this.technique.getValue()) {
            case 0:
                return this.normalMode.getTargetRotation(this, placement);
            case 1:
                return this.expandMode.getTargetRotation(placement);
            case 2:
                return this.godBridgeMode.getTargetRotation(this, placement);
            case 3:
                return this.breezilyMode.getTargetRotation(this, placement);
            case 4:
                return this.hypixelKeepYMode.getTargetRotation(this, placement);
            case 5:
            default:
                return null;
        }
    }

    private MovingObjectPosition hitResultForTechnique(PlacementEngine.BlockPlacement placement, RotationSystem.Rotation rot) {
        switch (this.technique.getValue()) {
            case 0:
                return this.normalMode.getHitResult(this, placement, rot);
            case 1:
                return this.expandMode.getHitResult(placement, rot);
            case 4:
                return this.hypixelKeepYMode.getHitResult(this, placement, rot);
            case 2:
            case 3:
                return PlacementEngine.raycast(rot);
            case 5:
            default:
                return null;
        }
    }

    private PlacementEngine.BlockPlacement findClutchCandidate() {
        Vec3 realPos = PlayerSimulation.getPosition(mc.thePlayer);
        BlockPos below = VecMath.toBlockPos(realPos).down();
        return PlacementEngine.findClutchPlacement(
            below,
            realPos,
            mc.thePlayer.isSneaking(),
            this.rotationManager,
            Scaffold2Extras.ClutchController.CLUTCH_REACH
        );
    }

    private MovingObjectPosition resolveClutchHit(PlacementEngine.BlockPlacement placement, RotationSystem.Rotation activeRot) {
        if (placement == null) {
            return null;
        }
        MovingObjectPosition hit = PlacementEngine.raycast(activeRot, Scaffold2Extras.ClutchController.CLUTCH_REACH);
        if (hit != null && placement.matchesHitIgnoringMinY(hit)) {
            return hit;
        }
        if (placement.rotation != null
            && activeRot.angleTo(placement.rotation) <= 15.0F
            && VecMath.distanceToSqr(mc.thePlayer.getPositionEyes(1.0F), placement.getFaceHitVec())
                <= Scaffold2Extras.ClutchController.CLUTCH_REACH * Scaffold2Extras.ClutchController.CLUTCH_REACH) {
            return placement.toFaceHit();
        }
        return null;
    }

    private void updateGroundYState() {
        if (mc.thePlayer.onGround) {
            int underY = new BlockPos(mc.thePlayer).getY() - 1;
            this.hypixel2StepUp = !mc.gameSettings.keyBindJump.isKeyDown()
                && !this.climbedWhileAirborne
                && underY == this.startY + 1;
            if (!this.hypixel2StepUp) {
                this.startY = underY;
            }
            this.hypixel2ExtraPlaced = false;
            this.climbedWhileAirborne = false;
            this.groundTicksForHypixel++;
        }
        if (mc.gameSettings.keyBindJump.isKeyDown()) {
            this.hypixelJumpStartY = new BlockPos(mc.thePlayer).getY();
            this.groundTicksForHypixel = 2;
        }
    }

    private RotationSystem.RotationPlan buildRotationPlan(RotationSystem.Rotation target) {
        RotationSystem.SmootherConfig cfg = this.buildSmootherConfig();
        RotationSystem.RotationModifier smoother = RotationSystem.createAngleSmoother(cfg, this.rotationManager);
        RotationSystem.RotationPlan base = new RotationSystem.RotationPlan(
            target,
            java.util.Collections.singletonList(smoother),
            this.ticksUntilReset.getValue(),
            this.resetThreshold.getValue(),
            this.considerInventory.getValue(),
            this.getMovementCorrection()
        );
        if (this.technique.getValue() == 4 && !this.clutchController.isClutchActive()) {
            base = this.hypixelKeepYMode.buildPlan(target, base);
        }
        // Clutch wrapper
        base = Scaffold2Extras.ClutchController.wrapPlan(
            base,
            this.clutchController,
            this.clutch.getValue(),
            this.clutchSpeed.getValue(),
            this.clutchDistance.getValue(),
            this.clutchEyeTick.getValue(),
            this.clutchHeightTick.getValue(),
            this.currentTarget,
            this.rotationManager
        );
        // Variance jitter wrapper
        final double variance = this.rotationVariance.getValue();
        if (variance > 0.0) {
            final List<RotationSystem.RotationModifier> inner = base.modifiers;
            base = RotationSystem.wrapWithModifier(base, (plan, current, t) -> {
                RotationSystem.Rotation out = t;
                for (RotationSystem.RotationModifier mod : inner) {
                    out = mod.apply(plan, current, out);
                }
                return new RotationSystem.Rotation(this.varianceJitter.apply(out.yaw, variance), out.pitch);
            });
        }
        return base;
    }

    private void runRotationCalculation() {
        ItemStack stack;
        Integer bestSlot = this.findBestBlockSlot();
        if (bestSlot == null) {
            this.selectedBlock = null;
            stack = new ItemStack(Blocks.sandstone, 64);
        } else {
            stack = mc.thePlayer.inventory.getStackInSlot(bestSlot);
            this.selectedBlock = PlacementEngine.getBlockFromStack(stack);
        }

        Vec3 realPos = PlayerSimulation.getPosition(mc.thePlayer);
        Geometry.Line line = this.currentBridgeLine;
        boolean usePrediction = this.prediction.getValue() && !this.clutchController.isClutchActive();
        Vec3 pos = this.predictionController.predictPosition(
            line,
            usePrediction,
            this.predBackoff.getValue(),
            this.predCutoff.getValue(),
            this.predWarmup.getValue(),
            this.bridgeLineTracker
        );
        boolean usedPredictedPos = pos != null;
        if (pos == null) {
            pos = realPos;
        }

        boolean predictSneak = this.technique.getValue() == 0
            && !this.clutchController.isClutchActive()
            && this.sneakController.shouldSneak(
                this.sneak.getValue(),
                this.sneakOnGround.getValue(),
                this.isDownBridgingAir(),
                PlayerSimulation.getUntransformedInput()
            );

        PlacementEngine.BlockPlacement normalTarget = this.searchPlacementForTechnique(pos, predictSneak, line, stack);
        if (normalTarget == null && usedPredictedPos) {
            normalTarget = this.searchPlacementForTechnique(realPos, predictSneak, line, stack);
        }

        PlacementEngine.BlockPlacement clutchCand = null;
        boolean groundBeyond = this.clutch.getValue()
            && PlayerSimulation.isGroundBeyondDistance(mc.thePlayer, this.clutchGroundDistance.getValue());
        if (groundBeyond && (normalTarget == null || this.clutchController.isClutchActive())) {
            clutchCand = this.findClutchCandidate();
        }

        PlacementEngine.BlockPlacement evalTarget = clutchCand != null ? clutchCand : normalTarget;
        boolean clutchActive = this.clutchController.update(
            this.clutch.getValue(),
            this.clutchStuck.getValue(),
            this.clutchOnlyEssential.getValue(),
            this.clutchEyeTick.getValue(),
            this.clutchHeightTick.getValue(),
            this.clutchGroundDistance.getValue(),
            this.clutchStuckTime.getValue(),
            evalTarget,
            this.getAvailableBlockCount()
        );

        if (clutchActive) {
            if (clutchCand == null && groundBeyond) {
                clutchCand = this.findClutchCandidate();
            }
            this.currentTarget = clutchCand != null ? clutchCand : normalTarget;
            RotationSystem.Rotation targetRot = this.currentTarget != null ? this.currentTarget.rotation : null;
            this.currentTargetRotation = targetRot;
            if (targetRot != null) {
                this.rotationManager.requestRotation(this.buildRotationPlan(targetRot));
            }
            return;
        }

        this.currentTarget = normalTarget;
        RotationSystem.Rotation targetRot = this.targetRotationForTechnique(this.currentTarget);
        this.currentTargetRotation = targetRot;
        if (targetRot != null) {
            this.rotationManager.requestRotation(this.buildRotationPlan(targetRot));
        }
    }

    private void runPlacementTick() {
        if (!this.isReady()) {
            return;
        }

        boolean clutching = this.clutchController.isClutchActive();
        PlacementEngine.BlockPlacement target = this.currentTarget;
        RotationSystem.Rotation activeRot = this.getEffectiveRotation().normalize(this.rotationManager);
        MovingObjectPosition hit = clutching
            ? this.resolveClutchHit(target, activeRot)
            : this.hitResultForTechnique(target, activeRot);
        int delay = clutching ? 0 : RotationSystem.randomInt(this.delayMin.getValue(), this.delayMax.getValue());

        ItemStack clientItem = mc.thePlayer.inventory.getStackInSlot(this.silentHotbar.getClientsideSlot());
        boolean hasBlock = PlacementEngine.isValidBlock(clientItem);
        if (this.alwaysHoldBlock.getValue() || clutching) {
            hasBlock = this.resolveAutoBlock(hasBlock);
        }

        boolean hitValid = target != null && hit != null && (
            clutching
                ? target.matchesHitIgnoringMinY(hit)
                : (target.matchesHit(hit) && this.passesMinDistance(hit))
        );
        if (hitValid) {
            if (!this.alwaysHoldBlock.getValue() && !clutching) {
                hasBlock = this.resolveAutoBlock(hasBlock);
            }
            if (hasBlock) {
                final boolean[] placed = new boolean[]{false};
                Vec3 edgeBefore = !clutching && this.currentBridgeLine != null
                    ? this.predictionController.findPredictedEdge(this.currentBridgeLine)
                    : null;
                PlacementEngine.rightClickWithSwing(
                    hit,
                    this.silentHotbar,
                    () -> {
                        this.onBlockSuccessfullyPlaced(target.placedBlock);
                        this.currentTarget = null;
                        this.currentTargetRotation = null;
                        placed[0] = true;
                        return true;
                    },
                    () -> true,
                    this.getSwingMode()
                );
                if (placed[0]) {
                    if (this.isHypixel2ExtraBlock(target.placedBlock)) {
                        this.hypixel2ExtraPlaced = true;
                    }
                    if (!clutching) {
                        this.predictionController.recordPlacement(this.currentBridgeLine, edgeBefore, this.prediction.getValue());
                    }
                    this.placeDelayTicks = Math.max(0, delay - 1);
                }
            }
        }
    }

    private void enableAutoF5() {
        if (!this.autoF5Applied) {
            this.savedCameraMode = mc.gameSettings.thirdPersonView;
            mc.gameSettings.thirdPersonView = 1;
            this.autoF5Applied = true;
        }
    }

    private void disableAutoF5() {
        if (this.autoF5Applied) {
            this.autoF5Applied = false;
            if (mc.gameSettings.thirdPersonView == 1) {
                mc.gameSettings.thirdPersonView = this.savedCameraMode;
            }
        }
    }

    private void resetTransientState() {
        this.placeDelayTicks = 0;
        this.bridgeLineTracker.reset();
        this.predictionController.reset();
        this.silentHotbar.release();
        this.selectedBlock = null;
        this.edgeSafetySneakTicks = 0;
        this.currentTarget = null;
        this.currentTargetRotation = null;
        this.hypixel2ExtraPlaced = false;
        this.hypixel2StepUp = false;
        this.climbedWhileAirborne = false;
    }

    private void applyRotationToUpdateEvent(UpdateEvent event, RotationSystem.Rotation rot, RotationSystem.MovementCorrection corr) {
        if (rot == null) {
            return;
        }
        if (corr == RotationSystem.MovementCorrection.CHANGE_LOOK) {
            return;
        }
        event.setRotation(rot.yaw, rot.pitch, 3);
        if (corr == RotationSystem.MovementCorrection.STRICT || corr == RotationSystem.MovementCorrection.SILENT) {
            event.setMoveYaw(rot.yaw, 3);
        }
    }

    private void pushDynamicRotation(RotationSystem.Rotation rot, RotationSystem.MovementCorrection corr) {
        if (rot == null || mc.thePlayer == null || corr == RotationSystem.MovementCorrection.CHANGE_LOOK) {
            return;
        }
        float moveYaw = (corr == RotationSystem.MovementCorrection.STRICT || corr == RotationSystem.MovementCorrection.SILENT)
            ? rot.yaw
            : mc.thePlayer.rotationYaw;
        ((ISilentRotationHook) mc.thePlayer).myau$applyDynamicSilentRotation(rot.yaw, rot.pitch, moveYaw, 3);
    }

    // ==================== Lifecycle ====================
    @Override
    public void onEnabled() {
        if (this.autoF5.getValue()) {
            this.enableAutoF5();
        }
        if (mc.thePlayer != null) {
            this.startY = new BlockPos(mc.thePlayer).getY() - 1;
            this.hypixelJumpStartY = new BlockPos(mc.thePlayer).getY();
            this.groundTicksForHypixel = 2;
            this.bridgeLineTracker.reset();
        }
        this.sneakController.reset(
            this.sneakBlocksMin.getValue(),
            this.sneakBlocksMax.getValue(),
            this.sneakEdgeMin.getValue(),
            this.sneakEdgeMax.getValue()
        );
        this.tellyController.reset(this.tellyJumpDelayMin.getValue(), this.tellyJumpDelayMax.getValue());
        this.safeWalkOnEdgeController.reset(this.safeEdgeDistMin.getValue(), this.safeEdgeDistMax.getValue());
        this.sprintController.onEnable();
        this.strafeController.onEnable();
        this.clutchController.reset();
        this.breezilyMode.reset();
        this.hypixelKeepYMode.onEnable();
        this.hypixelSprintMode.onEnable();
    }

    @Override
    public void onDisabled() {
        this.disableAutoF5();
        this.resetTransientState();
        this.clutchController.stopClutch(true);
        this.clutchController.reset();
        this.sprintController.onDisable();
        this.strafeController.onDisable(this.strafe.getValue(), this.strafeHypixel.getValue());
        this.safeWalkOnEdgeController.reset(this.safeEdgeDistMin.getValue(), this.safeEdgeDistMax.getValue());
        if (this.technique.getValue() == 5) {
            this.hypixelSprintMode.onDisable(this);
        }
        this.rotationManager.clearPending();
    }

    @Override
    public void verifyValue(String propertyName) {
        if ("auto-f5".equals(propertyName) && this.isEnabled()) {
            if (this.autoF5.getValue()) {
                this.enableAutoF5();
            } else {
                this.disableAutoF5();
            }
        }
        if ("clutch".equals(propertyName) && !this.clutch.getValue()) {
            this.clutchController.stopClutch(true);
            this.clutchController.reset();
        } else if ("clutch-stuck".equals(propertyName) && !this.clutchStuck.getValue()) {
            this.clutchController.stopStuck(true);
        }
    }

    // ==================== Event Handlers ====================
    @EventTarget(priority = 50)
    public void onUpdate(UpdateEvent event) {
        PlayerSimulation.onTickUpdate();

        if (!this.isEnabled()) {
            this.clutchController.stopClutch(true);
            if (this.rotationManager.getCurrentRotation() != null || this.rotationManager.getEffectivePlan() != null) {
                this.rotationManager.update();
                RotationSystem.Rotation rot = this.rotationManager.getCurrentRotation();
                RotationSystem.RotationPlan plan = this.rotationManager.getEffectivePlan();
                if (rot != null && plan != null) {
                    this.applyRotationToUpdateEvent(event, rot, plan.movementCorrection);
                }
            }
            return;
        }

        if (!this.isReady()) {
            this.placeDelayTicks = 0;
            this.clutchController.stopClutch(false);
            return;
        }

        // Disable on death check
        if (this.disableOnDeath.getValue() && (mc.thePlayer.isDead || mc.thePlayer.getHealth() <= 0.0F)) {
            this.setEnabled(false);
            return;
        }

        // Priority 1001: SilentHotbar tick
        this.silentHotbar.onTickStart();
        this.updateGroundYState();

        // Priority 1000: SprintControl, HypixelKeepY, RotationManager (EventSub7 + update)
        this.sprintController.onTickStart();
        if (this.technique.getValue() == 4) {
            this.hypixelKeepYMode.onTickStart(this);
        }

        if (this.technique.getValue() != 5) {
            this.runRotationCalculation();
            this.rotationManager.update();
            RotationSystem.Rotation rot = this.rotationManager.getCurrentRotation();
            RotationSystem.RotationPlan plan = this.rotationManager.getEffectivePlan();
            if (rot != null && plan != null) {
                this.applyRotationToUpdateEvent(event, rot, plan.movementCorrection);
            }
        } else {
            PlacementEngine.BlockPlacement clutchCand = null;
            boolean groundBeyond = this.clutch.getValue()
                && PlayerSimulation.isGroundBeyondDistance(mc.thePlayer, this.clutchGroundDistance.getValue());
            if (groundBeyond) {
                clutchCand = this.findClutchCandidate();
            }
            boolean clutchActive = this.clutchController.update(
                this.clutch.getValue(),
                this.clutchStuck.getValue(),
                this.clutchOnlyEssential.getValue(),
                this.clutchEyeTick.getValue(),
                this.clutchHeightTick.getValue(),
                this.clutchGroundDistance.getValue(),
                this.clutchStuckTime.getValue(),
                clutchCand,
                this.getAvailableBlockCount()
            );
            if (clutchActive) {
                Integer bestSlot = this.findBestBlockSlot();
                this.selectedBlock = bestSlot == null
                    ? null
                    : PlacementEngine.getBlockFromStack(mc.thePlayer.inventory.getStackInSlot(bestSlot));
                this.currentTarget = clutchCand;
                RotationSystem.Rotation targetRot = clutchCand != null ? clutchCand.rotation : null;
                this.currentTargetRotation = targetRot;
                if (targetRot != null) {
                    this.rotationManager.requestRotation(this.buildRotationPlan(targetRot));
                }
                this.rotationManager.update();
                RotationSystem.Rotation rot = this.rotationManager.getCurrentRotation();
                RotationSystem.RotationPlan plan = this.rotationManager.getEffectivePlan();
                if (rot != null) {
                    this.hypixelSprintMode.syncRotation(rot);
                    this.applyRotationToUpdateEvent(event, rot, plan != null ? plan.movementCorrection : this.getMovementCorrection());
                }
            } else {
                this.currentTarget = null;
                this.currentTargetRotation = null;
                this.rotationManager.clearPending();
                RotationSystem.Rotation rot = this.hypixelSprintMode.onPreMotion(this);
                if (rot != null) {
                    this.applyRotationToUpdateEvent(event, rot, this.getMovementCorrection());
                }
            }
        }

        // Watchdog Tower (EventSub17)
        if (this.tower.getValue() == 1) {
            Scaffold2Extras.applyWatchdogTower(true);
        }

        // Priority 0: Telly ground ticks, Acceleration, Strafe, Main placement tick
        if (this.technique.getValue() == 0) {
            this.tellyController.onTick(this.telly.getValue());
        }
        Scaffold2Extras.applyAcceleration(this.acceleration.getValue(), this.accelOnGround.getValue(), this.accelMultiplier.getValue());
        this.strafeController.onTick(
            this.strafe.getValue(),
            this.strafeOnGround.getValue(),
            this.strafeHypixel.getValue(),
            this.strafeSpeed.getValue()
        );

        if (!mc.thePlayer.onGround && mc.gameSettings.keyBindJump.isKeyDown()) {
            this.climbedWhileAirborne = true;
        }
        if (this.clutchController.isClutchActive()) {
            this.placeDelayTicks = 0;
        }
        if (this.placeDelayTicks > 0) {
            this.placeDelayTicks--;
        } else if (this.technique.getValue() != 5 || this.clutchController.isClutchActive()) {
            this.runPlacementTick();
        }
    }

    @EventTarget(priority = 50)
    public void onMovementInput(RightClickDelayEvent event) {
        if (!this.isReady()) {
            return;
        }
        float rawForward = mc.thePlayer.movementInput.moveForward;
        float rawStrafe = mc.thePlayer.movementInput.moveStrafe;
        if (mc.thePlayer.movementInput.sneak) {
            rawForward /= 0.3F;
            rawStrafe /= 0.3F;
        }
        PlayerSimulation.setUntransformedInput(rawForward, rawStrafe);

        if (!this.isEnabled()) {
            // If rotation is still easing back after disable with SILENT move correction, keep silent input fix active
            RotationSystem.Rotation rot = this.rotationManager.getCurrentRotation();
            RotationSystem.RotationPlan plan = this.rotationManager.getEffectivePlan();
            if (rot != null && plan != null && plan.movementCorrection == RotationSystem.MovementCorrection.SILENT) {
                MoveInput.DirectionalInput raw = new MoveInput.DirectionalInput(rawForward, rawStrafe);
                MoveInput.DirectionalInput fixed = MoveInput.transformSilentInput(raw, mc.thePlayer.rotationYaw, rot.yaw);
                this.applyInputToPlayer(fixed, mc.thePlayer.movementInput.jump, mc.thePlayer.movementInput.sneak);
            }
            return;
        }

        MoveInput.DirectionalInput input = new MoveInput.DirectionalInput(rawForward, rawStrafe);
        boolean jump = mc.thePlayer.movementInput.jump;
        boolean sneak = mc.thePlayer.movementInput.sneak;

        boolean safeWalkClip = this.isSafeWalkClipActive();

        // Priority 500: reset simulation cache
        PlayerSimulation.resetCache(input, safeWalkClip);

        // Priority 0: HypixelKeepY auto-jump, Telly auto-jump
        if (this.technique.getValue() == 4 && this.hypixelKeepYMode.shouldAutoJump(this, input)) {
            jump = true;
        }
        if (this.technique.getValue() == 0
            && this.tellyController.shouldAutoJump(
                this.telly.getValue(),
                this.tellyJumpAim.getValue(),
                this.tellyStraightTicks.getValue(),
                this.getAvailableBlockCount(),
                this.rotationManager
            )) {
            jump = true;
        }
        PlayerSimulation.updateCache(input, true, safeWalkClip);

        // Priority -10: Bridge line + StabilizeMovement
        this.currentBridgeLine = null;
        this.lastMovementInput = input;
        if (!input.equals(MoveInput.NONE)) {
            this.currentBridgeLine = this.bridgeLineTracker.computeBridgeLine(input);
        }
        if (this.technique.getValue() == 0) {
            input = Scaffold2Extras.StabilizeMovementController.stabilize(
                this.stabilizeMovement.getValue(), input, jump, this.currentBridgeLine
            );
        }
        PlayerSimulation.updateCache(input, true, safeWalkClip);

        // Priority -50: Edge safety + GodBridge + Breezily + Sneak
        boolean edgeSafetyActive = !this.clutchController.isClutchActive()
            && this.edgeSafety.getValue()
            && (!this.edgeSafetyOnlyWhenClimbing.getValue() || mc.gameSettings.keyBindJump.isKeyDown());
        if (edgeSafetyActive) {
            if (this.edgeSafetySneakTicks > 0) {
                sneak = true;
                this.edgeSafetySneakTicks--;
            }
            RotationSystem.Rotation activeRot = this.getEffectiveRotation();
            Scaffold2Extras.EdgeSafetyProvider provider = this.technique.getValue() == 2 ? this.godBridgeMode : null;
            Scaffold2Extras.EdgeSafetyAction action = Scaffold2Extras.evaluateEdgeSafety(
                this.currentTarget,
                activeRot,
                provider,
                this.clutch.getValue(),
                this.clutchSpeed.getValue(),
                this.buildSmootherConfig(),
                this.rotationManager,
                this.getAvailableBlockCount()
            );
            if (action.jump) {
                jump = true;
            }
            if (action.stopInput) {
                input = MoveInput.NONE;
            }
            if (action.stepBack) {
                input = new MoveInput.DirectionalInput(false, true, input.left, input.right);
            }
            if (action.sneakTime > this.edgeSafetySneakTicks) {
                sneak = true;
                this.edgeSafetySneakTicks = action.sneakTime;
            }
        } else {
            this.edgeSafetySneakTicks = 0;
        }
        if (this.technique.getValue() == 3) {
            input = this.breezilyMode.onMovementInput(this, input);
        }
        if (this.technique.getValue() == 0 && !sneak
            && this.sneakController.shouldSneak(
                this.sneak.getValue(),
                this.sneakOnGround.getValue(),
                this.isDownBridgingAir(),
                input
            )) {
            sneak = true;
        }

        // Priority -100: SafeWalk OnEdge + Down
        if (this.safeWalk.getValue() == 2) {
            Scaffold2Extras.SafeWalkOnEdgeController.InputMutation mut =
                new Scaffold2Extras.SafeWalkOnEdgeController.InputMutation(input, jump, sneak);
            this.safeWalkOnEdgeController.onMovementInput(
                mut,
                this.safeEdgeDistMin.getValue(),
                this.safeEdgeDistMax.getValue(),
                this.safeEdgeKeepMin.getValue(),
                this.safeEdgeKeepMax.getValue(),
                this.safeEdgeMode.getValue(),
                this.safeEdgeSneakMin.getValue(),
                this.safeEdgeSneakMax.getValue(),
                this.safeEdgeJump.getValue(),
                safeWalkClip
            );
            input = mut.input;
            jump = mut.jump;
            sneak = mut.sneak;
        }
        if (this.technique.getValue() == 0 && this.isDownBridgingAir()) {
            sneak = false;
        }

        // Priority -500: SprintControl KeepY jump-forward rotation snap & HypixelSprint silent input
        RotationSystem.Rotation snapped = this.sprintController.onMovementInputKeepY(
            this.sprintControl.getValue(),
            this.sprintMode.getValue(),
            this.sprintJumpFwdChance.getValue(),
            this.sprintMaxFlick.getValue(),
            this.rotationVariance.getValue(),
            input,
            jump,
            this.rotationManager
        );
        if (snapped != null) {
            RotationSystem.RotationPlan plan = this.rotationManager.getEffectivePlan();
            this.pushDynamicRotation(snapped, plan != null ? plan.movementCorrection : this.getMovementCorrection());
        }

        // Apply silent movement correction transform (on final post-handler input)
        PlayerSimulation.setUntransformedInput(input.getForwardAxis(), input.getStrafeAxis());
        MoveInput.DirectionalInput finalInput = input;
        if (this.technique.getValue() == 5) {
            finalInput = this.hypixelSprintMode.onMovementInput(this, input);
        } else {
            RotationSystem.Rotation curRot = this.rotationManager.getCurrentRotation();
            RotationSystem.RotationPlan plan = this.rotationManager.getEffectivePlan();
            if (curRot != null && plan != null && plan.movementCorrection == RotationSystem.MovementCorrection.SILENT) {
                finalInput = MoveInput.transformSilentInput(input, mc.thePlayer.rotationYaw, curRot.yaw);
            }
        }
        this.applyInputToPlayer(finalInput, jump, sneak);
    }

    private void applyInputToPlayer(MoveInput.DirectionalInput input, boolean jump, boolean sneak) {
        float fwd = input.getForwardAxis();
        float str = input.getStrafeAxis();
        if (sneak) {
            fwd *= 0.3F;
            str *= 0.3F;
        }
        mc.thePlayer.movementInput.moveForward = fwd;
        mc.thePlayer.movementInput.moveStrafe = str;
        mc.thePlayer.movementInput.jump = jump;
        mc.thePlayer.movementInput.sneak = sneak;
    }

    @EventTarget(priority = 50)
    public void onMoveInput(MoveInputEvent event) {
        if (!this.isEnabled() || !this.isReady()) {
            return;
        }
        this.sprintController.applySprintState(
            this.sprintControl.getValue(),
            this.sprintMode.getValue(),
            PlayerSimulation.getUntransformedInput()
        );
    }

    @EventTarget(priority = 50)
    public void onJump(JumpEvent event) {
        if (!this.isEnabled() || !this.isReady()) {
            return;
        }
        if (this.technique.getValue() == 0) {
            this.normalMode.onJump();
            this.tellyController.onJump(this.telly.getValue(), this.tellyJumpDelayMin.getValue(), this.tellyJumpDelayMax.getValue());
        } else if (this.technique.getValue() == 4) {
            this.hypixelKeepYMode.onJump();
        }
        Scaffold2Extras.applyStrafeOnJump(
            this.strafeOnJump.getValue(),
            this.sojStraightMin.getValue(),
            this.sojStraightMax.getValue(),
            this.sojDiagMin.getValue(),
            this.sojDiagMax.getValue()
        );
        this.sprintController.onJump(
            this.sprintControl.getValue(),
            this.sprintMode.getValue(),
            this.sprintBlinkJump.getValue()
        );
    }

    @EventTarget(priority = 50)
    public void onLivingUpdate(LivingUpdateEvent event) {
        if (!this.isEnabled() || !this.isReady()) {
            return;
        }
        if (this.technique.getValue() == 5 && !this.clutchController.isClutchActive()) {
            this.hypixelSprintMode.onRenderHeadUpdate();
        }
    }

    @EventTarget
    public void onSafeWalk(SafeWalkEvent event) {
        if (!this.isEnabled() || !this.isReady()) {
            return;
        }
        if (this.safeWalk.getValue() == 1) {
            event.setSafeWalk(true);
        }
        if (this.technique.getValue() == 0 && this.isDownBridgingAir()) {
            event.setSafeWalk(false);
        }
    }

    @EventTarget
    public void onRender3D(Render3DEvent event) {
        this.rotationManager.onRenderFrame(event.getPartialTicks());
    }

    @EventTarget(priority = 50)
    public void onSendPacket(SendPacketEvent event) {
        if (this.isEnabled()) {
            if (this.sprintController.onSendPacket(event.getPacket(), event.isCancelled())) {
                event.setCancelled(true);
            }
        }
    }

    @EventTarget(priority = -2000)
    public void onSendPacketMonitor(SendPacketEvent event) {
        this.rotationManager.onPacket(event.getPacket(), event.isCancelled());
    }

    @EventTarget(priority = 50)
    public void onReceivePacket(ReceivePacketEvent event) {
        if (this.isEnabled()) {
            this.sprintController.onReceivePacket(event.getPacket(), event.isCancelled());
            if (this.disableOnDeath.getValue()
                && event.getPacket() instanceof S06PacketUpdateHealth
                && ((S06PacketUpdateHealth) event.getPacket()).getHealth() <= 0.0F) {
                this.setEnabled(false);
            }
        }
    }

    @EventTarget(priority = -2000)
    public void onReceivePacketMonitor(ReceivePacketEvent event) {
        this.rotationManager.onPacket(event.getPacket(), event.isCancelled());
    }

    @EventTarget
    public void onSwapItem(SwapItemEvent event) {
        if (this.isEnabled() && this.silentHotbar.isEnforced()) {
            int nextClientSlot = event.setSlot(this.silentHotbar.getClientsideSlot());
            this.silentHotbar.setClientsideSlot(nextClientSlot);
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        PlayerSimulation.onWorldLoad();
        this.silentHotbar.onWorldLoad();
        this.rotationManager.resetAll();
        this.sprintController.onWorldLoad();
        this.clutchController.stopClutch(false);
        this.clutchController.reset();
        if (this.isEnabled()) {
            this.resetTransientState();
            this.autoF5Applied = false;
            if (this.autoF5.getValue()) {
                this.enableAutoF5();
            }
        }
    }

    // ==================== Host Interface Implementation ====================
    @Override
    public MoveInput.DirectionalInput getLastMovementInput() {
        return this.lastMovementInput;
    }

    @Override
    public RotationSystem.ScaffoldRotationManager getRotationManager() {
        return this.rotationManager;
    }

    @Override
    public SilentHotbar getSilentHotbar() {
        return this.silentHotbar;
    }

    @Override
    public boolean isDownActive() {
        return this.technique.getValue() == 0 && this.down.getValue() && mc.gameSettings.keyBindSneak.isKeyDown();
    }

    @Override
    public boolean isDownBridgingAir() {
        return mc.thePlayer != null
            && this.isDownActive()
            && PlacementEngine.hasSolidTop(new BlockPos(mc.thePlayer).add(0, -2, 0));
    }

    @Override
    public boolean isTellyEnabled() {
        return this.technique.getValue() == 0 && this.telly.getValue();
    }

    @Override
    public int getTellyJumpAimMode() {
        return this.tellyJumpAim.getValue();
    }

    @Override
    public int getTellyStraightTicks() {
        return this.tellyStraightTicks.getValue();
    }

    @Override
    public Scaffold2Extras.TellyController getTellyController() {
        return this.tellyController;
    }

    @Override
    public int getNormalRotationMode() {
        return this.rotationMode.getValue();
    }

    @Override
    public int getExpandLength() {
        return this.expandLength.getValue();
    }

    @Override
    public EnumSet<Scaffold2Modes.GodBridgeAction> getGodBridgeActions() {
        EnumSet<Scaffold2Modes.GodBridgeAction> set = EnumSet.noneOf(Scaffold2Modes.GodBridgeAction.class);
        if (this.godbridgeJump.getValue()) set.add(Scaffold2Modes.GodBridgeAction.JUMP);
        if (this.godbridgeSneak.getValue()) set.add(Scaffold2Modes.GodBridgeAction.SNEAK);
        if (this.godbridgeStopInput.getValue()) set.add(Scaffold2Modes.GodBridgeAction.STOP_INPUT);
        if (this.godbridgeBackwards.getValue()) set.add(Scaffold2Modes.GodBridgeAction.BACKWARDS);
        return set;
    }

    @Override
    public int getGodBridgeForceSneakBelow() {
        return this.godbridgeForceSneakBelow.getValue();
    }

    @Override
    public int getGodBridgeSneakMin() {
        return this.godbridgeSneakMin.getValue();
    }

    @Override
    public int getGodBridgeSneakMax() {
        return this.godbridgeSneakMax.getValue();
    }

    @Override
    public float getBreezilyEdgeMin() {
        return this.breezilyEdgeMin.getValue();
    }

    @Override
    public float getBreezilyEdgeMax() {
        return this.breezilyEdgeMax.getValue();
    }

    @Override
    public int getHkyRotStyle() {
        return this.hkyRotStyle.getValue();
    }

    @Override
    public float getHkyRotOffset() {
        return this.hkyRotOffset.getValue();
    }

    @Override
    public boolean isHkyAimCheck() {
        return this.hkyAimCheck.getValue();
    }

    @Override
    public boolean isHkyStrictAimCheck() {
        return this.hkyStrictAimCheck.getValue();
    }

    @Override
    public int getHkyStraightJumpBlocks() {
        return this.hkyStraightJumpBlocks.getValue();
    }

    @Override
    public int getHkyDiagJumpBlocks() {
        return this.hkyDiagJumpBlocks.getValue();
    }

    @Override
    public int getHkyStraightAirDelay() {
        return this.hkyStraightAirDelay.getValue();
    }

    @Override
    public int getHkyDiagAirDelay() {
        return this.hkyDiagAirDelay.getValue();
    }

    @Override
    public boolean isHkyOnRightClick() {
        return this.hkyOnRightClick.getValue();
    }

    @Override
    public float getHkyIdleAimSpeed() {
        return this.hkyIdleAimSpeed.getValue();
    }

    @Override
    public boolean isSafeWalkClipActive() {
        if (this.technique.getValue() == 0 && this.isDownBridgingAir()) {
            return false;
        }
        return this.safeWalk.getValue() == 1;
    }
}
