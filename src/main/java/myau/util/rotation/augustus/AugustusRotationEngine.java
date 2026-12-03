package myau.util.rotation.augustus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ThreadLocalRandom;
import myau.util.rotation.augustus.math.AugustusRandom;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.DoubleSampleWindow;
import myau.util.rotation.augustus.math.MathStatisticsUtil;
import myau.util.rotation.augustus.math.McGeometryHelper;
import myau.util.rotation.augustus.math.SimplexNoise;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import myau.util.rotation.augustus.simulation.AugustusPlayerSimulator;
import myau.util.rotation.augustus.simulation.CombatOptimizationUtil;
import myau.util.rotation.augustus.simulation.EntityMovementPredictor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public class AugustusRotationEngine {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public static TargetPositionTracker playerPositionTracker;
    public static TargetPositionTracker targetPositionTracker;

    private final AugustusRotationState rotationState;
    public final BezierRotationEngine bezierRotationEngine = new BezierRotationEngine();
    private final PredictiveAimSolver predictiveAimSolver = new PredictiveAimSolver();
    public Noise3RotationProvider noise3Engine;

    // Noise1 state & parameters
    public BezierCurve2D noiseBezierCurve;
    public int lastNoiseTick;
    public double noiseBezierProgress = 0.0;
    public double noiseBezierProgressVelocity = 0.0;
    public double noiseMinAimSpeed = 0.0;
    public double noiseDynamicSpeed = 0.0;
    public double noiseExtraAimSpeed = 0.0;
    public double noiseIdleAimProbability = 0.142;
    public boolean noiseTestJitterEnabled = false;
    private double lastTargetMinYaw = 0.0;
    private final DoubleSampleWindow yawChangeWindow = new DoubleSampleWindow(9);
    private Vec2d mouseVelocity = new Vec2d(0.0, 0.0);

    // Noise2 (Bezier) parameters
    public int bezierMinReactionTime = 0;
    public int bezierMaxReactionTime = 0;
    public int bezierAttentionWindow = 3;
    public int bezierMinLookaheadTicks = 2;
    public int bezierMaxLookaheadTicks = 2;
    public int bezierSuperCorrectionDelay = 0;
    public double bezierAimSpeed = 8.0;
    public double bezierAdditionalInaccuracy = 0.0;
    public double bezierSuperCorrectionProbability = 0.0;
    public double bezierPreDecelerationFactor = 1.0;
    public double bezierPostDecelerationFactor = 1.0;
    public boolean bezierAdditionalAccuracy = false;
    public double bezierMinOrthogonalScale = 0.0;
    public double bezierMaxOrthogonalScale = 0.3;
    public double bezierMaxAimpointAngleDiff = 60.0;
    public double bezierMinPredictionInaccuracy = 0.0;
    public double bezierMaxPredictionInaccuracy = 0.0;
    public float bezierPredictionInaccuracySmoothness = 0.05F;
    public double bezierBestVecPitchInterpolation = 0.0;
    public double bezierMinRotationOnTarget = 1.0;
    public double bezierMaxRotationOnTarget = 1.0;
    public double bezierMinYawOffset = -10.0;
    public double bezierMaxYawOffset = 10.0;
    public double bezierMinPitchOffset = 0.0;
    public double bezierMaxPitchOffset = 0.0;
    public double bezierYawOffsetSpeed = 0.05000000074505806;
    public double bezierPitchOffsetSpeed = 0.0;
    public double bezierMaxOrthogonalMovement = 10.0;
    public boolean bezierSkipYawOutOfReach = true;
    public boolean bezierSkipPitchOutOfReach = true;
    public boolean bezierAdaptCurveIfNeeded = false;
    public boolean bezierApplyRecordedMouseJitter = false;
    public boolean bezierDuplicateEndControlPoint = true;

    // Turbo parameters
    public int turboMinTargetResponseTicks = 3;
    public int turboMaxTargetResponseTicks = 5;
    public int turboMinPlayerResponseTicks = 4;
    public int turboMaxPlayerResponseTicks = 4;
    public float turboMinAcceleration = 3.0F;
    public float turboMaxAcceleration = 6.0F;
    public float turboMinAimSpeed = 20.0F;
    public float turboMaxAimSpeed = 30.0F;
    public double turboMinLeadDistanceScale = 1.5;
    public double turboBetterAccelerationFactor = 0.0;

    // Advanced & pattern state
    private final ArrayList<RotationDeltaCandidate> deltaCandidates = new ArrayList<>();
    private Rotation previousAdvancedRotation;
    private Rotation lastAdvancedRotation;
    private RotationDeltaCandidate lastSelectedCandidate;
    private double[] lastCandidateDelta = new double[]{0.0, 0.0};
    private int ticksSincePitchReset = 0;

    private Rotation previousTargetRotation = new Rotation();
    private Rotation currentTargetRotation = new Rotation();
    private EntityLivingBase lastTarget;
    private double lastYawSpeed = 0.0;
    private double lastPitchSpeed = 0.0;

    private Vec3 patternAimOffset = new Vec3(0.0, 0.0, 0.0);
    private double aimDeltaX;
    private double aimDeltaY;
    private double aimDeltaZ;
    private double intaveHitOffsetX;
    private double intaveHitOffsetY;
    private double intaveHitOffsetZ;
    private long intaveTestLastResetMs = System.currentTimeMillis();
    private int intaveTestResetIntervalMs = 2000;

    public AugustusRotationEngine(AugustusRotationState rotationState) {
        this.rotationState = rotationState;
    }

    public Rotation computeRotation(
        EntityLivingBase entity,
        RandomizedRangeConfig yawAccel,
        RandomizedRangeConfig pitchAccel,
        RandomizedRangeConfig yawSpeed,
        RandomizedRangeConfig pitchSpeed,
        float currentYaw,
        float currentPitch,
        String mode,
        boolean interpolation,
        boolean smartAim,
        boolean intave13,
        float randomStrength,
        Vec3 smartAimVec,
        boolean advancedRots,
        boolean notAtTarget,
        String aimPattern,
        String aimPoint,
        double range,
        int bestHitHeightPct,
        int bestHitWidthPct,
        int nearestHitHeightPct,
        int nearestHitWidthPct,
        int intave13Flags,
        String randomType,
        String fixRotationMode,
        boolean heuristics,
        boolean advNoRot,
        boolean advPitchReset,
        RandomizedRangeConfig advPitchResetOffset,
        RandomizedRangeConfig advPitchResetTicks,
        double advNoRotChance,
        float advMaxYawDiff,
        float advMaxPitchDiff,
        float advMinAngleDist,
        float advMinYawDeltaChange,
        float advMinPitchDeltaChange,
        float advMaxYawDeltaChange,
        float advMaxPitchDeltaChange,
        float advMaxTurnAngle,
        float advMinRadius,
        float advMinYawThreshold,
        float advMinPitchThreshold,
        boolean betterAccel,
        int fixRotationChance,
        double fixRotationMaxDist,
        double fixRotationMinAngle,
        double fixMinDistYaw,
        double fixMinDistPitch,
        double fixMinDistCombined,
        String fixMinDistMode,
        boolean stopInsideTarget,
        String mouseSensMode
    ) {
        if (entity == null || mc.thePlayer == null) {
            return new Rotation(currentYaw, currentPitch);
        }

        float maxYawStep = AugustusRandom.nextFloat(yawSpeed.getMinValue(), yawSpeed.getMaxValue());
        float maxPitchStep = AugustusRandom.nextFloat(pitchSpeed.getMinValue(), pitchSpeed.getMaxValue());

        Vec3 baseAimPoint = smartAim && smartAimVec != null
            ? smartAimVec
            : this.selectEntityAimPoint(entity, aimPoint, bestHitHeightPct, bestHitWidthPct, nearestHitHeightPct, nearestHitWidthPct, new Rotation(currentYaw, currentPitch));
        if (baseAimPoint == null) {
            baseAimPoint = new Vec3(entity.posX, entity.posY + (double) entity.getEyeHeight(), entity.posZ);
        }

        Vec3 rawDelta = new Vec3(
            baseAimPoint.xCoord - mc.thePlayer.posX,
            baseAimPoint.yCoord - (mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight()),
            baseAimPoint.zCoord - mc.thePlayer.posZ
        );

        Vec3 targetPoint = baseAimPoint;
        if (!"None".equals(aimPattern)) {
            targetPoint = this.applyAimPointPattern(entity, targetPoint, aimPattern, currentYaw, currentPitch, maxYawStep, maxPitchStep, interpolation, range);
        }

        this.aimDeltaX = targetPoint.xCoord - mc.thePlayer.posX;
        this.aimDeltaY = targetPoint.yCoord - (mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight());
        this.aimDeltaZ = targetPoint.zCoord - mc.thePlayer.posZ;

        float desiredYaw = (float) (Math.atan2(this.aimDeltaZ, this.aimDeltaX) * 180.0 / Math.PI - 90.0);
        float desiredPitch = (float) (-(MathHelper.atan2(this.aimDeltaY, (double) MathHelper.sqrt_double(this.aimDeltaX * this.aimDeltaX + this.aimDeltaZ * this.aimDeltaZ)) * 180.0 / Math.PI));
        float rawYaw = (float) (Math.atan2(rawDelta.zCoord, rawDelta.xCoord) * 180.0 / Math.PI - 90.0);
        float rawPitch = (float) (-(MathHelper.atan2(rawDelta.yCoord, (double) MathHelper.sqrt_double(rawDelta.xCoord * rawDelta.xCoord + rawDelta.zCoord * rawDelta.zCoord)) * 180.0 / Math.PI));

        boolean bypassAccel = false;
        if ("Noise".equals(mode)) {
            Rotation r = this.computeNoise1Rotation(entity, mc.thePlayer, currentYaw, currentPitch, (double) desiredYaw, (double) desiredPitch);
            desiredYaw = r.yaw;
            desiredPitch = r.pitch;
            bypassAccel = true;
        } else if ("Noise2".equals(mode)) {
            this.syncBezierConfig();
            Rotation r = this.bezierRotationEngine.computeRotation(
                entity, mc.thePlayer, currentYaw, currentPitch, (double) desiredYaw, (double) desiredPitch,
                new Vec3(this.aimDeltaX, this.aimDeltaY, this.aimDeltaZ), targetPoint
            );
            desiredYaw = r.yaw;
            desiredPitch = r.pitch;
            bypassAccel = true;
        } else if ("Turbo".equals(mode)) {
            this.syncTurboConfig();
            Rotation r = this.predictiveAimSolver.computeRotation(
                entity, mc.thePlayer, currentYaw, currentPitch, (double) desiredYaw, (double) desiredPitch,
                new Vec3(this.aimDeltaX, this.aimDeltaY, this.aimDeltaZ), targetPoint, this.rotationState
            );
            desiredYaw = r.yaw;
            desiredPitch = r.pitch;
            bypassAccel = true;
        } else if ("Noise3".equals(mode)) {
            if (this.noise3Engine != null) {
                Rotation r = this.noise3Engine.computeRotation(
                    entity, mc.thePlayer, currentYaw, currentPitch, (double) desiredYaw, (double) desiredPitch,
                    new Vec3(this.aimDeltaX, this.aimDeltaY, this.aimDeltaZ), targetPoint
                );
                desiredYaw = r.yaw;
                desiredPitch = r.pitch;
                bypassAccel = true;
            }
        } else if ("LegitTest".equals(mode)) {
            desiredYaw = mc.thePlayer.rotationYaw;
            desiredPitch = mc.thePlayer.rotationPitch;
            bypassAccel = true;
        }

        if (stopInsideTarget && this.aimDeltaX == 0.0 && this.aimDeltaZ == 0.0) {
            desiredYaw = currentYaw;
            if (this.aimDeltaY == 0.0) {
                desiredPitch = currentPitch;
            }
        }

        this.updateTargetRotationHistory(entity, updateAngle(currentYaw, desiredYaw, 180.0F), updateAngle(currentPitch, desiredPitch, 180.0F));

        float outYaw;
        float outPitch;
        if (interpolation) {
            outYaw = AugustusGcdUtil.interpolateAngleIfLarge(currentYaw, desiredYaw, maxYawStep / AugustusRandom.nextFloat(170.0F, 180.0F));
            outPitch = AugustusGcdUtil.interpolateAngleIfLarge(currentPitch, desiredPitch, maxPitchStep / AugustusRandom.nextFloat(170.0F, 180.0F));
        } else {
            float yawAccStep = (float) yawAccel.nextDouble();
            float pitchAccStep = (float) pitchAccel.nextDouble();
            double avgYawAcc = yawAccel.getMinValue() + (yawAccel.getMaxValue() - yawAccel.getMinValue()) / 2.0;
            double avgPitchAcc = pitchAccel.getMinValue() + (pitchAccel.getMaxValue() - pitchAccel.getMinValue()) / 2.0;
            if (avgYawAcc <= 0.0) {
                avgYawAcc = 1.0E-6;
            }
            if (avgPitchAcc <= 0.0) {
                avgPitchAcc = 1.0E-6;
            }

            float remYaw = updateAngle(currentYaw, desiredYaw, 180.0F) - currentYaw;
            float remPitch = updateAngle(currentPitch, desiredPitch, 180.0F) - currentPitch;

            double targetYawDelta = betterAccel ? (double) Math.abs(this.previousTargetRotation.yaw - this.currentTargetRotation.yaw) : 0.0;
            double yawTicks = Math.abs((double) remYaw / Math.max(this.lastYawSpeed, 1.0));
            double yawStopTicks = Math.abs((this.lastYawSpeed - targetYawDelta) / avgYawAcc);
            float nextYawSpeed = MathHelper.clamp_float((float) (Math.abs(this.lastYawSpeed) + (double) (yawTicks > yawStopTicks ? yawAccStep : -yawAccStep)), 0.0F, maxYawStep);
            outYaw = updateAngle(currentYaw, desiredYaw, bypassAccel ? 180.0F : nextYawSpeed);

            double targetPitchDelta = betterAccel ? (double) Math.abs(this.previousTargetRotation.pitch - this.currentTargetRotation.pitch) : 0.0;
            double pitchTicks = Math.abs((double) remPitch / Math.max(this.lastPitchSpeed, 1.0));
            double pitchStopTicks = Math.abs((this.lastPitchSpeed - targetPitchDelta) / avgPitchAcc);
            float nextPitchSpeed = MathHelper.clamp_float((float) (Math.abs(this.lastPitchSpeed) + (double) (pitchTicks > pitchStopTicks ? pitchAccStep : -pitchAccStep)), 0.0F, maxPitchStep);
            outPitch = updateAngle(currentPitch, desiredPitch, bypassAccel ? 180.0F : nextPitchSpeed);

            this.lastYawSpeed = (double) Math.abs(outYaw - currentYaw);
            this.lastPitchSpeed = (double) Math.abs(outPitch - currentPitch);
        }

        if ("Basic".equals(mode)) {
            outYaw += this.sampleRandomOffset(randomType, (double) randomStrength, outPitch);
            outPitch += this.sampleRandomOffset(randomType, (double) randomStrength, outYaw);
        } else if ("Doubled".equals(mode)) {
            float y1 = this.sampleRandomOffset(randomType, (double) randomStrength, outPitch);
            float y2 = this.sampleRandomOffset(randomType, (double) randomStrength, outPitch);
            float y3 = this.sampleRandomOffset(randomType, (double) randomStrength, outPitch);
            float y4 = this.sampleRandomOffset(randomType, (double) randomStrength, outPitch);
            float p1 = this.sampleRandomOffset(randomType, (double) randomStrength, outYaw);
            float p2 = this.sampleRandomOffset(randomType, (double) randomStrength, outYaw);
            float p3 = this.sampleRandomOffset(randomType, (double) randomStrength, outYaw);
            float p4 = this.sampleRandomOffset(randomType, (double) randomStrength, outYaw);
            outYaw += AugustusRandom.nextSecureFloat((double) Math.min(y1, y2), (double) Math.max(y1, y2));
            outYaw += AugustusRandom.nextSecureFloat((double) Math.min(y3, y4), (double) Math.max(y3, y4));
            outPitch += AugustusRandom.nextSecureFloat((double) Math.min(p1, p2), (double) Math.max(p1, p2));
            outPitch += AugustusRandom.nextSecureFloat((double) Math.min(p3, p4), (double) Math.max(p3, p4));
        } else if ("Advanced".equals(mode)) {
            Rotation adv = this.computeAdvancedRotation(
                true, entity, outYaw, outPitch, currentYaw, currentPitch, randomType,
                desiredYaw, desiredPitch, advNoRotChance, advNoRot, advPitchReset,
                advPitchResetOffset, advPitchResetTicks, range, heuristics,
                advMaxYawDiff, advMaxPitchDiff, advMinAngleDist, advMinYawDeltaChange, advMinPitchDeltaChange,
                advMaxYawDeltaChange, advMaxPitchDeltaChange, advMaxTurnAngle, advMinRadius,
                advMinYawThreshold, advMinPitchThreshold, mouseSensMode
            );
            if (this.aimDeltaX != 0.0 || this.aimDeltaZ != 0.0) {
                outYaw = adv.yaw;
            }
            if (this.aimDeltaX != 0.0 || this.aimDeltaZ != 0.0 || this.aimDeltaY != 0.0) {
                outPitch = adv.pitch;
            }
        }

        if (advancedRots) {
            boolean skipArc = false;
            if (notAtTarget) {
                MovingObjectPosition hit = RayTraceUtil.rayTraceEntity(
                    1.0F, updateAngle(currentYaw, desiredYaw, 180.0F), updateAngle(currentPitch, desiredPitch, 180.0F), 6.0, 0.0
                );
                skipArc = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && hit.entityHit instanceof EntityLivingBase;
            }
            if (!skipArc) {
                outPitch += (float) (Math.sin(0.06981317007977318 * (double) (updateAngle(currentYaw, desiredYaw, 180.0F) - outYaw)) * 8.0);
            }
        }

        if (intave13 && intave13Flags > 9) {
            outYaw = currentYaw + AugustusRandom.nextFloat(-0.5, 0.5);
            outPitch = currentPitch + AugustusRandom.nextFloat(-0.5, 0.5);
        }

        Rotation gcd = applyGcdFix(outYaw, outPitch, currentYaw, currentPitch, mouseSensMode);
        outYaw = gcd.yaw;
        outPitch = gcd.pitch;

        Vec3 aimDelta = new Vec3(this.aimDeltaX, this.aimDeltaY, this.aimDeltaZ);
        if (!"None".equals(fixRotationMode)
            && ("Always".equals(fixRotationMode) || entity.hurtTime <= 2 || CombatOptimizationUtil.shouldReduceSprintKnockback(entity, currentYaw))
            && Math.random() <= (double) fixRotationChance / 100.0
            && (McGeometryHelper.length(aimDelta) <= range || (double) McGeometryHelper.getDistanceToEntityBox(mc.thePlayer, entity) <= range)) {
            MovingObjectPosition curHit = RayTraceUtil.rayTraceEntity(1.0F, outYaw, outPitch, range, 0.0);
            if (curHit != null && !(curHit.entityHit instanceof EntityLivingBase)) {
                curHit = RayTraceUtil.rayTraceEntity(1.0F, outYaw, outPitch, 6.0, 0.0);
                MovingObjectPosition rawHit = RayTraceUtil.rayTraceEntity(1.0F, rawYaw, rawPitch, 6.0, 0.0);
                if (curHit != null && rawHit != null && curHit.entityHit instanceof EntityLivingBase && rawHit.entityHit == curHit.entityHit) {
                    Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
                    AxisAlignedBB box = EntityBoundsUtil.createPlayerBoundingBox(McGeometryHelper.getInterpolatedPos(entity, 1.0F), true);
                    double[] yawRange = HitboxAngleUtil.getYawRange(eyes, box);
                    double[] pitchRange = HitboxAngleUtil.getPitchRange(eyes, box);
                    double normRawYaw = HitboxAngleUtil.getNormalizedYawInBox(box, eyes, MathHelper.wrapAngleTo180_double((double) rawYaw));
                    double normRawPitch = HitboxAngleUtil.getNormalizedPitchInBox(box, eyes, (double) rawPitch);
                    double normCurYaw = HitboxAngleUtil.getNormalizedYawInBox(box, eyes, MathHelper.wrapAngleTo180_double((double) currentYaw));
                    double normCurPitch = HitboxAngleUtil.getNormalizedPitchInBox(box, eyes, (double) currentPitch);
                    Rotation hist1 = null;
                    Rotation hist2 = null;

                    for (int k = 0; k <= 50; k++) {
                        double t = (double) k / 50.0;
                        double candYaw = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(yawRange, MathStatisticsUtil.lerp(normCurYaw, normRawYaw, t)));
                        double candPitch = HitboxAngleUtil.lerpRange(pitchRange, MathStatisticsUtil.lerp(normCurPitch, normRawPitch, t));
                        Rotation candRot = applyGcdFix(updateAngle(currentYaw, (float) candYaw, 180.0F), (float) candPitch, currentYaw, currentPitch, mouseSensMode);
                        MovingObjectPosition cast = RayCastUtil.rayCast(1.0F, candRot.yaw, candRot.pitch);
                        if (cast != null && cast.entityHit instanceof EntityLivingBase) {
                            AxisAlignedBB hitBox = cast.entityHit.getEntityBoundingBox();
                            this.intaveHitOffsetX = cast.hitVec.xCoord - hitBox.minX;
                            this.intaveHitOffsetY = cast.hitVec.yCoord - hitBox.minY;
                            this.intaveHitOffsetZ = cast.hitVec.zCoord - hitBox.minZ;
                            this.intaveTestLastResetMs = System.currentTimeMillis();
                            if (!(McGeometryHelper.length(cast.hitVec.subtract(eyes)) > fixRotationMaxDist)) {
                                if (hist1 == null && this.rotationState != null) {
                                    BoundedHistoryList<Rotation> hist = this.rotationState.getRotationHistory();
                                    for (int m = hist.size() - 1; m >= 0 && hist2 == null; m--) {
                                        Rotation entry = hist.get(m);
                                        if (hist1 == null && !candRot.equalsRotation(entry)) {
                                            hist1 = entry;
                                        } else if (hist1 != null && !hist1.equalsRotation(entry)) {
                                            hist2 = entry;
                                        }
                                    }
                                    if (hist1 == null) {
                                        hist1 = this.rotationState.getPreviousRotation();
                                    }
                                    if (hist2 == null) {
                                        hist2 = this.rotationState.getLastTickRotation();
                                    }
                                }
                                double turnAngle = computeAngleBetweenRotations(candRot, hist1, hist2);
                                if (turnAngle == 0.0 || !(turnAngle < fixRotationMinAngle)) {
                                    double dy = EntityBoundsUtil.getShortestSignedAngleDelta(
                                        (double) MathHelper.wrapAngleTo180_float(candRot.yaw),
                                        (double) MathHelper.wrapAngleTo180_float(rawYaw)
                                    );
                                    double dp = (double) (candRot.pitch - rawPitch);
                                    if ((!"Separate".equals(fixMinDistMode) || !(Math.abs(dy) < fixMinDistYaw))
                                        && !(Math.abs(dp) < fixMinDistPitch)
                                        && (!"Combined".equals(fixMinDistMode) || !(Math.sqrt(dy * dy + dp * dp) < fixMinDistCombined))) {
                                        outYaw = candRot.yaw;
                                        outPitch = candRot.pitch;
                                        this.bezierRotationEngine.syncCurrentRotation(outYaw, outPitch, false);
                                        this.bezierRotationEngine.overrideTargetPitch((double) outPitch);
                                        break;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        this.lastTarget = entity;
        return new Rotation(outYaw, outPitch);
    }

    private void syncBezierConfig() {
        this.bezierRotationEngine.aimSpeed = this.bezierAimSpeed;
        this.bezierRotationEngine.minReactionTime = this.bezierMinReactionTime;
        this.bezierRotationEngine.maxReactionTime = this.bezierMaxReactionTime;
        this.bezierRotationEngine.attentionWindow = this.bezierAttentionWindow;
        this.bezierRotationEngine.additionalInaccuracy = this.bezierAdditionalInaccuracy;
        this.bezierRotationEngine.superCorrectionProbability = this.bezierSuperCorrectionProbability;
        this.bezierRotationEngine.superCorrectionDelay = this.bezierSuperCorrectionDelay;
        this.bezierRotationEngine.preDecelerationFactor = this.bezierPreDecelerationFactor;
        this.bezierRotationEngine.postDecelerationFactor = this.bezierPostDecelerationFactor;
        this.bezierRotationEngine.additionalAccuracy = this.bezierAdditionalAccuracy;
        this.bezierRotationEngine.minOrthogonalScale = this.bezierMinOrthogonalScale;
        this.bezierRotationEngine.maxOrthogonalScale = this.bezierMaxOrthogonalScale;
        this.bezierRotationEngine.maxAimpointAngleDiff = this.bezierMaxAimpointAngleDiff;
        this.bezierRotationEngine.skipYawOutOfReach = this.bezierSkipYawOutOfReach;
        this.bezierRotationEngine.skipPitchOutOfReach = this.bezierSkipPitchOutOfReach;
        this.bezierRotationEngine.maxOrthogonalMovement = this.bezierMaxOrthogonalMovement;
        this.bezierRotationEngine.duplicateEndControlPoint = this.bezierDuplicateEndControlPoint;
        this.bezierRotationEngine.minPredictionInaccuracy = this.bezierMinPredictionInaccuracy;
        this.bezierRotationEngine.maxPredictionInaccuracy = this.bezierMaxPredictionInaccuracy;
        this.bezierRotationEngine.predictionInaccuracySmoothness = this.bezierPredictionInaccuracySmoothness;
        this.bezierRotationEngine.bestVecPitchInterpolation = this.bezierBestVecPitchInterpolation;
        this.bezierRotationEngine.minRotationOnTarget = this.bezierMinRotationOnTarget;
        this.bezierRotationEngine.maxRotationOnTarget = this.bezierMaxRotationOnTarget;
        this.bezierRotationEngine.minLookaheadTicks = this.bezierMinLookaheadTicks;
        this.bezierRotationEngine.maxLookaheadTicks = this.bezierMaxLookaheadTicks;
        this.bezierRotationEngine.minYawOffset = this.bezierMinYawOffset;
        this.bezierRotationEngine.maxYawOffset = this.bezierMaxYawOffset;
        this.bezierRotationEngine.minPitchOffset = this.bezierMinPitchOffset;
        this.bezierRotationEngine.maxPitchOffset = this.bezierMaxPitchOffset;
        this.bezierRotationEngine.yawOffsetSpeed = this.bezierYawOffsetSpeed;
        this.bezierRotationEngine.pitchOffsetSpeed = this.bezierPitchOffsetSpeed;
        this.bezierRotationEngine.adaptCurveIfNeeded = this.bezierAdaptCurveIfNeeded;
        this.bezierRotationEngine.applyRecordedMouseJitter = this.bezierApplyRecordedMouseJitter;
    }

    private void syncTurboConfig() {
        this.predictiveAimSolver.minTargetResponseTicks = this.turboMinTargetResponseTicks;
        this.predictiveAimSolver.maxTargetResponseTicks = this.turboMaxTargetResponseTicks;
        this.predictiveAimSolver.minPlayerResponseTicks = this.turboMinPlayerResponseTicks;
        this.predictiveAimSolver.maxPlayerResponseTicks = this.turboMaxPlayerResponseTicks;
        this.predictiveAimSolver.minAcceleration = this.turboMinAcceleration;
        this.predictiveAimSolver.maxAcceleration = this.turboMaxAcceleration;
        this.predictiveAimSolver.minAimSpeed = this.turboMinAimSpeed;
        this.predictiveAimSolver.maxAimSpeed = this.turboMaxAimSpeed;
        this.predictiveAimSolver.minLeadDistanceScale = this.turboMinLeadDistanceScale;
        this.predictiveAimSolver.betterAccelerationFactor = this.turboBetterAccelerationFactor;
    }

    public Rotation computeNoise1Rotation(
        EntityLivingBase target,
        EntityLivingBase player,
        float currentYaw,
        float currentPitch,
        double targetYaw,
        double targetPitch
    ) {
        currentYaw = MathHelper.wrapAngleTo180_float(currentYaw);
        double fallbackYaw = (double) currentYaw;
        double fallbackPitch = (double) currentPitch;

        if (this.lastNoiseTick != player.ticksExisted - 1) {
            this.setMouseVelocity(
                new Vec2d(
                    EntityBoundsUtil.getShortestSignedAngleDelta(
                        MathHelper.wrapAngleTo180_double((double) AugustusEntityTracker.getLastReportedYaw()),
                        (double) currentYaw
                    ) / 3.0,
                    (double) ((currentPitch - AugustusEntityTracker.getLastReportedPitch()) / 3.0F)
                )
            );
            playerPositionTracker = new TargetPositionTracker(player);
            targetPositionTracker = new TargetPositionTracker(target);
        }
        this.lastNoiseTick = mc.thePlayer.ticksExisted;

        if (playerPositionTracker == null || playerPositionTracker.targetEntity != player) {
            playerPositionTracker = new TargetPositionTracker(player);
        }
        if (targetPositionTracker == null || targetPositionTracker.targetEntity != target) {
            targetPositionTracker = new TargetPositionTracker(target);
        }

        playerPositionTracker.updateTrackedPosition(1.0 + Math.random());
        targetPositionTracker.updateTrackedPosition(1.0 + Math.random());

        double minPitch = 90.0;
        double maxPitch = -90.0;
        int simTicks = ThreadLocalRandom.current().nextInt(4, 6);
        ArrayList<Vec3> playerTraj = AugustusPlayerSimulator.predictPlayerTrajectory(
            simTicks, mc.thePlayer, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ,
            AugustusPlayerSimulator.MoveInputState.fromPlayer(mc.thePlayer)
        );
        ArrayList<Vec3> targetTraj = EntityMovementPredictor.predictTrajectoryFromServerPos(target, playerTraj.size());
        playerTraj.add(McGeometryHelper.getInterpolatedPos(mc.thePlayer, 1.0F));
        targetTraj.add(McGeometryHelper.getInterpolatedPos(target, 1.0F));
        int count = Math.min(playerTraj.size(), targetTraj.size());
        for (int i = 0; i < count; i++) {
            AxisAlignedBB box = EntityBoundsUtil.createPlayerBoundingBox(targetTraj.get(i), true);
            double[] range = HitboxAngleUtil.getPitchRange(playerTraj.get(i).addVector(0.0, (double) player.getEyeHeight(), 0.0), box);
            minPitch = Math.min(range[0], minPitch);
            maxPitch = Math.max(range[1], maxPitch);
        }

        for (int step = 0; step < 3; step++) {
            float timeSec = ((float) player.ticksExisted + 1.0F) / 20.0F;
            Vec3 playerEyes = McGeometryHelper.getInterpolatedPos(player, 1.0F).addVector(0.0, (double) player.getEyeHeight(), 0.0);
            Vec3 trackedEyes = playerPositionTracker.getTrackedPosition().addVector(0.0, (double) player.getEyeHeight(), 0.0);
            AxisAlignedBB curBox = EntityBoundsUtil.createPlayerBoundingBox(McGeometryHelper.getInterpolatedPos(target, 1.0F), true);
            AxisAlignedBB trackedBox = EntityBoundsUtil.createPlayerBoundingBox(targetPositionTracker.getTrackedPosition(), true);

            double[] yawRange = HitboxAngleUtil.getYawRange(playerEyes, curBox);
            this.yawChangeWindow.add(HitboxAngleUtil.getShortestAngularDistance(this.lastTargetMinYaw, yawRange[0]) * 3.0);
            this.lastTargetMinYaw = yawRange[0];

            double normBestPitch = HitboxAngleUtil.getNormalizedPitchInBox(curBox, playerEyes, targetPitch);
            double normCurYaw = HitboxAngleUtil.getNormalizedYawInBox(curBox, playerEyes, (double) currentYaw);
            double normCurPitch = HitboxAngleUtil.getNormalizedPitchInBox(curBox, playerEyes, (double) currentPitch);
            double normTrackedYaw = AugustusGcdUtil.getNormalizedAnglesInBox(trackedEyes, trackedBox, (double) currentYaw, (double) currentPitch)[0];

            if (this.noiseBezierProgress > 1.0) {
                this.noiseBezierCurve = null;
                this.noiseBezierProgress = 0.0;
                this.noiseBezierProgressVelocity = 0.0;
            }

            if (this.noiseBezierCurve == null
                && (normCurPitch < 0.0
                    || normCurPitch > 1.0
                    || normCurYaw < 0.0
                    || normCurYaw > 1.0
                    || normTrackedYaw < 0.0
                    || normTrackedYaw > 1.0
                    || Math.random() < -Math.pow(1.0 - this.noiseIdleAimProbability, 1.0 / 3.0) + 1.0)) {
                Vec2d start = new Vec2d(MathHelper.clamp_double(normCurYaw, 0.0, 1.0), MathHelper.clamp_double(normCurPitch, 0.0, 1.0));
                this.noiseBezierProgress = 1.0 / 3.0;
                this.noiseBezierCurve = new BezierCurve2D();
                float seed = (float) Math.random();
                this.noiseBezierCurve.controlPoints.add(start);
                this.noiseBezierCurve.controlPoints.add(new Vec2d((double) Math.abs(SimplexNoise.noise(timeSec, seed)), MathStatisticsUtil.lerp(normBestPitch, Math.random(), 0.5)));
                this.noiseBezierCurve.controlPoints.add(new Vec2d((double) Math.abs(SimplexNoise.noise(timeSec + 0.05F, seed + 50.0F)), MathStatisticsUtil.lerp(normBestPitch, Math.random(), 0.5)));
            }

            double aimNormYaw = MathHelper.clamp_double(normCurYaw, 0.0, 1.0);
            double aimNormPitch = MathHelper.clamp_double(normCurPitch, 0.0, 1.0);
            if (this.noiseBezierCurve != null) {
                Vec2d eval = this.noiseBezierCurve.evaluate(this.noiseBezierProgress);
                if (eval != null) {
                    aimNormYaw = eval.x;
                    aimNormPitch = eval.y;
                }
            }

            double goalYaw = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.lerpRange(yawRange, aimNormYaw));
            double goalPitch = HitboxAngleUtil.lerpRange(HitboxAngleUtil.getPitchRange(playerEyes, curBox), aimNormPitch);
            if (maxPitch >= minPitch) {
                goalPitch = MathStatisticsUtil.lerp(MathHelper.clamp_double((double) currentPitch, minPitch, maxPitch), (minPitch + maxPitch) * 0.5, 0.01 * Math.random());
            }

            if (RayTraceUtil.rayTraceDefaultReach(1.0F, (float) goalYaw, (float) goalPitch) == null) {
                return new Rotation((float) fallbackYaw, (float) fallbackPitch);
            }

            goalPitch = MathStatisticsUtil.lerp(goalPitch, targetPitch, ThreadLocalRandom.current().nextDouble(0.0, 0.01));
            double dYaw = EntityBoundsUtil.getShortestSignedAngleDelta((double) currentYaw, goalYaw);
            double dPitch = goalPitch - (double) currentPitch;

            double speed = 4.0 + MathHelper.clamp_double(this.noiseMinAimSpeed / 100.0, 0.0, 1.0) * 4.0;
            if (Math.abs(dYaw) > 45.0) {
                speed += (Math.abs(dYaw) - 45.0) / 135.0 * MathHelper.clamp_double(this.noiseExtraAimSpeed, 0.0, 1.0) * 5.0;
            }
            double accel = speed + MathHelper.clamp_double(Math.sqrt(this.yawChangeWindow.mean()) / 20.0, 0.0, 1.0)
                * (MathHelper.clamp_double(this.noiseDynamicSpeed / 100.0, 0.0, 1.0) + 0.5);

            Vec2d desiredVel = new Vec2d(
                dYaw / 0.15 + (double) SimplexNoise.noise(timeSec * 2.0F, 0.0F),
                (dPitch + (Math.abs(dPitch) > 0.6 ? 0.0 : Math.sin((Math.PI / 5.0) * (double) timeSec * 20.0) * 0.6)) / 0.15
            );
            double desiredLen = desiredVel.length();
            if (Math.random() < 0.9 && this.mouseVelocity.length() < 13.333333333333334 && this.mouseVelocity.angleDegrees(desiredVel) < 70.0) {
                accel = Math.min(accel, desiredLen) / 5.0;
            }

            double rawLen = new Vec2d(dYaw / 0.15, dPitch / 0.15).length();
            Vec2d dv = new Vec2d(
                (desiredVel.x - this.mouseVelocity.x) * Math.min(rawLen, accel) / rawLen,
                (desiredVel.y - this.mouseVelocity.y) * Math.min(desiredLen, accel) / desiredLen
            );
            if (Double.isNaN(dv.x) || Double.isNaN(dv.y)) {
                dv = new Vec2d(Math.random(), Math.random()).scale(0.01);
            }

            if (Math.signum(this.mouseVelocity.x) == Math.signum(dv.x)) {
                double vx = Math.abs(this.mouseVelocity.x);
                double ax = Math.abs(dv.x);
                if (-0.5 * (vx * vx / (ax * ax)) + vx * vx / ax > Math.abs(desiredVel.x)) {
                    dv.x *= -1.0;
                }
            }
            if (Math.signum(this.mouseVelocity.y) == Math.signum(dv.y)) {
                double vy = Math.abs(this.mouseVelocity.y);
                double ay = Math.abs(dv.y);
                if (-0.5 * (vy * vy / (ay * ay)) + vy * vy / ay > Math.abs(desiredVel.y)) {
                    dv.y *= -1.0;
                }
            }

            this.mouseVelocity = this.mouseVelocity.add(dv);
            currentYaw = MathHelper.wrapAngleTo180_float(currentYaw + (float) (this.mouseVelocity.x * 0.15));
            currentPitch = MathHelper.clamp_float(currentPitch + (float) (this.mouseVelocity.y * 0.15), -90.0F, 90.0F);
            this.noiseBezierProgress += 0.2 / 3.0;
        }

        if (this.noiseTestJitterEnabled) {
            currentYaw += AugustusRandom.nextFloat(-2.0F, 2.0F);
            currentPitch += AugustusRandom.nextFloat(-2.0F, 2.0F);
        }
        return new Rotation(currentYaw, currentPitch);
    }

    public Rotation computeAdvancedRotation(
        boolean computeNew,
        EntityLivingBase entity,
        float baseYaw,
        float basePitch,
        float prevYaw,
        float prevPitch,
        String randomType,
        float targetYaw,
        float targetPitch,
        double noRotChance,
        boolean noRot,
        boolean pitchReset,
        RandomizedRangeConfig pitchResetOffset,
        RandomizedRangeConfig pitchResetTicks,
        double range,
        boolean heuristics,
        float maxYawDiff,
        float maxPitchDiff,
        float minAngleDist,
        float minYawDeltaChange,
        float minPitchDeltaChange,
        float maxYawDeltaChange,
        float maxPitchDeltaChange,
        float maxTurnAngle,
        float minRadius,
        float minYawThreshold,
        float minPitchThreshold,
        String mouseSensMode
    ) {
        if (this.deltaCandidates.isEmpty()) {
            this.generateDeltaCandidates(2.0F, 5000);
        }
        if (this.lastAdvancedRotation == null) {
            baseYaw += this.sampleRandomOffset(randomType, 2.0, basePitch);
            basePitch += this.sampleRandomOffset(randomType, 2.0, baseYaw);
            this.lastAdvancedRotation = new Rotation(baseYaw, basePitch);
            return new Rotation(baseYaw, basePitch);
        }
        if (!computeNew && this.lastSelectedCandidate != null) {
            return new Rotation(baseYaw + this.lastSelectedCandidate.getYawDelta(), basePitch + this.lastSelectedCandidate.getPitchDelta());
        }

        Rotation targetRot = applyGcdFix(updateAngle(prevYaw, targetYaw, 180.0F), updateAngle(prevPitch, targetPitch, 180.0F), prevYaw, prevPitch, mouseSensMode);
        MovingObjectPosition hit = RayTraceUtil.rayTraceEntity(1.0F, targetRot, range, 0.0);
        boolean onTarget = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && hit.entityHit instanceof EntityLivingBase;

        if (noRot && this.rollPercentageChance((int) noRotChance)) {
            if (onTarget) {
                MovingObjectPosition curHit = RayTraceUtil.rayTraceEntity(1.0F, prevYaw, prevPitch, range, 0.0);
                if (curHit != null && curHit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && curHit.entityHit instanceof EntityLivingBase && curHit.entityHit.equals(entity)) {
                    this.previousAdvancedRotation = this.lastAdvancedRotation;
                    this.lastAdvancedRotation = new Rotation(prevYaw, prevPitch);
                    return new Rotation(prevYaw, prevPitch);
                }
            } else {
                if (Math.abs(baseYaw - prevYaw) < 5.0F && Math.abs(basePitch - prevPitch) < 5.0F) {
                    this.previousAdvancedRotation = this.lastAdvancedRotation;
                    this.lastAdvancedRotation = new Rotation(prevYaw, prevPitch);
                    return new Rotation(prevYaw, prevPitch);
                }
                MovingObjectPosition farHit = RayTraceUtil.rayTraceEntity(1.0F, prevYaw, prevPitch, 200.0, 0.0);
                if (farHit != null && farHit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && farHit.entityHit instanceof EntityLivingBase && farHit.entityHit.equals(entity)) {
                    this.previousAdvancedRotation = this.lastAdvancedRotation;
                    this.lastAdvancedRotation = new Rotation(prevYaw, prevPitch);
                    return new Rotation(prevYaw, prevPitch);
                }
            }
        }

        if (onTarget && heuristics && entity.hurtTime > 3) {
            if (CombatOptimizationUtil.shouldReduceSprintKnockback(entity, AugustusGcdUtil.applyYawGcd(updateAngle(prevYaw, targetYaw, 180.0F), prevYaw, mouseSensMode))) {
                onTarget = false;
            }
        }

        ArrayList<RotationDeltaCandidate> valid = new ArrayList<>();
        if (onTarget) {
            for (RotationDeltaCandidate cand : this.deltaCandidates) {
                Rotation test = applyGcdFix(baseYaw + cand.getYawDelta(), basePitch + cand.getPitchDelta(), prevYaw, prevPitch, mouseSensMode);
                MovingObjectPosition h = RayTraceUtil.rayTraceEntity(1.0F, test, range, 0.0);
                if (h != null && h.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && h.entityHit instanceof EntityLivingBase) {
                    valid.add(cand);
                }
            }
        } else {
            valid.addAll(this.deltaCandidates);
        }

        this.ticksSincePitchReset++;
        RotationDeltaCandidate chosen = this.selectBestDeltaCandidate(
            valid.isEmpty() ? this.deltaCandidates : valid,
            baseYaw, basePitch, maxYawDiff, maxPitchDiff, minAngleDist,
            minYawDeltaChange, minPitchDeltaChange, maxYawDeltaChange, maxPitchDeltaChange,
            maxTurnAngle, minRadius, minYawThreshold, minPitchThreshold
        );
        RotationDeltaCandidate.incrementHitCount(chosen);
        baseYaw += chosen.getYawDelta();
        basePitch += chosen.getPitchDelta();
        this.lastSelectedCandidate = chosen;
        this.previousAdvancedRotation = this.lastAdvancedRotation;
        this.lastAdvancedRotation = new Rotation(baseYaw, basePitch);
        this.lastCandidateDelta = new double[]{(double) chosen.getYawDelta(), (double) chosen.getPitchDelta()};

        if (pitchResetTicks != null && !onTarget && pitchReset && this.ticksSincePitchReset > pitchResetTicks.getLastIntValue()) {
            pitchResetTicks.nextValue();
            this.ticksSincePitchReset = 0;
            float border = entity.getCollisionBorderSize();
            AxisAlignedBB box = entity.getEntityBoundingBox().expand((double) border, (double) border, (double) border);
            double[] pRange = HitboxAngleUtil.getPitchRange(mc.thePlayer.getPositionEyes(1.0F), box);
            pRange[0] = MathHelper.clamp_double(pRange[0] - pitchResetOffset.nextValue(), -90.0, 90.0);
            pRange[1] = MathHelper.clamp_double(pRange[1] + pitchResetOffset.nextValue(), -90.0, 90.0);
            basePitch = (float) (Math.abs((double) basePitch - pRange[0]) < Math.abs((double) basePitch - pRange[1]) ? pRange[0] : pRange[1]);
        }

        return new Rotation(baseYaw, basePitch);
    }

    private RotationDeltaCandidate selectBestDeltaCandidate(
        ArrayList<RotationDeltaCandidate> candidates,
        float baseYaw,
        float basePitch,
        float maxYawDiff,
        float maxPitchDiff,
        float minAngleDist,
        float minYawDeltaChange,
        float minPitchDeltaChange,
        float maxYawDeltaChange,
        float maxPitchDeltaChange,
        float maxTurnAngle,
        float minRadius,
        float minYawThreshold,
        float minPitchThreshold
    ) {
        ArrayList<RotationDeltaCandidate> filtered = new ArrayList<>();
        Rotation baseRot = new Rotation(baseYaw, basePitch);

        for (RotationDeltaCandidate cand : candidates) {
            double dy = Math.abs((double) cand.getYawDelta() - this.lastCandidateDelta[0]);
            double dp = Math.abs((double) cand.getPitchDelta() - this.lastCandidateDelta[1]);
            if (!cand.isDeviationBelow(minRadius)
                && cand.exceedsThreshold((double) minYawThreshold, (double) minPitchThreshold)
                && Math.abs(this.lastAdvancedRotation.yaw - baseYaw + cand.getYawDelta()) < maxYawDiff
                && Math.abs(this.lastAdvancedRotation.pitch - basePitch + cand.getPitchDelta()) < maxPitchDiff
                && cand.computeDistanceToSegment(this.lastAdvancedRotation, this.previousAdvancedRotation, baseRot) > 180.0F - maxTurnAngle
                && RotationDeltaCandidate.computeRotationDistance(cand, this.lastAdvancedRotation, new Rotation(baseYaw + cand.getYawDelta(), basePitch + cand.getPitchDelta())) > (double) minAngleDist
                && this.isStrictlyBetween(dy, (double) minYawDeltaChange, (double) maxYawDeltaChange)
                && this.isStrictlyBetween(dp, (double) minPitchDeltaChange, (double) maxPitchDeltaChange)) {
                filtered.add(cand);
            }
        }

        if (filtered.isEmpty()) {
            for (RotationDeltaCandidate cand : candidates) {
                double dy = Math.abs((double) cand.getYawDelta() - this.lastCandidateDelta[0]);
                double dp = Math.abs((double) cand.getPitchDelta() - this.lastCandidateDelta[1]);
                if (!cand.isDeviationBelow(minRadius)
                    && cand.exceedsThreshold((double) minYawThreshold, (double) minPitchThreshold)
                    && cand.computeDistanceToSegment(this.lastAdvancedRotation, this.previousAdvancedRotation, baseRot) > 180.0F - maxTurnAngle
                    && RotationDeltaCandidate.computeRotationDistance(cand, this.lastAdvancedRotation, new Rotation(baseYaw + cand.getYawDelta(), basePitch + cand.getPitchDelta())) > (double) minAngleDist
                    && this.isStrictlyBetween(dy, (double) minYawDeltaChange, (double) maxYawDeltaChange)
                    && this.isStrictlyBetween(dp, (double) minPitchDeltaChange, (double) maxPitchDeltaChange)) {
                    filtered.add(cand);
                }
            }
        }

        if (filtered.isEmpty()) {
            for (RotationDeltaCandidate cand : candidates) {
                double dy = Math.abs((double) cand.getYawDelta() - this.lastCandidateDelta[0]);
                double dp = Math.abs((double) cand.getPitchDelta() - this.lastCandidateDelta[1]);
                if (!cand.isDeviationBelow(minRadius)
                    && cand.exceedsThreshold((double) minYawThreshold, (double) minPitchThreshold)
                    && RotationDeltaCandidate.computeRotationDistance(cand, this.lastAdvancedRotation, new Rotation(baseYaw + cand.getYawDelta(), basePitch + cand.getPitchDelta())) > (double) minAngleDist
                    && this.isStrictlyBetween(dy, (double) minYawDeltaChange, (double) maxYawDeltaChange * 1.4)
                    && this.isStrictlyBetween(dp, (double) minPitchDeltaChange, (double) maxPitchDeltaChange * 1.4)) {
                    filtered.add(cand);
                }
            }
            if (!filtered.isEmpty()) {
                filtered.sort(Comparator.comparingDouble(c -> (double) (180.0F - c.computeDistanceToSegment(this.lastAdvancedRotation, this.previousAdvancedRotation, baseRot))));
                return filtered.get(0);
            }
        }

        if (filtered.isEmpty()) {
            for (RotationDeltaCandidate cand : candidates) {
                double dy = Math.abs((double) cand.getYawDelta() - this.lastCandidateDelta[0]);
                double dp = Math.abs((double) cand.getPitchDelta() - this.lastCandidateDelta[1]);
                if (!cand.isDeviationBelow(minRadius)
                    && RotationDeltaCandidate.computeRotationDistance(cand, this.lastAdvancedRotation, new Rotation(baseYaw + cand.getYawDelta(), basePitch + cand.getPitchDelta())) > (double) minAngleDist
                    && this.isStrictlyBetween(dy, (double) minYawDeltaChange, (double) maxYawDeltaChange * 1.4)
                    && this.isStrictlyBetween(dp, (double) minPitchDeltaChange, (double) maxPitchDeltaChange * 1.4)) {
                    filtered.add(cand);
                }
            }
            if (!filtered.isEmpty()) {
                filtered.sort(Comparator.comparingDouble(c -> (double) (180.0F - c.computeDistanceToSegment(this.lastAdvancedRotation, this.previousAdvancedRotation, baseRot))));
                return filtered.get(0);
            }
        }

        if (filtered.isEmpty()) {
            for (RotationDeltaCandidate cand : candidates) {
                if (!cand.isDeviationBelow(minRadius) && cand.exceedsThreshold((double) minYawThreshold, (double) minPitchThreshold)) {
                    filtered.add(cand);
                }
            }
        }

        if (!filtered.isEmpty()) {
            filtered.sort(Comparator.comparingDouble(c -> RotationDeltaCandidate.computeRotationDistance(
                c, this.lastAdvancedRotation, new Rotation(baseYaw + c.getYawDelta(), basePitch + c.getPitchDelta())
            )));
            return filtered.get(0);
        }

        ArrayList<RotationDeltaCandidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble(c -> c.computeHitScore(baseYaw, basePitch)));
        return sorted.get(0);
    }

    public void generateDeltaCandidates(float radius, int count) {
        this.lastSelectedCandidate = null;
        this.deltaCandidates.clear();
        this.deltaCandidates.add(new RotationDeltaCandidate(0.0F, 0.0F, 0.0F));
        for (int i = 0; i < count; i++) {
            double theta = (Math.PI * 2.0) * Math.random();
            double r = Math.sqrt(Math.random());
            float dy = (float) (r * Math.cos(theta)) * radius;
            float dp = (float) (r * Math.sin(theta)) * radius;
            float dist = (float) Math.sqrt((double) (dy * dy + dp * dp));
            this.deltaCandidates.add(new RotationDeltaCandidate(dy, dp, dist));
        }
    }

    public Vec3 selectEntityAimPoint(Entity entity, String mode, int bestH, int bestW, int nearestH, int nearestW, Rotation curRot) {
        if ("Head".equals(mode)) {
            return new Vec3(entity.posX, entity.posY + (double) entity.getEyeHeight(), entity.posZ);
        }
        if ("BestHitVec".equals(mode)) {
            return getBestHitVec(entity, bestH, bestW);
        }
        if ("NearestHitVec".equals(mode)) {
            return AugustusGcdUtil.getNearestLookPointOnEntity(entity, nearestH, nearestW, curRot);
        }
        return null;
    }

    private Vec3 applyAimPointPattern(
        Entity entity,
        Vec3 point,
        String pattern,
        float curYaw,
        float curPitch,
        float maxYaw,
        float maxPitch,
        boolean interpolation,
        double range
    ) {
        float border = entity.getCollisionBorderSize();
        AxisAlignedBB box = entity.getEntityBoundingBox().expand((double) border, (double) border, (double) border);

        if ("Pattern1".equals(pattern)) {
            double span = 0.4;
            double minX = MathHelper.clamp_double(point.xCoord - span, box.minX, box.maxX);
            double minY = MathHelper.clamp_double(point.yCoord - span, box.minY, box.maxY);
            double minZ = MathHelper.clamp_double(point.zCoord - span, box.minZ, box.maxZ);
            double maxX = MathHelper.clamp_double(point.xCoord + span, box.minX, box.maxX);
            double maxY = MathHelper.clamp_double(point.yCoord + span, box.minY, box.maxY);
            double maxZ = MathHelper.clamp_double(point.zCoord + span, box.minZ, box.maxZ);
            double distScale = (double) mc.thePlayer.getDistanceToEntity(entity) / 1.5;
            double nx = MathHelper.clamp_double(point.xCoord + AugustusRandom.nextDouble(-0.1, 0.1) * distScale + this.patternAimOffset.xCoord, minX, maxX);
            double ny = MathHelper.clamp_double(point.yCoord + AugustusRandom.nextDouble(-0.1, 0.1) * distScale + this.patternAimOffset.yCoord, minY, maxY);
            double nz = MathHelper.clamp_double(point.zCoord + AugustusRandom.nextDouble(-0.1, 0.1) * distScale + this.patternAimOffset.zCoord, minZ, maxZ);
            this.patternAimOffset = new Vec3(nx - point.xCoord, ny - point.yCoord, nz - point.zCoord);
            return new Vec3(nx, ny, nz);
        }

        if ("IntaveTest".equals(pattern)) {
            long now = System.currentTimeMillis();
            if (now - this.intaveTestLastResetMs >= (long) this.intaveTestResetIntervalMs) {
                this.intaveTestResetIntervalMs = AugustusRandom.nextInt(500, 1000);
                this.intaveHitOffsetX = AugustusRandom.nextDouble(0.0, box.maxX - box.minX);
                this.intaveHitOffsetY = AugustusRandom.nextDouble(0.0, box.maxY - box.minY);
                this.intaveHitOffsetZ = AugustusRandom.nextDouble(0.0, box.maxZ - box.minZ);
                this.intaveTestLastResetMs = now;
            }
            return new Vec3(box.minX + this.intaveHitOffsetX, box.minY + this.intaveHitOffsetY, box.minZ + this.intaveHitOffsetZ);
        }

        return point;
    }

    private float sampleRandomOffset(String randomType, double strength, float otherAngle) {
        if ("Random".equals(randomType)) {
            return AugustusRandom.nextFloat(-strength, strength);
        }
        if ("Gaussian".equals(randomType)) {
            return (float) (ThreadLocalRandom.current().nextGaussian() * strength);
        }
        if ("SecureRandom".equals(randomType)) {
            return AugustusRandom.nextSecureFloat(-strength, strength);
        }
        if ("Intave".equals(randomType)) {
            return (float) ((double) (AugustusRandom.nextSecureFloat(1.0, 2.0) * (float) strength) * Math.sin((double) otherAngle * Math.PI));
        }
        return 1.0F;
    }

    public Rotation stepKinematicAngles(
        double yaw,
        double pitch,
        double targetYaw,
        double targetPitch,
        double speed,
        double preDecelScale,
        double postDecelScale,
        double leadSlope
    ) {
        for (int i = 0; i < 3; i++) {
            double remYaw = EntityBoundsUtil.getShortestSignedAngleDelta(yaw, targetYaw);
            double remPitch = targetPitch - pitch;
            Vec2d desiredVel = new Vec2d(remYaw / 0.15, remPitch / 0.15);

            double maxAx = (Math.signum(desiredVel.x) != Math.signum(this.mouseVelocity.x) ? speed * postDecelScale : speed)
                * ThreadLocalRandom.current().nextDouble(0.8, 1.0);
            double maxAy = (Math.signum(desiredVel.y) != Math.signum(this.mouseVelocity.y) ? speed * postDecelScale : speed)
                * ThreadLocalRandom.current().nextDouble(0.8, 1.0);

            double preDecel = speed * preDecelScale;
            double leadVel = Math.signum(leadSlope) != Math.signum(desiredVel.x) ? 0.0 : Math.abs(leadSlope / 0.15 / 3.0);
            double capX = Math.min(leadVel + Math.sqrt(2.0) * Math.sqrt(preDecel * Math.abs(desiredVel.x)), Math.abs(desiredVel.x));
            double capY = Math.min(Math.sqrt(2.0) * preDecel * Math.sqrt(Math.abs(desiredVel.y) / (2.0 * preDecel - 1.0)), Math.abs(desiredVel.y));

            double dvX = capX * Math.signum(desiredVel.x) - this.mouseVelocity.x;
            double limX = (Math.signum(dvX) != Math.signum(desiredVel.x) || desiredVel.x == 0.0)
                && Math.signum(this.mouseVelocity.x) == Math.signum(desiredVel.x)
                ? Double.MAX_VALUE
                : maxAx;

            Vec2d accel = new Vec2d(
                MathHelper.clamp_double(Math.abs(dvX), 0.0, limX) * Math.signum(dvX),
                MathHelper.clamp_double(capY * Math.signum(desiredVel.y) - this.mouseVelocity.y, -maxAy, maxAy)
            );
            if (Double.isNaN(accel.x)) {
                accel.x = 0.0;
            }
            if (Double.isNaN(accel.y)) {
                accel.y = 0.0;
            }

            if (Math.signum(this.mouseVelocity.y) == Math.signum(desiredVel.y)) {
                double vy = Math.abs(this.mouseVelocity.y);
                double stopDist = -0.5 * (vy * vy / (preDecel * preDecel)) + vy * vy / preDecel;
                double remAbsY = Math.abs(desiredVel.y);
                if (stopDist > remAbsY && remAbsY > 0.0) {
                    double disc = Math.max(0.0, vy * vy - 2.0 * remAbsY);
                    accel.y = -Math.signum(desiredVel.y) * Math.min(preDecel, (vy * Math.sqrt(disc) + vy * vy) / (2.0 * remAbsY));
                }
            }

            this.mouseVelocity = this.mouseVelocity.add(accel);
            yaw = MathHelper.wrapAngleTo180_double(yaw + this.mouseVelocity.x * 0.15);
            pitch = MathHelper.clamp_double(pitch + this.mouseVelocity.y * 0.15, -90.0, 90.0);
        }
        return new Rotation((float) yaw, (float) pitch);
    }

    public void setMouseVelocity(Vec2d velocity) {
        this.mouseVelocity = velocity.scale(1.0);
    }

    private void updateTargetRotationHistory(EntityLivingBase entity, float yaw, float pitch) {
        if (this.lastTarget != null && entity != null && entity.getEntityId() == this.lastTarget.getEntityId()) {
            this.previousTargetRotation = new Rotation(this.currentTargetRotation);
            this.currentTargetRotation = new Rotation(yaw, pitch);
        } else {
            this.previousTargetRotation = new Rotation(yaw, pitch);
            this.currentTargetRotation = new Rotation(yaw, pitch);
        }
    }

    private boolean rollPercentageChance(int pct) {
        return AugustusRandom.nextInt(0, 99) < pct;
    }

    private boolean isStrictlyBetween(double val, double min, double max) {
        return val > min && val < max;
    }

    public void reset() {
        this.lastPitchSpeed = 0.0;
        this.lastYawSpeed = 0.0;
        this.predictiveAimSolver.reset();
        this.bezierRotationEngine.reset();
        if (this.noise3Engine != null) {
            this.noise3Engine.reset();
        }
        this.lastTarget = null;
        this.lastAdvancedRotation = null;
        this.previousAdvancedRotation = null;
        this.lastSelectedCandidate = null;
        this.noiseBezierCurve = null;
        this.noiseBezierProgress = 0.0;
    }

    // Static forwarding helpers
    public static float updateAngle(float current, float target, float maxStep) {
        return AugustusGcdUtil.updateAngle(current, target, maxStep);
    }

    public static float accelerateAngle(
        float current, float target, float maxSpeed, float prevDelta, float accelStep,
        float minAccel, float maxAccel, boolean useTargetRate, float targetRate
    ) {
        return AugustusGcdUtil.accelerateAngle(current, target, maxSpeed, prevDelta, accelStep, minAccel, maxAccel, useTargetRate, targetRate);
    }

    public static Rotation applyGcdFix(float yaw, float pitch, float prevYaw, float prevPitch, String sensMode) {
        return AugustusGcdUtil.applyGcdFix(yaw, pitch, prevYaw, prevPitch, sensMode);
    }

    public static float updateYawWithGcd(float current, float target, float maxStep, String sensMode) {
        return AugustusGcdUtil.updateYawWithGcd(current, target, maxStep, sensMode);
    }

    public static float updatePitchWithGcd(float current, float target, float maxStep, String sensMode) {
        return AugustusGcdUtil.updatePitchWithGcd(current, target, maxStep, sensMode);
    }

    public static double computeAngleBetweenRotations(Rotation a, Rotation b, Rotation c) {
        return AugustusGcdUtil.computeAngleBetweenRotations(a, b, c);
    }

    public static Vec3 clampPointToBox(Vec3 point, AxisAlignedBB box) {
        return AugustusGcdUtil.clampPointToBox(point, box);
    }

    public static AxisAlignedBB createEntityBoxAt(EntityLivingBase entity, double x, double y, double z) {
        return AugustusGcdUtil.createEntityBoxAt(entity, x, y, z);
    }

    public static Vec3 getScaledNearestPointInBox(Vec3 origin, AxisAlignedBB box, int heightPct, int widthPct) {
        return AugustusGcdUtil.getScaledNearestPointInBox(origin, box, heightPct, widthPct);
    }

    public static Vec3 getBestHitVec(Entity entity, int heightPct, int widthPct) {
        return AugustusGcdUtil.getBestHitVec(entity, heightPct, widthPct);
    }

    public static Rotation getRotationsBetweenPoints(Vec3 to, Vec3 from, Rotation current, float maxYaw, float maxPitch) {
        return AugustusGcdUtil.getRotationsBetweenPoints(to, from, current, maxYaw, maxPitch);
    }
}
