package myau.util.rotation.augustus;

import myau.util.rotation.augustus.math.AugustusRandom;
import myau.util.rotation.augustus.math.BoundedHistoryList;
import myau.util.rotation.augustus.math.SimplexNoise;
import myau.util.rotation.augustus.math.Vec2d;
import myau.util.rotation.augustus.settings.RandomizedRangeConfig;
import myau.util.rotation.augustus.simulation.AugustusEntityTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;

public class AugustusRotationState {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private final BoundedHistoryList<Rotation> rotationHistory = new BoundedHistoryList<>(10);
    private Rotation currentRotation = new Rotation();
    private Rotation previousRotation = new Rotation();
    private Rotation lastTickRotation = new Rotation();
    private boolean activeThisTick = false;
    private boolean returningYaw = false;
    private boolean returningPitch = false;
    private boolean wasReturningYaw = false;
    private boolean initialized = false;
    private final AugustusRotationEngine backRotateEngine = new AugustusRotationEngine(null);

    public void syncToPlayer(float yaw, float pitch) {
        this.currentRotation = new Rotation(yaw, pitch);
        this.previousRotation = new Rotation(yaw, pitch);
        this.lastTickRotation = new Rotation(yaw, pitch);
        this.activeThisTick = false;
        this.returningYaw = false;
        this.returningPitch = false;
        this.wasReturningYaw = false;
        this.initialized = true;
        this.rotationHistory.clear();
        this.rotationHistory.add(new Rotation(yaw, pitch));
    }

    public void beginTick(float playerYaw, float playerPitch) {
        if (!this.initialized) {
            this.syncToPlayer(playerYaw, playerPitch);
            return;
        }
        this.lastTickRotation = new Rotation(this.previousRotation);
        this.previousRotation = new Rotation(this.currentRotation);
        this.currentRotation = new Rotation(playerYaw, playerPitch);
        this.activeThisTick = false;
    }

    public void setActiveRotation(Rotation rotation) {
        this.currentRotation = new Rotation(rotation);
        this.activeThisTick = true;
        this.returningYaw = true;
        this.returningPitch = true;
    }

    public boolean hasActiveRotation() {
        return this.activeThisTick;
    }

    public boolean isSmoothlyReturning(String smoothBackRotateMode) {
        return this.wasReturningYaw && !"None".equals(smoothBackRotateMode) && !this.activeThisTick;
    }

    public boolean needsBackRotate(String smoothBackRotateMode) {
        return !"None".equals(smoothBackRotateMode) && !this.activeThisTick && (this.returningYaw || this.returningPitch);
    }

