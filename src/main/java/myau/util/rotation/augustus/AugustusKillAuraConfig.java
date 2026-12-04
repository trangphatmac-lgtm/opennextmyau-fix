package myau.util.rotation.augustus;

import java.util.List;
import java.util.function.BooleanSupplier;
import myau.property.Property;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.property.properties.ModeProperty;
import myau.util.rotation.augustus.math.HitVecCandidate;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.settings.PropertyCollector;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.settings.RangeConfig;
import myau.util.rotation.augustus.unoise3.UNoise3RotationEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class AugustusKillAuraConfig {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public static final int AUGUSTUS_MODE_START_INDEX = 4;
    public static final String[] ROTATION_MODES = new String[]{
        "NONE", "LEGIT", "SILENT", "LOCK_VIEW",
        "Basic", "Doubled", "Advanced", "Noise", "Turbo", "Noise2", "Noise3", "LegitTest"
    };

    private final PropertyCollector collector = new PropertyCollector();
    private final ModeProperty rotations;

    private final AugustusRotationState rotationState = new AugustusRotationState();
    private final AugustusRotationEngine engine;
    private final UNoise3RotationEngine noise3Engine;

    // RotationHandler settings
    public final ModeProperty updateMode;
    public final ModeProperty mouseSensMode;
    public final ModeProperty smoothBackRotate;
    public final RandomizedRangeConfig backYawSpeed;
    public final RandomizedRangeConfig backPitchSpeed;
    public final IntProperty backRotationSpeed;
    public final RandomizedRangeConfig backInventoryDelay;

    // Core KillAura rotation settings
    public final BooleanProperty lockView;
    public final RandomizedRangeConfig yawSpeed;
    public final RandomizedRangeConfig pitchSpeed;
    public final RandomizedRangeConfig yawAcceleration;
    public final RandomizedRangeConfig pitchAcceleration;
    public final BooleanProperty betterAcceleration;
    public final BooleanProperty interpolation;
    public final ModeProperty aimPoint;
    public final IntProperty bestHitboxV;
    public final IntProperty bestHitboxH;
    public final IntProperty nearestHitboxV;
    public final IntProperty nearestHitboxH;
    public final ModeProperty heuristics;
    public final ModeProperty randomType;
    public final BooleanProperty smartAim;
    public final BooleanProperty smartAimEntityCheck;
    public final BooleanProperty advancedRots;
    public final BooleanProperty advancedRotsNotAtTarget;
    public final BooleanProperty stopInsideTarget;
    public final BooleanProperty intave13;
    public final BooleanProperty ignoreNonFullBlocks;

    // FixRotation group
    public final ModeProperty fixRotationMode;
    public final IntProperty fixRotationChance;
    public final RandomizedRangeConfig maxFixRotationReach;
    public final IntProperty minFixRotationAngle;
    public final ModeProperty minDistCalcMode;
    public final FloatProperty minDistYaw;
    public final FloatProperty minDistPitch;
    public final FloatProperty minDistCombined;

    // Basic / Doubled
    public final FloatProperty randomStrength;

    // Advanced
    public final BooleanProperty advReducedRotate;
    public final IntProperty advReducedPct;
    public final BooleanProperty advSmartRotate;
    public final BooleanProperty advPitchOutliers;
    public final RandomizedRangeConfig advPitchOutliersAdd;
    public final RandomizedRangeConfig advPitchOutliersDelay;
    public final RangeConfig advInnerRadius;
    public final FloatProperty advBestHitXMinDist;
    public final FloatProperty advBestHitYMinDist;
    public final FloatProperty advMinAbsDist;
    public final FloatProperty advMaxXAbsDist;
    public final FloatProperty advMaxYAbsDist;
    public final RangeConfig advXRelDist;
    public final RangeConfig advYRelDist;
    public final IntProperty advMaxRotationAngle;

    // Noise (Noise1)
    public final IntProperty noise1MinAimSpeed;
    public final IntProperty noise1DynamicSpeed;
    public final IntProperty noise1ExtraAimSpeed;
    public final IntProperty noise1IdleAimProb;
    public final BooleanProperty noise1TestJitter;

    // Noise2 (Bezier)
    public final IntProperty noise2AimSpeed;
    public final FloatProperty noise2DecelPre;
    public final FloatProperty noise2DecelPost;
    public final RangeConfig noise2ReactionTime;
    public final RangeConfig noise2LookaheadTime;
    public final IntProperty noise2Attention;
    public final RangeConfig noise2PredInaccuracy;
    public final IntProperty noise2PredSmoothness;
    public final IntProperty noise2SuperCorrProb;
    public final RandomizedRangeConfig noise2SuperCorrDelay;
    public final BooleanProperty noise2AdditionalAccuracy;
    public final RangeConfig noise2YawOffset;
    public final RangeConfig noise2PitchOffset;
    public final FloatProperty noise2YawOffsetSpeed;
    public final FloatProperty noise2PitchOffsetSpeed;
    public final IntProperty noise2AdditionalInaccuracy;
    public final RangeConfig noise2OrthogonalScale;
    public final FloatProperty noise2MaxOrthogonalMovement;
    public final IntProperty noise2MaxAimpointAngleDiff;
    public final RandomizedRangeConfig noise2BestVecPitchInterp;
    public final RangeConfig noise2RotationOnTarget;
    public final BooleanProperty noise2SkipYawOutOfReach;
    public final BooleanProperty noise2SkipPitchOutOfReach;
    public final BooleanProperty noise2DuplicateEndPoint;
    public final BooleanProperty noise2AdaptCurve;

    // Turbo
    public final RandomizedRangeConfig turboAimSpeed;
    public final RandomizedRangeConfig turboAcceleration;
    public final FloatProperty turboBetterAccel;
    public final FloatProperty turboScale;
    public final RangeConfig turboTargetResponse;
    public final RangeConfig turboPlayerResponse;

    // Intave13 runtime tracking
    private int intave13Flags = 0;
    private long lastSwingPacketTimeMs = 0L;

    public AugustusKillAuraConfig(ModeProperty rotations) {
        this.rotations = rotations;

        BooleanSupplier isAug = this::isAugustusActive;
        BooleanSupplier isBasicOrDoubled = () -> this.isAugustusActive() && (this.isMode("Basic") || this.isMode("Doubled"));
        BooleanSupplier isAdvanced = () -> this.isAugustusActive() && this.isMode("Advanced");
        BooleanSupplier isNoise1 = () -> this.isAugustusActive() && this.isMode("Noise");
        BooleanSupplier isTurbo = () -> this.isAugustusActive() && this.isMode("Turbo");
        BooleanSupplier isNoise2 = () -> this.isAugustusActive() && this.isMode("Noise2");
        BooleanSupplier isNoise3 = () -> this.isAugustusActive() && this.isMode("Noise3");
        BooleanSupplier usesBasicSpeed = () -> this.isAugustusActive()
            && !this.getModeName().contains("Noise")
            && !this.isMode("Turbo")
            && !this.isMode("LegitTest");

        // RotationHandler group
        this.updateMode = this.collector.addMode("rotation-update-mode", 0, new String[]{"Vanilla", "Tick"}, isAug);
        this.mouseSensMode = this.collector.addMode("rotation-mouse-sensitivity-mode", 1, new String[]{"Default", "Advanced"}, isAug);
        this.smoothBackRotate = this.collector.addMode("rotation-smooth-back-rotate", 0, new String[]{"None", "Default", "New"}, isAug);
        this.backYawSpeed = this.collector.addRandomizedIntRange("rotation-back-yaw-speed", 18, 24, 0, 180, false,
            () -> this.isAugustusActive() && this.smoothBackRotate.getValue() == 1);
        this.backPitchSpeed = this.collector.addRandomizedIntRange("rotation-back-pitch-speed", 18, 24, 0, 180, false,
            () -> this.isAugustusActive() && this.smoothBackRotate.getValue() == 1);
        this.backRotationSpeed = this.collector.addInt("rotation-back-speed", 75, 0, 100,
            () -> this.isAugustusActive() && this.smoothBackRotate.getValue() == 2);
        this.backInventoryDelay = this.collector.addRandomizedIntRange("rotation-back-inventory-delay", 2, 4, 0, 10, false,
            () -> this.isAugustusActive() && this.smoothBackRotate.getValue() != 0);

        // General KillAura rotation controls
        this.lockView = this.collector.addBoolean("rotation-lock-view", false, () -> this.isAugustusActive() && !this.isLegitTest());
        this.interpolation = this.collector.addBoolean("rotation-interpolation", false, isAug);
        this.yawSpeed = this.collector.addRandomizedIntRange("rotation-yaw-speed", 30, 50, 1, 180, false, usesBasicSpeed);
        this.pitchSpeed = this.collector.addRandomizedIntRange("rotation-pitch-speed", 30, 50, 1, 180, false, usesBasicSpeed);
        BooleanSupplier usesBasicAccel = () -> usesBasicSpeed.getAsBoolean() && !this.interpolation.getValue();
        this.yawAcceleration = this.collector.addRandomizedFloatRange("rotation-yaw-acceleration", 15.0F, 20.0F, 1.0F, 180.0F, false, usesBasicAccel);
        this.pitchAcceleration = this.collector.addRandomizedFloatRange("rotation-pitch-acceleration", 15.0F, 20.0F, 1.0F, 180.0F, false, usesBasicAccel);
        this.betterAcceleration = this.collector.addBoolean("rotation-better-acceleration", false, usesBasicAccel);

        // Aim point & hitbox scaling
        this.aimPoint = this.collector.addMode("rotation-aim-point", 1, new String[]{"Head", "BestHitVec", "NearestHitVec"}, isAug);
        this.bestHitboxV = this.collector.addInt("rotation-best-hitbox-vertical", 100, 1, 100, () -> this.isAugustusActive() && this.aimPoint.getValue() == 1);
        this.bestHitboxH = this.collector.addInt("rotation-best-hitbox-horizontal", 100, 1, 100, () -> this.isAugustusActive() && this.aimPoint.getValue() == 1);
        this.nearestHitboxV = this.collector.addInt("rotation-nearest-hitbox-vertical", 100, 1, 100, () -> this.isAugustusActive() && this.aimPoint.getValue() == 2);
        this.nearestHitboxH = this.collector.addInt("rotation-nearest-hitbox-horizontal", 100, 1, 100, () -> this.isAugustusActive() && this.aimPoint.getValue() == 2);
        this.heuristics = this.collector.addMode("rotation-heuristics", 0, new String[]{"None", "Pattern1", "IntaveTest"}, isAug);
        this.randomType = this.collector.addMode("rotation-random-type", 1, new String[]{"Random", "SecureRandom", "Gaussian", "Intave"},
            () -> isBasicOrDoubled.getAsBoolean() || isAdvanced.getAsBoolean());

        this.smartAim = this.collector.addBoolean("rotation-smart-aim", true, isAug);
        this.smartAimEntityCheck = this.collector.addBoolean("rotation-smart-aim-entity-check", true,
            () -> this.isAugustusActive() && this.smartAim.getValue());
        this.advancedRots = this.collector.addBoolean("rotation-advanced-rotations", true, isAug);
        this.advancedRotsNotAtTarget = this.collector.addBoolean("rotation-advanced-rotations-not-at-target", false,
            () -> this.isAugustusActive() && this.advancedRots.getValue());
        this.stopInsideTarget = this.collector.addBoolean("rotation-stop-inside-target", false, isAug);
        this.intave13 = this.collector.addBoolean("rotation-intave13", false, isAug);
        this.ignoreNonFullBlocks = this.collector.addBoolean("rotation-ignore-non-full-blocks", false, isAug);

        // FixRotation group
        this.fixRotationMode = this.collector.addMode("rotation-fix-mode", 0, new String[]{"None", "OnlyWhenNeed", "Always"}, isAug);
        BooleanSupplier fixActive = () -> this.isAugustusActive() && this.fixRotationMode.getValue() != 0;
        this.fixRotationChance = this.collector.addInt("rotation-fix-chance", 100, 1, 100, fixActive);
        this.maxFixRotationReach = this.collector.addRandomizedFloatRange("rotation-fix-max-reach", 2.96F, 2.98F, 2.5F, 3.0F, false, fixActive);
        this.minFixRotationAngle = this.collector.addInt("rotation-fix-min-angle", 90, 0, 180, fixActive);
        this.minDistCalcMode = this.collector.addMode("rotation-fix-min-distance-mode", 0, new String[]{"None", "Separate", "Combined"}, fixActive);
        this.minDistYaw = this.collector.addFloat("rotation-fix-min-distance-yaw", 2.5F, 0.0F, 10.0F,
            () -> fixActive.getAsBoolean() && this.minDistCalcMode.getValue() == 1);
        this.minDistPitch = this.collector.addFloat("rotation-fix-min-distance-pitch", 2.5F, 0.0F, 10.0F,
            () -> fixActive.getAsBoolean() && this.minDistCalcMode.getValue() == 1);
        this.minDistCombined = this.collector.addFloat("rotation-fix-min-distance-combined", 2.5F, 0.0F, 10.0F,
            () -> fixActive.getAsBoolean() && this.minDistCalcMode.getValue() == 2);

        // Basic / Doubled
        this.randomStrength = this.collector.addFloat("rotation-random-strength", 1.25F, 0.01F, 5.0F, isBasicOrDoubled);

        // Advanced
        this.advReducedRotate = this.collector.addBoolean("advanced-reduced-rotate", false, isAdvanced);
        this.advReducedPct = this.collector.addInt("advanced-reduced-rotate-percentage", 100, 0, 100,
            () -> isAdvanced.getAsBoolean() && this.advReducedRotate.getValue());
        this.advSmartRotate = this.collector.addBoolean("advanced-smart-rotate", false, isAdvanced);
        this.advPitchOutliers = this.collector.addBoolean("advanced-pitch-outliers", false, isAdvanced);
        BooleanSupplier advOutVis = () -> isAdvanced.getAsBoolean() && this.advPitchOutliers.getValue();
        this.advPitchOutliersAdd = this.collector.addRandomizedFloatRange("advanced-pitch-outliers-add", 4.0F, 10.0F, 0.0F, 20.0F, true, advOutVis);
        this.advPitchOutliersDelay = this.collector.addRandomizedIntRange("advanced-pitch-outliers-delay", 15, 20, 1, 40, false, advOutVis);
        this.advInnerRadius = this.collector.addNamedFloatRange("advanced-inner-radius", "advanced-radius", 4.0F, 9.0F, 0.0F, 20.0F, isAdvanced);
        this.advBestHitXMinDist = this.collector.addFloat("advanced-best-hit-x-min-distance", 2.0F, 0.0F, 10.0F, isAdvanced);
        this.advBestHitYMinDist = this.collector.addFloat("advanced-best-hit-y-min-distance", 2.0F, 0.0F, 10.0F, isAdvanced);
        this.advMinAbsDist = this.collector.addFloat("advanced-min-absolute-distance", 0.5F, 0.0F, 10.0F, isAdvanced);
        this.advMaxXAbsDist = this.collector.addFloat("advanced-max-x-absolute-distance", 5.0F, 0.0F, 20.0F, isAdvanced);
        this.advMaxYAbsDist = this.collector.addFloat("advanced-max-y-absolute-distance", 20.0F, 0.0F, 20.0F, isAdvanced);
        this.advXRelDist = this.collector.addFloatRange("advanced-x-relative-distance", 0.5F, 10.0F, 0.0F, 20.0F, isAdvanced);
        this.advYRelDist = this.collector.addFloatRange("advanced-y-relative-distance", 0.5F, 10.0F, 0.0F, 20.0F, isAdvanced);
        this.advMaxRotationAngle = this.collector.addInt("advanced-max-rotation-angle", 90, 0, 180, isAdvanced);

        // Noise (Noise1)
        this.noise1MinAimSpeed = this.collector.addInt("noise-additional-min-aim-speed", 100, 0, 100, isNoise1);
        this.noise1DynamicSpeed = this.collector.addInt("noise-additional-dynamic-speed", 100, 0, 100, isNoise1);
        this.noise1ExtraAimSpeed = this.collector.addInt("noise-additional-aim-speed-if-needed", 100, 0, 100, isNoise1);
        this.noise1IdleAimProb = this.collector.addInt("noise-idle-aim-probability", 100, 0, 100, isNoise1);
        this.noise1TestJitter = this.collector.addBoolean("noise-test-jitter", false, isNoise1);

        // Noise2 (Bezier)
        this.noise2AimSpeed = this.collector.addInt("noise2-aim-speed", 75, 0, 100, isNoise2);
        this.noise2DecelPre = this.collector.addFloat("noise2-deceleration-factor-pre", 12.5F, 0.0F, 100.0F, isNoise2);
        this.noise2DecelPost = this.collector.addFloat("noise2-deceleration-factor-post", 0.0F, 0.0F, 100.0F, isNoise2);
        this.noise2ReactionTime = this.collector.addIntRange("noise2-reaction-time", 2, 4, 0, 6, isNoise2);
        this.noise2LookaheadTime = this.collector.addIntRange("noise2-lookahead-time", 2, 3, 0, 10, isNoise2);
        this.noise2Attention = this.collector.addInt("noise2-attention", 3, 2, 4, isNoise2);
        this.noise2PredInaccuracy = this.collector.addIntRange("noise2-prediction-inaccuracy", 0, 0, -100, 100, isNoise2);
        this.noise2PredSmoothness = this.collector.addInt("noise2-prediction-inaccuracy-smoothness", 0, 0, 100, isNoise2);
        this.noise2SuperCorrProb = this.collector.addInt("noise2-super-correction-probability", 100, 0, 100, isNoise2);
        BooleanSupplier superVis = () -> isNoise2.getAsBoolean() && this.noise2SuperCorrProb.getValue() > 0;
        this.noise2SuperCorrDelay = this.collector.addRandomizedIntRange("noise2-super-correction-delay", 0, 0, 0, 5, false, superVis);
        this.noise2AdditionalAccuracy = this.collector.addBoolean("noise2-additional-accuracy", false, superVis);
        this.noise2YawOffset = this.collector.addFloatRange("noise2-yaw-offset", 0.0F, 0.0F, -30.0F, 30.0F, isNoise2);
        this.noise2PitchOffset = this.collector.addFloatRange("noise2-pitch-offset", 0.0F, 0.0F, -30.0F, 30.0F, isNoise2);
        this.noise2YawOffsetSpeed = this.collector.addFloat("noise2-yaw-offset-speed", 0.0F, 0.0F, 100.0F, isNoise2);
        this.noise2PitchOffsetSpeed = this.collector.addFloat("noise2-pitch-offset-speed", 0.0F, 0.0F, 100.0F, isNoise2);
        this.noise2AdditionalInaccuracy = this.collector.addInt("noise2-additional-inaccuracy", 0, 0, 100, isNoise2);
        this.noise2OrthogonalScale = this.collector.addIntRange("noise2-orthogonal-scale", 0, 30, 0, 100, isNoise2);
        this.noise2MaxOrthogonalMovement = this.collector.addFloat("noise2-max-orthogonal-movement", 10.0F, 0.0F, 90.0F, isNoise2);
        this.noise2MaxAimpointAngleDiff = this.collector.addInt("noise2-max-aimpoint-angle-difference", 60, 1, 180, isNoise2);
        this.noise2BestVecPitchInterp = this.collector.addRandomizedIntRange("noise2-best-vector-pitch-interpolation", 0, 0, 0, 100, false, isNoise2);
        this.noise2RotationOnTarget = this.collector.addIntRange("noise2-rotation-on-target", 100, 100, 0, 100, isNoise2);
        this.noise2SkipYawOutOfReach = this.collector.addBoolean("noise2-skip-yaw-out-of-reach", true, isNoise2);
        this.noise2SkipPitchOutOfReach = this.collector.addBoolean("noise2-skip-pitch-out-of-reach", true, isNoise2);
        this.noise2DuplicateEndPoint = this.collector.addBoolean("noise2-duplicate-end-control-point", true, isNoise2);
        this.noise2AdaptCurve = this.collector.addBoolean("noise2-adapt-curve-if-needed", false, isNoise2);

        // Turbo
        this.turboAimSpeed = this.collector.addRandomizedIntRange("turbo-aim-speed", 20, 30, 0, 180, false, isTurbo);
        this.turboAcceleration = this.collector.addRandomizedFloatRange("turbo-acceleration", 2.0F, 4.0F, 2.0F, 20.0F, false, isTurbo);
        this.turboBetterAccel = this.collector.addFloat("turbo-better-acceleration", 0.0F, 0.0F, 1.0F, isTurbo);
        this.turboScale = this.collector.addFloat("turbo-scale", 1.5F, 1.0F, 7.0F, isTurbo);
        this.turboTargetResponse = this.collector.addIntRange("turbo-target-response", 3, 5, 1, 10, isTurbo);
        this.turboPlayerResponse = this.collector.addIntRange("turbo-player-response", 3, 5, 1, 10, isTurbo);

        // Engines
        this.engine = new AugustusRotationEngine(this.rotationState);
        this.noise3Engine = new UNoise3RotationEngine(
            this.collector,
            isNoise3,
            this.smartAim::getValue,
            this::getMouseSensMode,
            this::getUpdateMode
        );
        this.engine.noise3Engine = this.noise3Engine;

        // Regenerate Advanced candidates whenever radius or rotation mode changes
        this.advInnerRadius.onChange(this.collector, this::regenerateAdvancedCandidates);
        this.collector.onChanged(this.rotations.getName(), this::regenerateAdvancedCandidates);
        this.regenerateAdvancedCandidates();
    }

    public List<Property<?>> getProperties() {
        return this.collector.getProperties();
    }

    public void notifyPropertyChanged(String propertyName) {
        this.collector.notifyChanged(propertyName);
    }

    public boolean isAugustusActive() {
        return this.rotations.getValue() >= AUGUSTUS_MODE_START_INDEX;
    }

    public boolean isLockViewActive() {
        return this.isAugustusActive() && this.lockView.getValue() && !this.isLegitTest();
    }

    public String getModeName() {
        int idx = this.rotations.getValue();
        if (idx < 0 || idx >= ROTATION_MODES.length) {
            return "NONE";
        }
        return ROTATION_MODES[idx];
    }

    public boolean isMode(String name) {
        return name.equals(this.getModeName());
    }

    public boolean isLegitTest() {
        return this.isMode("LegitTest");
    }

    public String getMouseSensMode() {
        return this.mouseSensMode.getValue() == 0 ? "Default" : "Advanced";
    }

    public String getUpdateMode() {
        return this.updateMode.getValue() == 0 ? "Vanilla" : "Tick";
    }

    public String getSmoothBackRotateMode() {
        int v = this.smoothBackRotate.getValue();
        return v == 1 ? "Default" : (v == 2 ? "New" : "None");
    }

    public UNoise3RotationEngine getNoise3Engine() {
        return this.noise3Engine;
    }

    public AugustusRotationEngine getEngine() {
        return this.engine;
    }

    public AugustusRotationState getRotationState() {
        return this.rotationState;
    }

    public void regenerateAdvancedCandidates() {
        float radius = this.isMode("Advanced") ? (float) this.advInnerRadius.getMaxValue() : 20.0F;
        this.engine.generateDeltaCandidates(Math.max(0.1F, radius), 1000);
    }

    public void onEnable() {
        this.intave13Flags = 0;
        this.engine.reset();
        this.regenerateAdvancedCandidates();
        if (mc.thePlayer != null) {
            this.rotationState.syncToPlayer(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch);
        } else {
            this.rotationState.reset();
        }
    }

    public void onDisable() {
        this.intave13Flags = 0;
        this.engine.reset();
        this.rotationState.reset();
        FullBlockRaytraceFilter.INSTANCE.setFullBlockOnly(false);
    }

    public void onLoadWorld() {
        this.intave13Flags = 0;
        this.engine.reset();
        this.rotationState.reset();
    }

    public void beginTick(float playerYaw, float playerPitch) {
        this.rotationState.beginTick(playerYaw, playerPitch);
    }

    public boolean hasActiveRotationThisTick() {
        return this.rotationState.hasActiveRotation();
    }

    public void onNoTarget() {
        this.engine.reset();
    }

    public Rotation computeTargetRotation(
        EntityLivingBase target,
        float lastYaw,
        float lastPitch,
        double attackRange,
        boolean throughWalls
    ) {
        this.syncEngineSettings();
        boolean nonFull = this.ignoreNonFullBlocks.getValue();
        FullBlockRaytraceFilter.INSTANCE.setFullBlockOnly(nonFull);
        try {
            Vec3 smartVec = null;
            if (this.smartAim.getValue() && !throughWalls) {
                smartVec = this.findVisibleHitVec(target, attackRange, throughWalls);
            }
            Rotation out = this.engine.computeRotation(
                target,
                this.yawAcceleration,
                this.pitchAcceleration,
                this.yawSpeed,
                this.pitchSpeed,
                lastYaw,
                lastPitch,
                this.getModeName(),
                this.interpolation.getValue(),
                this.smartAim.getValue(),
                this.intave13.getValue(),
                this.randomStrength.getValue(),
                smartVec,
                this.advancedRots.getValue(),
                this.advancedRotsNotAtTarget.getValue(),
                this.heuristics.getModeString(),
                this.aimPoint.getModeString(),
                attackRange,
                this.bestHitboxV.getValue(),
                this.bestHitboxH.getValue(),
                this.nearestHitboxV.getValue(),
                this.nearestHitboxH.getValue(),
                this.intave13Flags,
                this.randomType.getModeString(),
                this.fixRotationMode.getModeString(),
                this.advSmartRotate.getValue(),
                this.advReducedRotate.getValue(),
                this.advPitchOutliers.getValue(),
                this.advPitchOutliersAdd,
                this.advPitchOutliersDelay,
                (double) this.advReducedPct.getValue(),
                this.advMaxXAbsDist.getValue(),
                this.advMaxYAbsDist.getValue(),
                this.advMinAbsDist.getValue(),
                (float) this.advXRelDist.getMinValue(),
                (float) this.advYRelDist.getMinValue(),
                (float) this.advXRelDist.getMaxValue(),
                (float) this.advYRelDist.getMaxValue(),
                (float) this.advMaxRotationAngle.getValue(),
                (float) this.advInnerRadius.getMinValue(),
                this.advBestHitXMinDist.getValue(),
                this.advBestHitYMinDist.getValue(),
                this.betterAcceleration.getValue(),
                this.fixRotationChance.getValue(),
                this.maxFixRotationReach.nextValue(),
                (double) this.minFixRotationAngle.getValue(),
                (double) this.minDistYaw.getValue(),
                (double) this.minDistPitch.getValue(),
                (double) this.minDistCombined.getValue(),
                this.minDistCalcMode.getModeString(),
                this.stopInsideTarget.getValue(),
                this.getMouseSensMode()
            );
            this.rotationState.setActiveRotation(out);
            return out;
        } finally {
            FullBlockRaytraceFilter.INSTANCE.setFullBlockOnly(false);
        }
    }

    public Rotation finishTick(float realYaw, float realPitch) {
        return this.rotationState.finishTick(
            realYaw,
            realPitch,
            this.getSmoothBackRotateMode(),
            this.backYawSpeed,
            this.backPitchSpeed,
            (double) this.backRotationSpeed.getValue(),
            this.backInventoryDelay,
            this.getMouseSensMode()
        );
    }

    public void onSendPacket(Packet<?> packet) {
        if (!this.isAugustusActive() || !this.intave13.getValue() || mc.thePlayer == null) {
            return;
        }
        if (packet instanceof C03PacketPlayer.C06PacketPlayerPosLook || packet instanceof C03PacketPlayer.C05PacketPlayerLook) {
            float playerYaw = mc.thePlayer.rotationYaw;
            float playerPitch = mc.thePlayer.rotationPitch;
            Rotation prev = this.rotationState.getPreviousRotation();
            double diff = (double) Math.abs(prev.yaw - playerYaw) + (double) Math.abs(prev.pitch - playerPitch);
            long elapsed = System.currentTimeMillis() - this.lastSwingPacketTimeMs;
            if (diff > 8.0 && elapsed < 4000L) {
                this.intave13Flags++;
                if (diff > 30.0 && elapsed < 250L) {
                    this.intave13Flags++;
                    if (diff > 60.0) {
                        this.intave13Flags++;
                    }
                }
            } else if (this.intave13Flags > 0) {
                if (diff >= 3.0 && elapsed <= 5000L) {
                    this.intave13Flags--;
                } else {
                    this.intave13Flags = 0;
                }
            }
        }
        if (packet instanceof C0APacketAnimation) {
            this.lastSwingPacketTimeMs = System.currentTimeMillis();
        }
    }

    private Vec3 findVisibleHitVec(EntityLivingBase entity, double range, boolean throughWalls) {
        if (entity == null || mc.thePlayer == null) {
            return null;
        }
        Vec3 primary = this.engine.selectEntityAimPoint(
            entity,
            this.aimPoint.getModeString(),
            this.bestHitboxV.getValue(),
            this.bestHitboxH.getValue(),
            this.nearestHitboxV.getValue(),
            this.nearestHitboxH.getValue(),
            this.rotationState.getPreviousRotation()
        );
        if (primary != null) {
            double dx = primary.xCoord - mc.thePlayer.posX;
            double dy = primary.yCoord - (mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight());
            double dz = primary.zCoord - mc.thePlayer.posZ;
            Rotation rot = new Rotation(
                (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI - 90.0),
                (float) (-(MathHelper.atan2(dy, (double) MathHelper.sqrt_double(dx * dx + dz * dz)) * 180.0 / Math.PI))
            );
            MovingObjectPosition hit = RayTraceUtil.rayTraceEntity(1.0F, rot, range + 3.0, 0.0);
            if (hit != null
                && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
                && hit.entityHit != null
                && (hit.entityHit.getEntityId() == entity.getEntityId() || !this.smartAimEntityCheck.getValue())) {
                return new Vec3(primary.xCoord, primary.yCoord, primary.zCoord);
            }
        }

        float border = entity.getCollisionBorderSize();
        AxisAlignedBB expanded = entity.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
        List<HitVecCandidate> candidates = MathStatisticsUtil.sampleBoxSurfacePoints(
            expanded,
            new HitVecCandidate(
                entity.posX - mc.thePlayer.posX,
                mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight(),
                entity.posZ - mc.thePlayer.posZ
            )
        );
        boolean anyVisible = false;
        int flagIndex = 1;
        for (HitVecCandidate cand : candidates) {
            cand.visibilityFlags = this.evaluateHitVecVisibility(cand.x, cand.y, cand.z, entity, range);
            if (cand.visibilityFlags[0] || cand.visibilityFlags[1]) {
                anyVisible = true;
            }
            if (cand.visibilityFlags[0]) {
                flagIndex = 0;
            }
        }
        if (anyVisible && (flagIndex == 0 || throughWalls)) {
            HitVecCandidate best = MathStatisticsUtil.findDensestHitVecCandidate(candidates, flagIndex);
            if (best != null) {
                return new Vec3(best.x, best.y, best.z);
            }
        }
        return null;
    }

    private boolean[] evaluateHitVecVisibility(double x, double y, double z, EntityLivingBase entity, double range) {
        if (McGeometryHelper.canEntityBeSeen(mc.thePlayer, x, y, z)) {
            double dx = x - mc.thePlayer.posX;
            double dy = y - (mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight());
            double dz = z - mc.thePlayer.posZ;
            Rotation rot = new Rotation(
                (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI - 90.0),
                (float) (-(MathHelper.atan2(dy, (double) MathHelper.sqrt_double(dx * dx + dz * dz)) * 180.0 / Math.PI))
            );
            MovingObjectPosition hit = RayTraceUtil.rayTraceEntity(1.0F, rot, range, 0.0);
            if (hit == null
                || hit.typeOfHit == MovingObjectPosition.MovingObjectType.MISS
                || (hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
                    && hit.entityHit != null
                    && hit.entityHit.getEntityId() == entity.getEntityId())) {
                return new boolean[]{hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY, true};
            }
        }
        return new boolean[]{false, false};
    }

    private void syncEngineSettings() {
        // Noise1
        this.engine.noiseMinAimSpeed = (double) this.noise1MinAimSpeed.getValue();
        this.engine.noiseDynamicSpeed = (double) this.noise1DynamicSpeed.getValue();
        this.engine.noiseExtraAimSpeed = (double) this.noise1ExtraAimSpeed.getValue();
        this.engine.noiseIdleAimProbability = (double) this.noise1IdleAimProb.getValue() / 100.0;
        this.engine.noiseTestJitterEnabled = this.noise1TestJitter.getValue();

        // Noise2 (exact OpenAugustus KillAura scaling formulas)
        this.engine.bezierAimSpeed = (double) this.noise2AimSpeed.getValue() / 100.0 * 8.0 + 2.0;
        this.engine.bezierPreDecelerationFactor = (double) this.noise2DecelPre.getValue() / 100.0 * 4.0 + 0.5;
        this.engine.bezierPostDecelerationFactor = (double) this.noise2DecelPost.getValue() / 100.0 * 4.0 + 1.0;
        this.engine.bezierMinReactionTime = MathHelper.clamp_int((int) this.noise2ReactionTime.getMinValue(), 0, 6);
        this.engine.bezierMaxReactionTime = MathHelper.clamp_int((int) this.noise2ReactionTime.getMaxValue(), 0, 6);
        this.engine.bezierAttentionWindow = this.noise2Attention.getValue();
        this.engine.bezierAdditionalInaccuracy = (double) this.noise2AdditionalInaccuracy.getValue() / 100.0 * 20.0;
        this.engine.bezierSuperCorrectionDelay = this.noise2SuperCorrDelay.nextInt(true);
        this.engine.bezierSuperCorrectionProbability = (double) this.noise2SuperCorrProb.getValue() / 100.0;
        this.engine.bezierAdditionalAccuracy = this.noise2AdditionalAccuracy.getValue();
        this.engine.bezierMinLookaheadTicks = (int) this.noise2LookaheadTime.getMinValue(true);
        this.engine.bezierMaxLookaheadTicks = (int) this.noise2LookaheadTime.getMaxValue(true);
        this.engine.bezierMinPredictionInaccuracy = this.noise2PredInaccuracy.getMinValue(true) / 100.0;
        this.engine.bezierMaxPredictionInaccuracy = this.noise2PredInaccuracy.getMaxValue(true) / 100.0;
        this.engine.bezierPredictionInaccuracySmoothness = (float) MathStatisticsUtil.lerp(
            0.016666666666666666, 0.05, 1.0 - (double) this.noise2PredSmoothness.getValue() / 100.0
        );
        this.engine.bezierBestVecPitchInterpolation = this.noise2BestVecPitchInterp.nextDouble(true) / 100.0;
        this.engine.bezierMinRotationOnTarget = this.noise2RotationOnTarget.getMinValue(true) / 100.0;
        this.engine.bezierMaxRotationOnTarget = this.noise2RotationOnTarget.getMaxValue(true) / 100.0;
        this.engine.bezierMaxOrthogonalMovement = (double) this.noise2MaxOrthogonalMovement.getValue();
        this.engine.bezierMinOrthogonalScale = this.noise2OrthogonalScale.getMinValue(true) / 100.0;
        this.engine.bezierMaxOrthogonalScale = this.noise2OrthogonalScale.getMaxValue(true) / 100.0;
        this.engine.bezierMaxAimpointAngleDiff = (double) this.noise2MaxAimpointAngleDiff.getValue();
        this.engine.bezierMinYawOffset = this.noise2YawOffset.getMinValue(true);
        this.engine.bezierMaxYawOffset = this.noise2YawOffset.getMaxValue(true);
        this.engine.bezierMinPitchOffset = this.noise2PitchOffset.getMinValue(true);
        this.engine.bezierMaxPitchOffset = this.noise2PitchOffset.getMaxValue(true);
        this.engine.bezierYawOffsetSpeed = (double) this.noise2YawOffsetSpeed.getValue() / 100.0 * 0.2;
        this.engine.bezierPitchOffsetSpeed = (double) this.noise2PitchOffsetSpeed.getValue() / 100.0 * 0.2;
        this.engine.bezierSkipYawOutOfReach = this.noise2SkipYawOutOfReach.getValue();
        this.engine.bezierSkipPitchOutOfReach = this.noise2SkipPitchOutOfReach.getValue();
        this.engine.bezierDuplicateEndControlPoint = this.noise2DuplicateEndPoint.getValue();
        this.engine.bezierAdaptCurveIfNeeded = this.noise2AdaptCurve.getValue();

        // Turbo
        this.engine.turboMinTargetResponseTicks = (int) this.turboTargetResponse.getMinValue(true);
        this.engine.turboMaxTargetResponseTicks = (int) this.turboTargetResponse.getMaxValue(true);
        this.engine.turboMinPlayerResponseTicks = (int) this.turboPlayerResponse.getMinValue(true);
        this.engine.turboMaxPlayerResponseTicks = (int) this.turboPlayerResponse.getMaxValue(true);
        this.engine.turboMinAcceleration = (float) ((int) this.turboAcceleration.getMinValue());
        this.engine.turboMaxAcceleration = (float) ((int) this.turboAcceleration.getMaxValue());
        this.engine.turboMinAimSpeed = (float) ((int) this.turboAimSpeed.getMinValue());
        this.engine.turboMaxAimSpeed = (float) ((int) this.turboAimSpeed.getMaxValue());
        this.engine.turboMinLeadDistanceScale = (double) this.turboScale.getValue();
        this.engine.turboBetterAccelerationFactor = (double) this.turboBetterAccel.getValue();
    }
}