    public Rotation finishTick(
        float realYaw,
        float realPitch,
        String smoothBackRotateMode,
        RandomizedRangeConfig backYawSpeed,
        RandomizedRangeConfig backPitchSpeed,
        double backRotationSpeed,
        RandomizedRangeConfig inventoryCloseDelay,
        String mouseSensMode
    ) {
        this.wasReturningYaw = this.returningYaw;
        if (this.activeThisTick) {
            this.returningYaw = true;
            this.returningPitch = true;
            this.backRotateEngine.setMouseVelocity(
                new Vec2d(
                    HitboxAngleUtil.getShortestAngularDistance(
                        (double) MathHelper.wrapAngleTo180_float(this.previousRotation.yaw),
                        (double) MathHelper.wrapAngleTo180_float(this.currentRotation.yaw)
                    ) / 3.0,
                    (double) ((this.previousRotation.pitch - this.currentRotation.pitch) / 3.0F)
                )
            );
            this.rotationHistory.add(new Rotation(this.currentRotation));
            return this.currentRotation;
        }

        if (!"None".equals(smoothBackRotateMode) && (this.returningYaw || this.returningPitch)) {
            float yawStep = (float) backYawSpeed.nextValue();
            float pitchStep = (float) backPitchSpeed.nextValue();
            if (mc.currentScreen != null && AugustusEntityTracker.getPreviousScreen() == null) {
                inventoryCloseDelay.nextValue();
            }

            float outYaw = this.currentRotation.yaw;
            float outPitch = this.currentRotation.pitch;

            if (AugustusEntityTracker.isNotInGui(mc)
                && AugustusEntityTracker.getTicksWithoutScreen() > inventoryCloseDelay.getLastIntValue()) {
                if ("Default".equals(smoothBackRotateMode)) {
                    if (Math.abs(realYaw - this.previousRotation.yaw) > yawStep
                        || Math.abs(realPitch - this.previousRotation.pitch) > pitchStep) {
                        outYaw = AugustusRotationEngine.updateYawWithGcd(
                            this.previousRotation.yaw,
                            realYaw + AugustusRandom.nextFloat(-1.4999, 1.4999),
                            yawStep,
                            mouseSensMode
                        );
                        outPitch = AugustusRotationEngine.updatePitchWithGcd(
                            this.previousRotation.pitch,
                            realPitch + AugustusRandom.nextFloat(-1.4999, 1.4999),
                            pitchStep,
                            mouseSensMode
                        );
                    }
                } else if ("New".equals(smoothBackRotateMode)) {
                    yawStep = 5.0F;
                    pitchStep = 5.0F;
                    int ticks = mc.thePlayer != null ? mc.thePlayer.ticksExisted : 0;
                    double targetYaw = (double) MathHelper.wrapAngleTo180_float(realYaw + SimplexNoise.noise((float) ticks / 20.0F, -1.0F) * 2.0F);
                    double targetPitch = (double) (realPitch + SimplexNoise.noise((float) ticks / 20.0F, -1.0F) * 2.0F);
                    double speed = backRotationSpeed / 100.0 * 8.0 + 2.0;
                    Rotation stepped = this.backRotateEngine.stepKinematicAngles(
                        (double) MathHelper.wrapAngleTo180_float(this.previousRotation.yaw),
                        (double) this.previousRotation.pitch,
                        targetYaw,
                        targetPitch,
                        speed,
                        1.0,
                        1.0,
                        0.0
                    );
                    stepped.yaw = AugustusRotationEngine.updateAngle(this.previousRotation.yaw, stepped.yaw, 180.0F);
                    stepped.pitch = AugustusRotationEngine.updateAngle(this.previousRotation.pitch, stepped.pitch, 180.0F);
                    stepped = AugustusRotationEngine.applyGcdFix(stepped.yaw, stepped.pitch, this.previousRotation.yaw, this.previousRotation.pitch, mouseSensMode);
                    outYaw = stepped.yaw;
                    outPitch = stepped.pitch;
                }
            } else {
                outYaw = this.previousRotation.yaw;
                outPitch = this.previousRotation.pitch;
            }

            if (Math.abs(EntityBoundsUtil.getShortestSignedAngleDelta(
                (double) MathHelper.wrapAngleTo180_float(realYaw),
                (double) MathHelper.wrapAngleTo180_float(outYaw)
            )) < (double) Math.max(yawStep / 2.0F, 5.0F)) {
                this.returningYaw = false;
            }
            if (Math.abs(realPitch - outPitch) < Math.max(pitchStep / 2.0F, 5.0F)) {
                this.returningPitch = false;
            }

            this.currentRotation = new Rotation(outYaw, outPitch);
            this.rotationHistory.add(new Rotation(this.currentRotation));
            return this.currentRotation;
        }

        this.returningYaw = false;
        this.returningPitch = false;
        this.backRotateEngine.setMouseVelocity(
            new Vec2d(
                HitboxAngleUtil.getShortestAngularDistance(
                    (double) MathHelper.wrapAngleTo180_float(this.previousRotation.yaw),
                    (double) MathHelper.wrapAngleTo180_float(this.currentRotation.yaw)
                ) / 3.0,
                (double) ((this.previousRotation.pitch - this.currentRotation.pitch) / 3.0F)
            )
        );
        this.rotationHistory.add(new Rotation(this.currentRotation));
        return null;
    }

    public BoundedHistoryList<Rotation> getRotationHistory() {
        return this.rotationHistory;
    }

    public Rotation getCurrentRotation() {
        return this.currentRotation;
    }

    public void setCurrentRotation(Rotation rotation) {
        this.currentRotation = new Rotation(rotation);
    }

    public Rotation getPreviousRotation() {
        return this.previousRotation;
    }

    public void setPreviousRotation(Rotation rotation) {
        this.previousRotation = new Rotation(rotation);
    }

    public Rotation getLastTickRotation() {
        return this.lastTickRotation;
    }

    public void reset() {
        this.initialized = false;
        this.activeThisTick = false;
        this.returningYaw = false;
        this.returningPitch = false;
        this.wasReturningYaw = false;
        this.rotationHistory.clear();
    }
}
