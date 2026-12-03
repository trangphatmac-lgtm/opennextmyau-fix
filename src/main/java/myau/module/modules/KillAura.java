package myau.module.modules;

import com.google.common.base.CaseFormat;
import io.netty.channel.Channel;
import java.awt.Color;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import myau.Myau;
import myau.data.EntityBox;
import myau.enums.BlinkModules;
import myau.event.EventTarget;
import myau.event.events.CancelUseEvent;
import myau.event.events.HitBlockEvent;
import myau.event.events.LeftClickMouseEvent;
import myau.event.events.LoadWorldEvent;
import myau.event.events.PostTickEvent;
import myau.event.events.PostUpdateEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.Render2DEvent;
import myau.event.events.Render3DEvent;
import myau.event.events.RightClickDelayEvent;
import myau.event.events.RightClickMouseEvent;
import myau.event.events.SendPacketEvent;
import myau.event.events.TickEvent;
import myau.event.events.UpdateEvent;
import myau.management.RotationState;
import myau.mixin.IAccessorPlayerControllerMP;
import myau.module.Module;
import myau.property.Property;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.IntProperty;
import myau.property.properties.ModeProperty;
import myau.property.properties.PercentProperty;
import myau.util.ChatUtil;
import myau.util.ItemUtil;
import myau.util.MoveUtil;
import myau.util.PacketUtil;
import myau.util.PlayerUtil;
import myau.util.RandomUtil;
import myau.util.RenderUtil;
import myau.util.RotationUtil;
import myau.util.TeamUtil;
import myau.util.TimerUtil;
import myau.util.combat.AdaptiveBlockCycle;
import myau.util.combat.AutoBlockPacketBuffer;
import myau.util.combat.BlockHitCounter;
import myau.util.combat.BlockLatencyTiming;
import myau.util.combat.GuardThreatGeometry;
import myau.util.combat.SlinkyBlockCycle;
import myau.util.rotation.augustus.AugustusKillAuraConfig;
import myau.util.rotation.augustus.Rotation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.DataWatcher.WatchableObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.monster.EntitySilverfish;
import net.minecraft.entity.monster.EntitySlime;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityBat;
import net.minecraft.entity.passive.EntitySquid;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C07PacketPlayerDigging.Action;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.MovingObjectPosition.MovingObjectType;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;

public class KillAura extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final DecimalFormat HEALTH_FORMAT = new DecimalFormat("+0.0;-0.0", new DecimalFormatSymbols(Locale.US));

    private final TimerUtil switchTimer = new TimerUtil();
    private EntityBox target = null;
    private boolean targetInBlockRange = false;
    private int targetIndex = 0;
    private boolean attacked = false;
    private boolean blockingSent = false;
    private boolean blocking = false;
    private boolean fakeBlocking = false;
    private boolean blinkResetPending = false;
    private long attackDelay = 0L;
    private long blockHoldRemaining = 0L;
    private long blockCooldownRemaining = 0L;
    private int blockStage = 0;
    private int lastHealthLogTick = 0;
    private final AdaptiveBlockCycle adaptiveBlock = new AdaptiveBlockCycle();
    private final SlinkyBlockCycle slinkyBlock = new SlinkyBlockCycle();
    private final BlockLatencyTiming blockLatency = new BlockLatencyTiming();
    private AutoBlockPacketBuffer blockPackets;
    private Channel blockChannel;
    private World blockWorld;
    private EntityPlayer blockPlayer;
    private EntityPlayer blockTarget;
    private int trackedAutoBlock = -1;
    private int lastBlockTick = Integer.MIN_VALUE;
    private boolean ownsBlockInput;
    private boolean advancedBlockRequested;
    private boolean blockTransitionPending;
    private boolean autoBlockApsActive;
    private boolean lastAutoBlockApsActive;
    private String blockPaused = "";

    public final ModeProperty mode = new ModeProperty("mode", 0, new String[]{"SINGLE", "SWITCH"});
    public final ModeProperty sort = new ModeProperty("sort", 0, new String[]{"DISTANCE", "HEALTH", "HURT_TIME", "FOV"});
    public final ModeProperty autoBlock = new ModeProperty(
            "auto-block",
            7,
            new String[]{"NONE", "VANILLA", "HYPIXEL", "BLINK", "INTERACT", "SPOOF", "SWAP", "LEGIT", "FAKE", "ADAPTIVE", "SLINKY"}
    );
    public final BooleanProperty autoBlockRequirePress = new BooleanProperty(
            "auto-block-require-press",
            true,
            () -> this.autoBlock.getValue() != 0 && this.autoBlock.getValue() != 8 && !this.isAdvancedAutoBlock()
    );
    public final BooleanProperty autoBlockNoSlow = new BooleanProperty(
            "auto-block-no-slow",
            false,
            () -> this.autoBlock.getValue() != 0 && this.autoBlock.getValue() != 8
    );
    public final FloatProperty autoBlockHold = new FloatProperty(
            "auto-block-hold",
            1.5F,
            1.0F,
            20.0F,
            () -> this.autoBlock.getValue() != 0 && this.autoBlock.getValue() != 1 && this.autoBlock.getValue() != 8 && !this.isAdvancedAutoBlock()
    );
    public final FloatProperty autoBlockDelay = new FloatProperty(
            "auto-block-delay",
            0.0F,
            0.0F,
            20.0F,
            () -> this.autoBlock.getValue() != 0
                    && this.autoBlock.getValue() != 1
                    && this.autoBlock.getValue() != 5
                    && this.autoBlock.getValue() != 8
                    && !this.isAdvancedAutoBlock()
    );
    public final IntProperty autoBlockHurtTime = new IntProperty(
            "auto-block-hurt-time",
            6,
            0,
            10,
            () -> this.autoBlock.getValue() != 0 && this.autoBlock.getValue() != 8 && !this.isAdvancedAutoBlock()
    );
    public final FloatProperty autoBlockRange = new FloatProperty(
            "auto-block-range",
            4.0F,
            3.0F,
            8.0F,
            () -> this.autoBlock.getValue() != 0 && !this.isAdvancedAutoBlock()
    );
    public final FloatProperty autoBlockDetectionRange = new FloatProperty("auto-block-detection-range", 3.1F, 2.0F, 6.0F, this::isAdvancedAutoBlock);
    public final FloatProperty autoBlockMaximumHoldTicks = new FloatProperty("auto-block-maximum-hold-ticks", 5.0F, 1.0F, 10.0F, this::isAdvancedAutoBlock);
    public final FloatProperty autoBlockMaxHurtTime = new FloatProperty("auto-block-max-hurt-time", 6.0F, 1.0F, 10.0F, this::isSlinkyAutoBlock);
    public final IntProperty autoBlockMinimumReleaseTicks = new IntProperty("auto-block-minimum-release-ticks", 1, 1, 3, this::isAdaptiveAutoBlock);
    public final IntProperty autoBlockPreblockTicks = new IntProperty("auto-block-preblock-ticks", 2, 0, 4, this::isAdaptiveAutoBlock);
    public final BooleanProperty autoBlockPredict = new BooleanProperty("auto-block-predict", true, this::isAdaptiveAutoBlock);
    public final BooleanProperty autoBlockRhythmTiming = new BooleanProperty("auto-block-rhythm-timing", true, this::isAdaptiveAutoBlock);
    public final BooleanProperty autoBlockRestartPrediction = new BooleanProperty("auto-block-restart-prediction", true,
            () -> this.isAdaptiveAutoBlock() && this.autoBlockRhythmTiming.getValue());
    public final BooleanProperty autoBlockAutoLatency = new BooleanProperty("auto-block-auto-latency", true, this::isAdaptiveAutoBlock);
    public final FloatProperty autoBlockPredictTicks = new FloatProperty("auto-block-predict-ticks", 1.0F, 0.0F, 3.0F, this::isAdaptiveAutoBlock);
    public final BooleanProperty autoBlockFakeAnimation = new BooleanProperty("auto-block-fake-block-animation", false, this::isSlinkyAutoBlock);
    public final BooleanProperty autoBlockAnimationOnlyInRange = new BooleanProperty("auto-block-animation-only-in-range", false,
            () -> this.isSlinkyAutoBlock() && this.autoBlockFakeAnimation.getValue());
    public final IntProperty autoBlockLagChance = new IntProperty("auto-block-lag-chance", 0, 0, 100, this::isSlinkyAutoBlock);
    public final FloatProperty autoBlockLagDurationTicks = new FloatProperty("auto-block-lag-duration-ticks", 2.0F, 1.0F, 10.0F, this::isSlinkyAutoBlock);
    public final BooleanProperty autoBlockPreventDelayingAttacks = new BooleanProperty("auto-block-prevent-delaying-attacks", true, this::isSlinkyAutoBlock);
    public final BooleanProperty autoBlockAgainImmediately = new BooleanProperty("auto-block-block-again-immediately", false, this::isSlinkyAutoBlock);
    public final BooleanProperty autoBlockRequireLeftMouse = new BooleanProperty("auto-block-require-left-mouse", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockRequireRightMouse = new BooleanProperty("auto-block-require-right-mouse", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockRequireDamage = new BooleanProperty("auto-block-require-damage", false, this::isSlinkyAutoBlock);
    public final BooleanProperty autoBlockTargetPlayers = new BooleanProperty("auto-block-target-players", true, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockTargetTeammates = new BooleanProperty("auto-block-target-teammates", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockTargetFriends = new BooleanProperty("auto-block-target-friends", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockTargetBots = new BooleanProperty("auto-block-target-bots", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockTargetInvisible = new BooleanProperty("auto-block-target-invisible", true, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockTargetSleeping = new BooleanProperty("auto-block-target-sleeping", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockTargetDead = new BooleanProperty("auto-block-target-dead", false, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockHud = new BooleanProperty("auto-block-hud", true, this::isAdvancedAutoBlock);
    public final BooleanProperty autoBlockHudCounter = new BooleanProperty("auto-block-hud-counter", true,
            () -> this.isAdvancedAutoBlock() && this.autoBlockHud.getValue());
    public final BooleanProperty autoBlockHudStatus = new BooleanProperty("auto-block-hud-status", true,
            () -> this.isAdvancedAutoBlock() && this.autoBlockHud.getValue());
    public final BooleanProperty autoBlockHudResetOnWorld = new BooleanProperty("auto-block-hud-reset-on-world", true,
            () -> this.isAdvancedAutoBlock() && this.autoBlockHud.getValue());
    public final IntProperty autoBlockHudOffsetY = new IntProperty("auto-block-hud-offset-y", 120, -150, 150,
            () -> this.isAdvancedAutoBlock() && this.autoBlockHud.getValue());
    public final FloatProperty swingRange = new FloatProperty("swing-range", 4.0F, 3.0F, 6.0F);
    public final FloatProperty attackRange = new FloatProperty("attack-range", 3.0F, 3.0F, 6.0F);
    public final IntProperty fov = new IntProperty("fov", 360, 30, 360);
    public final IntProperty minAps = new IntProperty("min-aps", 14, 1, 20);
    public final IntProperty maxAps = new IntProperty("max-aps", 14, 1, 20);
    public final IntProperty autoBlockMinAps = new IntProperty(
            "auto-block-min-aps",
            14,
            1,
            20,
            () -> this.autoBlock.getValue() != 0 && this.autoBlock.getValue() != 8
    );
    public final IntProperty autoBlockMaxAps = new IntProperty(
            "auto-block-max-aps",
            14,
            1,
            20,
            () -> this.autoBlock.getValue() != 0 && this.autoBlock.getValue() != 8
    );
    public final IntProperty switchDelay = new IntProperty("switch-delay", 150, 0, 1000);
    public final ModeProperty rotations = new ModeProperty("rotations", 2, new String[]{"NONE", "LEGIT", "SILENT", "LOCK_VIEW"});
    public final ModeProperty rotationMode = new ModeProperty(
            "rotation-mode",
            0,
            AugustusKillAuraConfig.ROTATION_MODES,
            () -> this.rotations.getValue() == 2 || this.rotations.getValue() == 3
    );
    public final ModeProperty moveFix = new ModeProperty("move-fix", 1, new String[]{"NONE", "SILENT", "STRICT"});
    public final PercentProperty smoothing = new PercentProperty("smoothing", 0, this::isMyauRotationMode);
    public final IntProperty angleStep = new IntProperty("angle-step", 90, 30, 180, this::isMyauRotationMode);
    public final BooleanProperty throughWalls = new BooleanProperty("through-walls", true);
    public final BooleanProperty requirePress = new BooleanProperty("require-press", false);
    public final BooleanProperty allowMining = new BooleanProperty("allow-mining", true);
    public final BooleanProperty weaponsOnly = new BooleanProperty("weapons-only", true);
    public final BooleanProperty allowTools = new BooleanProperty("allow-tools", false, this.weaponsOnly::getValue);
    public final BooleanProperty inventoryCheck = new BooleanProperty("inventory-check", true);
    public final BooleanProperty botCheck = new BooleanProperty("bot-check", true);
    public final BooleanProperty players = new BooleanProperty("players", true);
    public final BooleanProperty bosses = new BooleanProperty("bosses", false);
    public final BooleanProperty mobs = new BooleanProperty("mobs", false);
    public final BooleanProperty animals = new BooleanProperty("animals", false);
    public final BooleanProperty golems = new BooleanProperty("golems", false);
    public final BooleanProperty silverfish = new BooleanProperty("silverfish", false);
    public final BooleanProperty teams = new BooleanProperty("teams", true);
    public final ModeProperty showTarget = new ModeProperty("show-target", 0, new String[]{"NONE", "DEFAULT", "HUD"});
    public final ModeProperty debugLog = new ModeProperty("debug-log", 0, new String[]{"NONE", "HEALTH"});
    public final AugustusKillAuraConfig augustusRotations;

    public KillAura() {
        super("KillAura", false, 0);
        this.augustusRotations = new AugustusKillAuraConfig(
                this.rotationMode,
                () -> this.rotations.getValue() == 2 || this.rotations.getValue() == 3
        );
    }

    private boolean isMyauRotationMode() {
        return this.rotationMode.getValue() == 0;
    }

    private boolean isAugustusRotationMode() {
        return this.augustusRotations.isAugustusActive();
    }

    @Override
    public void collectProperties(List<Property<?>> properties) {
        properties.addAll(this.augustusRotations.getProperties());
    }

    private long getAttackDelay() {
        int min = this.autoBlockApsActive ? this.autoBlockMinAps.getValue() : this.minAps.getValue();
        int max = this.autoBlockApsActive ? this.autoBlockMaxAps.getValue() : this.maxAps.getValue();
        if (min > max) {
            int swap = min;
            min = max;
            max = swap;
        }
        return 1000L / RandomUtil.nextLong(Math.max(1, min), Math.max(1, max));
    }

    private void syncAttackDelayForApsMode(boolean useAutoBlockAps) {
        this.autoBlockApsActive = useAutoBlockAps;
        if (this.lastAutoBlockApsActive != useAutoBlockAps) {
            this.lastAutoBlockApsActive = useAutoBlockAps;
            if (this.attackDelay > 0L) {
                int activeMin = Math.max(1, useAutoBlockAps ? this.autoBlockMinAps.getValue() : this.minAps.getValue());
                long maxDelay = 1000L / activeMin;
                if (this.attackDelay > maxDelay) {
                    this.attackDelay = maxDelay;
                }
            }
        }
    }

    private long getBlockHoldDuration() {
        return (long) (this.autoBlockHold.getValue() * 50.0F);
    }

    private long getBlockDelayDuration() {
        return (long) (this.autoBlockDelay.getValue() * 50.0F);
    }

    private boolean isAdaptiveAutoBlock() {
        return this.autoBlock.getValue() == 9;
    }

    private boolean isSlinkyAutoBlock() {
        return this.autoBlock.getValue() == 10;
    }

    private boolean isAdvancedAutoBlock() {
        return this.isAdaptiveAutoBlock() || this.isSlinkyAutoBlock();
    }

    private static int sampleBlockTicks(float ticks) {
        int base = (int) ticks;
        return base + (RandomUtil.nextDouble(0.0, 1.0) < ticks - base ? 1 : 0);
    }

    private void resetAdvancedBlock(boolean releaseUse, boolean flushPackets) {
        if (releaseUse && mc.thePlayer != null && mc.getNetHandler() != null
                && this.ownsBlockInput && this.isUsingSword()) {
            this.releaseBlock();
        }
        if (this.blockPackets != null) {
            this.blockPackets.detach(flushPackets);
        }
        this.blockPackets = null;
        this.blockChannel = null;
        this.adaptiveBlock.reset();
        this.slinkyBlock.reset();
        this.blockLatency.reset();
        this.ownsBlockInput = false;
        this.advancedBlockRequested = false;
        this.blockTransitionPending = false;
        this.blockTarget = null;
        this.lastBlockTick = Integer.MIN_VALUE;
        this.blocking = this.blockingSent = this.fakeBlocking = false;
        this.autoBlockApsActive = false;
    }

    private void synchronizeAutoBlock() {
        boolean sameWorld = this.blockWorld == mc.theWorld && this.blockPlayer == mc.thePlayer
                && (mc.thePlayer == null || mc.thePlayer.ticksExisted >= this.lastBlockTick);
        boolean changedMode = this.trackedAutoBlock != this.autoBlock.getValue();
        if (!sameWorld || changedMode) {
            boolean usedAdvanced = this.trackedAutoBlock == 9 || this.trackedAutoBlock == 10;
            if (usedAdvanced || this.isAdvancedAutoBlock()) {
                if (sameWorld && changedMode && !usedAdvanced && this.blockingSent
                        && mc.thePlayer != null && mc.getNetHandler() != null) {
                    this.releaseBlock();
                }
                this.resetAdvancedBlock(sameWorld, sameWorld);
                Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                this.blinkResetPending = false;
                this.blockHoldRemaining = this.blockCooldownRemaining = 0L;
                this.blockStage = 0;
                this.blockTransitionPending = this.isAdvancedAutoBlock() && changedMode
                        && this.trackedAutoBlock >= 0 && sameWorld;
            }
            this.blockWorld = mc.theWorld;
            this.blockPlayer = mc.thePlayer;
            this.trackedAutoBlock = this.autoBlock.getValue();
        }
        BlockHitCounter.setActive(this.isEnabled() && this.isAdvancedAutoBlock());
    }

    private String advancedBlockUnavailable() {
        if (mc.thePlayer == null || mc.theWorld == null) {
            return "world";
        }
        if (mc.currentScreen != null || !mc.inGameHasFocus) {
            return "focus";
        }
        if (mc.thePlayer.isDead || !ItemUtil.isHoldingSword()) {
            return "sword";
        }
        if (((IAccessorPlayerControllerMP) mc.playerController).getIsHittingBlock()) {
            return "mining";
        }
        if (this.allowMining.getValue() && PlayerUtil.isAttacking() && mc.objectMouseOver != null
                && mc.objectMouseOver.typeOfHit == MovingObjectType.BLOCK) {
            return "mining";
        }
        if (((Scaffold) Myau.moduleManager.modules.get(Scaffold.class)).isEnabled()) {
            return "Scaffold";
        }
        AutoHeal autoHeal = (AutoHeal) Myau.moduleManager.modules.get(AutoHeal.class);
        if (autoHeal.isEnabled() && autoHeal.isSwitching()) {
            return "AutoHeal";
        }
        BedNuker bedNuker = (BedNuker) Myau.moduleManager.modules.get(BedNuker.class);
        return bedNuker.isEnabled() && bedNuker.isBreaking() ? "BedNuker" : "";
    }

    private boolean advancedBlockInputAllowed() {
        // Advanced hands an unrequired, physically held right button back to manual use.
        return (!this.autoBlockRequireLeftMouse.getValue() || PlayerUtil.isAttacking())
                && this.autoBlockRequireRightMouse.getValue() == PlayerUtil.isUsingItem();
    }

    private boolean validBlockTarget(Entity entity) {
        if (!(entity instanceof EntityPlayer) || entity == mc.thePlayer || entity.isDead) {
            return false;
        }
        EntityPlayer player = (EntityPlayer) entity;
        return player.isEntityAlive() && !player.isSpectator()
                && this.autoBlockTargetPlayers.getValue()
                && (this.autoBlockTargetTeammates.getValue() || !TeamUtil.isSameTeam(player))
                && (this.autoBlockTargetFriends.getValue() || !TeamUtil.isFriend(player))
                && (this.autoBlockTargetBots.getValue() || !TeamUtil.isBot(player))
                && (this.autoBlockTargetInvisible.getValue() || !player.isInvisible())
                && (this.autoBlockTargetSleeping.getValue() || !player.isPlayerSleeping())
                && (this.autoBlockTargetDead.getValue() || player.deathTime == 0);
    }

    private double blockDistanceSq(Entity entity) {
        double distance = RotationUtil.distanceToBox(entity.getEntityBoundingBox().expand(0.1, 0.1, 0.1),
                mc.thePlayer.getPositionEyes(1.0F));
        return distance * distance;
    }

    private EntityPlayer findBlockTarget() {
        if (mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == MovingObjectType.ENTITY
                && this.validBlockTarget(mc.objectMouseOver.entityHit)) {
            return (EntityPlayer) mc.objectMouseOver.entityHit;
        }
        if (this.target != null && this.validBlockTarget(this.target.entity)) {
            return (EntityPlayer) this.target.entity;
        }
        EntityPlayer best = null;
        double bestDistance = 225.0;
        Vec3 eye = mc.thePlayer.getPositionEyes(1.0F);
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (!this.validBlockTarget(player)) {
                continue;
            }
            double distance = this.blockDistanceSq(player);
            double dx = player.posX - eye.xCoord;
            double dz = player.posZ - eye.zCoord;
            double dy = player.posY + player.getEyeHeight() - eye.yCoord;
            double yaw = MathHelper.wrapAngleTo180_double(Math.toDegrees(Math.atan2(dz, dx)) - 90.0 - mc.thePlayer.rotationYaw);
            double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))) - mc.thePlayer.rotationPitch;
            if (distance <= bestDistance && yaw * yaw + pitch * pitch <= 4900.0) {
                best = player;
                bestDistance = distance;
            }
        }
        return best;
    }

    private double blockPredictionLead() {
        return this.autoBlockAutoLatency.getValue()
                ? this.blockLatency.predictionLeadTicks(this.autoBlockPredictTicks.getValue())
                : this.autoBlockPredictTicks.getValue();
    }

    private double blockPadding() {
        return this.autoBlockAutoLatency.getValue() ? this.blockLatency.paddingTicks() : 0.0;
    }

    private boolean isBlockThreat(EntityPlayer player) {
        return this.validBlockTarget(player) && GuardThreatGeometry.threatens(mc.thePlayer, player,
                this.autoBlockDetectionRange.getValue(), this.blockPadding());
    }

    private void prepareBlockPackets() {
        boolean conflictingBuffer = Myau.blinkManager.getBlinkingModule() != BlinkModules.NONE
                || ((LagRange) Myau.moduleManager.modules.get(LagRange.class)).isEnabled();
        if (mc.getNetHandler() == null || conflictingBuffer || this.autoBlockLagChance.getValue() == 0) {
            if (this.blockPackets != null) {
                this.blockPackets.detach(true);
                this.blockPackets = null;
                this.blockChannel = null;
            }
            return;
        }
        Channel channel = mc.getNetHandler().getNetworkManager().channel();
        if (channel != null && channel.isActive() && channel.pipeline().get("packet_handler") != null) {
            if (this.blockChannel != channel) {
                if (this.blockPackets != null) {
                    this.blockPackets.detach(false);
                }
                this.blockPackets = new AutoBlockPacketBuffer(channel);
                this.blockChannel = channel;
            }
            this.blockPackets.setFlushOnAttack(this.autoBlockPreventDelayingAttacks.getValue());
        }
    }

    private boolean updateAdvancedBlock(boolean attackRequested) {
        this.advancedBlockRequested = false;
        this.blockPaused = this.advancedBlockUnavailable();
        if (!this.blockPaused.isEmpty()) {
            boolean wasUsing = this.ownsBlockInput && mc.thePlayer != null && this.isUsingSword();
            this.resetAdvancedBlock(true, this.blockWorld == mc.theWorld);
            this.syncAttackDelayForApsMode(false);
            return !wasUsing;
        }
        boolean inputOk = this.advancedBlockInputAllowed();
        boolean wasUsing = this.isUsingSword();
        boolean controlledBefore = this.ownsBlockInput;
        boolean right = PlayerUtil.isUsingItem();
        boolean suppressManual = inputOk && this.autoBlockRequireRightMouse.getValue();
        boolean mouseControlled = this.autoBlockRequireLeftMouse.getValue() || this.autoBlockRequireRightMouse.getValue();
        boolean use;
        boolean allowAttack = !wasUsing;
        boolean useAutoBlockAps;
        int tick = mc.thePlayer.ticksExisted;
        if (this.isAdaptiveAutoBlock()) {
            NetworkPlayerInfo info = mc.getNetHandler() == null ? null : mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
            this.blockLatency.sample(tick, info == null ? -1 : info.getResponseTime());
            ArrayList<Integer> ids = new ArrayList<>();
            double nearest = Double.MAX_VALUE;
            this.blockTarget = null;
            for (EntityPlayer player : mc.theWorld.playerEntities) {
                if (this.isBlockThreat(player)) {
                    ids.add(player.getEntityId());
                    double distance = this.blockDistanceSq(player);
                    if (distance < nearest) {
                        this.blockTarget = player;
                        nearest = distance;
                    }
                }
            }
            int[] danger = new int[ids.size()];
            for (int i = 0; i < danger.length; i++) {
                danger[i] = ids.get(i);
            }
            this.adaptiveBlock.configureRestartPrediction(this.autoBlockRestartPrediction.getValue());
            this.adaptiveBlock.configureTiming(this.autoBlockRhythmTiming.getValue()
                            && (!this.autoBlockAutoLatency.getValue() || this.blockLatency.hasSamples()),
                    this.autoBlockAutoLatency.getValue() ? this.blockLatency.getPingMs() / 50.0 : 0.0,
                    this.autoBlockAutoLatency.getValue() ? this.blockLatency.getVariationMs() / 50.0 : 0.0);
            this.adaptiveBlock.step(tick, danger, inputOk, attackRequested,
                    this.autoBlockMaximumHoldTicks.getValue().intValue(), this.autoBlockMinimumReleaseTicks.getValue(),
                    this.autoBlockPreblockTicks.getValue(), this.blockPredictionLead(), this.blockPadding(), this.autoBlockPredict.getValue());
            this.ownsBlockInput = inputOk && (this.adaptiveBlock.isBlocking() || wasUsing
                    || danger.length > 0 || !this.adaptiveBlock.allowsAttack());
            use = inputOk && this.adaptiveBlock.isBlocking() || !suppressManual && right;
            allowAttack &= !inputOk || this.adaptiveBlock.allowsAttack();
            this.fakeBlocking = false;
            useAutoBlockAps = inputOk && (this.ownsBlockInput || mouseControlled);
        } else {
            this.prepareBlockPackets();
            boolean hurtOk = (!this.autoBlockRequireDamage.getValue() || mc.thePlayer.hurtTime != 0)
                    && mc.thePlayer.hurtTime <= sampleBlockTicks(this.autoBlockMaxHurtTime.getValue());
            boolean eligible = inputOk && hurtOk;
            this.blockTarget = this.findBlockTarget();
            double range = this.autoBlockDetectionRange.getValue();
            boolean inRange = this.blockTarget != null && this.blockDistanceSq(this.blockTarget) < range * range;
            this.fakeBlocking = inputOk && this.autoBlockFakeAnimation.getValue()
                    && (!this.autoBlockAnimationOnlyInRange.getValue() || inRange);
            if (tick != this.lastBlockTick) {
                int oldLag = this.slinkyBlock.getLagTicks();
                this.slinkyBlock.step(eligible, inRange, this.blockTarget == null ? 0 : this.blockTarget.getEntityId(),
                        mc.thePlayer.hurtTime, tick, mc.thePlayer.getLastAttackerTime(),
                        sampleBlockTicks(this.autoBlockMaximumHoldTicks.getValue()),
                        sampleBlockTicks(this.autoBlockLagDurationTicks.getValue()),
                        RandomUtil.nextDouble(0.0, 100.0) < this.autoBlockLagChance.getValue(),
                        this.autoBlockPreventDelayingAttacks.getValue(), this.autoBlockAgainImmediately.getValue());
                if (this.blockPackets != null) {
                    if (oldLag > 0 && this.slinkyBlock.getLagTicks() == 0) {
                        this.blockPackets.release();
                    } else if (oldLag == 0 && this.slinkyBlock.getLagTicks() > 0) {
                        this.blockPackets.begin(this.slinkyBlock.getLagTicks());
                    }
                }
            }
            this.ownsBlockInput = eligible || this.slinkyBlock.isBlocking();
            use = this.slinkyBlock.isBlocking() || !suppressManual && right;
            boolean damageOk = !this.autoBlockRequireDamage.getValue() || mc.thePlayer.hurtTime != 0;
            useAutoBlockAps = inputOk && (this.slinkyBlock.isBlocking() || mouseControlled || inRange && damageOk);
        }
        this.lastBlockTick = tick;
        this.blocking = this.ownsBlockInput || suppressManual;
        this.syncAttackDelayForApsMode(useAutoBlockAps);
        if (this.ownsBlockInput || controlledBefore || suppressManual) {
            if (!use && wasUsing) {
                this.releaseBlock();
            } else if (use && !wasUsing && !Myau.packetStateTracker.digging && !Myau.packetStateTracker.placing) {
                this.advancedBlockRequested = true;
            }
        }
        return allowAttack;
    }

    private void receiveAdaptivePacket(ReceivePacketEvent event) {
        if (!this.isAdaptiveAutoBlock() || mc.theWorld == null || mc.thePlayer == null
                || !(event.getPacket() instanceof S0BPacketAnimation || event.getPacket() instanceof S19PacketEntityStatus)) {
            return;
        }
        World world = mc.theWorld;
        EntityPlayer self = mc.thePlayer;
        // ReceivePacketEvent can run on Netty. Keep the learned state on the game thread.
        mc.addScheduledTask(() -> {
            if (!this.isEnabled() || !this.isAdaptiveAutoBlock() || mc.theWorld != world || mc.thePlayer != self
                    || !this.advancedBlockUnavailable().isEmpty() || !this.advancedBlockInputAllowed()) {
                return;
            }
            this.synchronizeAutoBlock();
            if (event.getPacket() instanceof S0BPacketAnimation) {
                S0BPacketAnimation swing = (S0BPacketAnimation) event.getPacket();
                Entity entity = world.getEntityByID(swing.getEntityID());
                if (swing.getAnimationType() == 0 && entity instanceof EntityPlayer && this.isBlockThreat((EntityPlayer) entity)) {
                    this.adaptiveBlock.recordSwing(entity.getEntityId(), self.ticksExisted);
                }
            } else {
                S19PacketEntityStatus status = (S19PacketEntityStatus) event.getPacket();
                if (status.getOpCode() == 2 && status.getEntity(world) == self) {
                    this.adaptiveBlock.recordDamage(self.ticksExisted);
                }
            }
        });
    }

    private boolean performAttack(float yaw, float pitch) {
        if (Myau.packetStateTracker.digging || Myau.packetStateTracker.placing) {
            return false;
        }
        if (this.isUsingSword() && this.autoBlock.getValue() != 1) {
            return false;
        }
        if (this.attackDelay > 0L) {
            return false;
        }
        HitSelect hitSelect = (HitSelect) Myau.moduleManager.modules.get(HitSelect.class);
        if (hitSelect.isEnabled() && hitSelect.shouldCancelHit(this.target.entity)) {
            return false;
        }
        this.attackDelay += this.getAttackDelay();
        mc.thePlayer.swingItem();
        boolean canHit;
        if (this.rotations.getValue() == 0) {
            canHit = this.isInAttackRange(this.target.distance);
        } else {
            Vec3 eyePos = mc.thePlayer.getPositionEyes(1.0F);
            double range = this.attackRange.getValue().doubleValue();
            canHit = this.throughWalls.getValue()
                    ? RotationUtil.interceptBox(this.target.boundingBox, eyePos, yaw, pitch, range) != null
                    : !RotationUtil.isRayBlocked(this.target.boundingBox, eyePos, yaw, pitch, range);
        }
        if (!canHit) {
            return false;
        }
        ((IAccessorPlayerControllerMP) mc.playerController).callSyncCurrentPlayItem();
        PacketUtil.sendPacket(new C02PacketUseEntity(this.target.entity, C02PacketUseEntity.Action.ATTACK));
        if (mc.playerController.getCurrentGameType() != WorldSettings.GameType.SPECTATOR) {
            PlayerUtil.attackEntity(this.target.entity);
        }
        this.attacked = true;
        return true;
    }

    private void startBlock() {
        ((IAccessorPlayerControllerMP) mc.playerController).callSyncCurrentPlayItem();
        this.sendBlockUse(mc.thePlayer.getHeldItem());
    }

    private void sendBlockUse(ItemStack stack) {
        PacketUtil.sendPacket(new C08PacketPlayerBlockPlacement(stack));
        mc.thePlayer.setItemInUse(stack, stack.getMaxItemUseDuration());
        this.blockingSent = true;
    }

    private void releaseBlock() {
        PacketUtil.sendPacket(new C07PacketPlayerDigging(Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN));
        mc.thePlayer.stopUsingItem();
        this.blockingSent = false;
    }

    private void interactAndBlock(float yaw, float pitch) {
        if (this.target == null) {
            return;
        }
        MovingObjectPosition hit = RotationUtil.interceptBox(this.target.boundingBox, yaw, pitch, 8.0);
        if (hit == null) {
            return;
        }
        ((IAccessorPlayerControllerMP) mc.playerController).callSyncCurrentPlayItem();
        PacketUtil.sendPacket(new C02PacketUseEntity(
                this.target.entity,
                new Vec3(hit.hitVec.xCoord - this.target.x, hit.hitVec.yCoord - this.target.y, hit.hitVec.zCoord - this.target.z)
        ));
        PacketUtil.sendPacket(new C02PacketUseEntity(this.target.entity, C02PacketUseEntity.Action.INTERACT));
        PacketUtil.sendPacket(new C08PacketPlayerBlockPlacement(mc.thePlayer.getHeldItem()));
        mc.thePlayer.setItemInUse(mc.thePlayer.getHeldItem(), mc.thePlayer.getHeldItem().getMaxItemUseDuration());
        this.blockingSent = true;
    }

    private boolean canEngageTarget() {
        if (this.target == null) {
            return false;
        }
        if (this.inventoryCheck.getValue() && mc.currentScreen instanceof GuiContainer) {
            return false;
        }
        if (this.weaponsOnly.getValue()
                && !ItemUtil.isHoldingWeapon()
                && (!this.allowTools.getValue() || !ItemUtil.isHoldingTool())) {
            return false;
        }
        if ((ItemUtil.isEatingOrDrinking() || ItemUtil.isHoldingBow()) && PlayerUtil.isUsingItem()) {
            return false;
        }
        AutoHeal autoHeal = (AutoHeal) Myau.moduleManager.modules.get(AutoHeal.class);
        if (autoHeal.isEnabled() && autoHeal.isSwitching()) {
            return false;
        }
        BedNuker bedNuker = (BedNuker) Myau.moduleManager.modules.get(BedNuker.class);
        if (bedNuker.isEnabled() && bedNuker.isBreaking()) {
            return false;
        }
        Scaffold scaffold = (Scaffold) Myau.moduleManager.modules.get(Scaffold.class);
        if (scaffold.isEnabled()) {
            return false;
        }
        boolean attacking = PlayerUtil.isAttacking();
        if (this.allowMining.getValue() && attacking && mc.objectMouseOver.typeOfHit.equals(MovingObjectType.BLOCK)) {
            return false;
        }
        return !this.requirePress.getValue() || attacking;
    }

    private boolean canAutoBlock() {
        if (!ItemUtil.isHoldingSword()) {
            return false;
        }
        if (this.autoBlock.getValue() == 0) {
            return true;
        }
        if (this.autoBlock.getValue() == 8) {
            return this.targetInBlockRange;
        }
        return !this.autoBlockRequirePress.getValue() && this.targetInBlockRange || PlayerUtil.isUsingItem();
    }

    private boolean isValidTarget(EntityLivingBase entity) {
        if (entity == mc.thePlayer || entity == mc.thePlayer.ridingEntity) {
            return false;
        }
        if (entity == mc.getRenderViewEntity() || entity == mc.getRenderViewEntity().ridingEntity) {
            return false;
        }
        if (entity.deathTime > 0) {
            return false;
        }
        if (entity instanceof EntityOtherPlayerMP) {
            EntityPlayer player = (EntityPlayer) entity;
            if (!this.players.getValue()) {
                return false;
            }
            if (TeamUtil.isFriend(player)) {
                return false;
            }
            if (TeamUtil.isEnemy(player)) {
                return true;
            }
            if (this.teams.getValue() && TeamUtil.isSameTeam(player)) {
                return false;
            }
            return !this.botCheck.getValue() || !TeamUtil.isBot(player);
        }
        if (entity instanceof EntityDragon || entity instanceof EntityWither) {
            return this.bosses.getValue();
        }
        if (entity instanceof EntityMob || entity instanceof EntitySlime) {
            if (entity instanceof EntitySilverfish) {
                if (!this.silverfish.getValue()) {
                    return false;
                }
                return !this.teams.getValue() || !TeamUtil.hasTeamArmorStand(entity);
            }
            return this.mobs.getValue();
        }
        if (entity instanceof EntityAnimal
                || entity instanceof EntityBat
                || entity instanceof EntitySquid
                || entity instanceof EntityVillager) {
            return this.animals.getValue();
        }
        if (entity instanceof EntityIronGolem) {
            if (!this.golems.getValue()) {
                return false;
            }
            return !this.teams.getValue() || !TeamUtil.hasTeamArmorStand(entity);
        }
        return false;
    }

    private boolean isInAnyRange(double distance) {
        return this.isInAutoBlockRange(distance) || this.isInSwingRange(distance) || this.isInAttackRange(distance);
    }

    private boolean isInAutoBlockRange(double distance) {
        if (this.autoBlock.getValue() == 0) {
            return false;
        }
        return distance <= (this.isAdvancedAutoBlock() ? this.autoBlockDetectionRange.getValue() : this.autoBlockRange.getValue());
    }

    private boolean isInSwingRange(double distance) {
        return distance <= this.swingRange.getValue().doubleValue();
    }

    private boolean isInAttackRange(double distance) {
        return distance <= this.attackRange.getValue().doubleValue();
    }

    private boolean isEnemyPlayer(EntityLivingBase entity) {
        return entity instanceof EntityPlayer && TeamUtil.isEnemy((EntityPlayer) entity);
    }

    private int findSpoofSlot(int currentSlot) {
        for (int slot = 0; slot < 9; ++slot) {
            if (slot != currentSlot && mc.thePlayer.inventory.getStackInSlot(slot) == null) {
                return slot;
            }
        }
        for (int slot = 0; slot < 9; ++slot) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
            if (slot != currentSlot && stack != null && !stack.hasDisplayName()) {
                return slot;
            }
        }
        return Math.floorMod(currentSlot - 1, 9);
    }

    private int findSecondarySwordSlot(int currentSlot) {
        for (int slot = 0; slot < 9; ++slot) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
            if (slot != currentSlot && stack != null && stack.getItem() instanceof ItemSword) {
                return slot;
            }
        }
        return -1;
    }

    private int compareTargets(EntityBox first, EntityBox second) {
        int comparison = 0;
        switch (this.sort.getValue()) {
            case 1:
                comparison = Float.compare(TeamUtil.getEffectiveHealth(first.entity), TeamUtil.getEffectiveHealth(second.entity));
                break;
            case 2:
                comparison = Integer.compare(first.entity.hurtResistantTime, second.entity.hurtResistantTime);
                break;
            case 3:
                comparison = Float.compare(first.fov, second.fov);
                break;
        }
        return comparison != 0 ? comparison : Double.compare(first.distance, second.distance);
    }

    private void logHealthDelta(float healthDelta) {
        if (healthDelta != 0.0F && this.lastHealthLogTick != mc.thePlayer.ticksExisted) {
            this.lastHealthLogTick = mc.thePlayer.ticksExisted;
            String colorPrefix = healthDelta > 0.0F ? "&a" : "&c";
            ChatUtil.sendFormatted(String.format(
                    "%sHealth: %s&l%s&r (&otick: %d&r)&r",
                    Myau.clientName,
                    colorPrefix,
                    HEALTH_FORMAT.format((double) healthDelta),
                    mc.thePlayer.ticksExisted
            ));
        }
    }

    public EntityLivingBase getTarget() {
        return this.target != null ? this.target.entity : null;
    }

    public boolean isAttackAllowed() {
        if (this.inventoryCheck.getValue() && mc.currentScreen instanceof GuiContainer) {
            return false;
        }
        if (((IAccessorPlayerControllerMP) mc.playerController).getIsHittingBlock()) {
            return false;
        }
        Scaffold scaffold = (Scaffold) Myau.moduleManager.modules.get(Scaffold.class);
        if (scaffold.isEnabled()) {
            return false;
        }
        if (this.weaponsOnly.getValue()
                && !ItemUtil.isHoldingWeapon()
                && (!this.allowTools.getValue() || !ItemUtil.isHoldingTool())) {
            return false;
        }
        return !this.requirePress.getValue() || PlayerUtil.isAttacking();
    }

    public boolean shouldFakeBlock() {
        return this.fakeBlocking && ItemUtil.isHoldingSword();
    }

    public boolean isUsingSword() {
        return (mc.thePlayer.isUsingItem() || this.blockingSent) && ItemUtil.isHoldingSword();
    }

    public boolean isBlocking() {
        return this.blocking;
    }

    private void finishAugustusRotationTick(UpdateEvent event) {
        if (!this.isAugustusRotationMode()) {
            return;
        }
        boolean hadTarget = this.augustusRotations.hasActiveRotationThisTick();
        Rotation back = this.augustusRotations.finishTick(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch);
        if (!hadTarget) {
            if (back != null) {
                event.setRotation(back.yaw, back.pitch, 1);
                if (this.rotations.getValue() == 3 && !this.augustusRotations.isLegitTest()) {
                    Myau.rotationManager.setRotation(back.yaw, back.pitch, 1, true);
                }
                if (this.moveFix.getValue() != 0 || this.rotations.getValue() == 3) {
                    event.setMoveYaw(back.yaw, 1);
                }
            } else {
                this.augustusRotations.onNoTarget();
            }
        }
    }

    @EventTarget(priority = -50)
    public void onUpdate(UpdateEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.isAugustusRotationMode()) {
            this.augustusRotations.beginTick(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch);
        }
        try {
            this.onUpdateInternal(event);
        } finally {
            this.finishAugustusRotationTick(event);
        }
    }

    private void onUpdateInternal(UpdateEvent event) {
        this.synchronizeAutoBlock();
        if (this.isAdvancedAutoBlock()) {
            if (this.attackDelay > 0L) {
                this.attackDelay -= 50L;
            }
            if (this.blockTransitionPending) {
                this.blockTransitionPending = false;
                return;
            }
            boolean canEngage = this.canEngageTarget();
            boolean attackRequested = canEngage && this.target.visible
                    && this.isInSwingRange(this.target.distance) && this.attackDelay <= 0L;
            boolean allowAttack = this.updateAdvancedBlock(attackRequested);
            if (canEngage) {
                this.attackTarget(event, allowAttack);
            }
            if (this.advancedBlockRequested) {
                this.startBlock();
            }
            return;
        }
        int syncedSlot = ((IAccessorPlayerControllerMP) mc.playerController).getCurrentPlayerItem();
        boolean canEngage = this.canEngageTarget();
        boolean canAttackThisTick = canEngage;
        boolean shouldBlock = canEngage && this.canAutoBlock();
        boolean hurtPauseBlock = this.autoBlock.getValue() != 0
                && this.autoBlock.getValue() != 8
                && shouldBlock
                && (Myau.hurtTimeTracker.getHurtTicks() > this.autoBlockHurtTime.getValue() || this.blockCooldownRemaining > 0L);

        if (this.attackDelay > 0L) {
            this.attackDelay -= 50L;
        }
        if (this.blockHoldRemaining > 0L) {
            this.blockHoldRemaining -= 50L;
        }
        if (this.blockCooldownRemaining > 0L) {
            this.blockCooldownRemaining -= 50L;
        }

        if (!shouldBlock || hurtPauseBlock) {
            if (this.blocking && this.isUsingSword() && !Myau.packetStateTracker.digging && !Myau.packetStateTracker.placing) {
                switch (this.autoBlock.getValue()) {
                    case 4:
                    case 5: {
                        int spoofSlot = this.findSpoofSlot(syncedSlot);
                        PacketUtil.sendPacket(new C09PacketHeldItemChange(spoofSlot));
                        ((IAccessorPlayerControllerMP) mc.playerController).setCurrentPlayerItem(spoofSlot);
                        canAttackThisTick = false;
                        break;
                    }
                    default: {
                        this.releaseBlock();
                        canAttackThisTick = false;
                        break;
                    }
                }
            }
            Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
            this.blocking = false;
            this.fakeBlocking = false;
            if (this.blockHoldRemaining > 0L) {
                this.blockHoldRemaining = 0L;
            }
            this.blockStage = 0;
        }

        if (!canEngage) {
            this.syncAttackDelayForApsMode(false);
            return;
        }

        if (hurtPauseBlock) {
            shouldBlock = false;
            this.blocking = true;
            this.fakeBlocking = true;
        }

        boolean shouldStartBlock = false;
        if (shouldBlock) {
            switch (this.autoBlock.getValue()) {
                case 0: {
                    Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                    this.blocking = false;
                    this.fakeBlocking = false;
                    if (PlayerUtil.isUsingItem()
                            && !this.isUsingSword()
                            && !Myau.packetStateTracker.digging
                            && !Myau.packetStateTracker.placing) {
                        shouldStartBlock = true;
                    }
                    break;
                }
                case 1: {
                    Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                    this.blocking = true;
                    this.fakeBlocking = false;
                    if (!this.isUsingSword() && !Myau.packetStateTracker.digging && !Myau.packetStateTracker.placing) {
                        shouldStartBlock = true;
                    }
                    break;
                }
                case 2: {
                    this.blocking = true;
                    this.fakeBlocking = true;
                    if (!Myau.packetStateTracker.digging && !Myau.packetStateTracker.placing) {
                        switch (this.blockStage) {
                            case 0:
                                if (!this.isUsingSword()) {
                                    shouldStartBlock = true;
                                    this.blockHoldRemaining += this.getBlockHoldDuration();
                                }
                                this.blinkResetPending = true;
                                this.blockStage = 1;
                                break;
                            case 1:
                                if (this.blockHoldRemaining <= 0L) {
                                    if (this.isUsingSword()) {
                                        this.releaseBlock();
                                        canAttackThisTick = false;
                                    }
                                    this.blockCooldownRemaining += this.getBlockDelayDuration();
                                    this.blockStage = 0;
                                } else {
                                    this.blinkResetPending = true;
                                }
                                break;
                            default:
                                this.blockStage = 0;
                                break;
                        }
                    }
                    break;
                }
                case 3: {
                    this.blocking = true;
                    this.fakeBlocking = true;
                    if (!Myau.packetStateTracker.digging && !Myau.packetStateTracker.placing) {
                        switch (this.blockStage) {
                            case 0:
                                if (!this.isUsingSword()) {
                                    shouldStartBlock = true;
                                    this.blockHoldRemaining += this.getBlockHoldDuration();
                                }
                                this.blinkResetPending = true;
                                this.blockStage = 1;
                                break;
                            case 1:
                                if (this.isUsingSword()) {
                                    this.releaseBlock();
                                    canAttackThisTick = false;
                                }
                                if (this.blockHoldRemaining <= 0L) {
                                    this.blockCooldownRemaining += this.getBlockDelayDuration();
                                    this.blockStage = 0;
                                }
                                break;
                            default:
                                this.blockStage = 0;
                                break;
                        }
                    }
                    break;
                }
                case 4: {
                    this.blocking = true;
                    this.fakeBlocking = true;
                    if (mc.thePlayer.inventory.currentItem == syncedSlot
                            && !Myau.packetStateTracker.digging
                            && !Myau.packetStateTracker.placing) {
                        switch (this.blockStage) {
                            case 0:
                                if (!this.isUsingSword()) {
                                    shouldStartBlock = true;
                                    this.blockHoldRemaining += this.getBlockHoldDuration();
                                }
                                this.blinkResetPending = true;
                                this.blockStage = 1;
                                break;
                            case 1:
                                if (this.isUsingSword()) {
                                    int spoofSlot = this.findSpoofSlot(syncedSlot);
                                    PacketUtil.sendPacket(new C09PacketHeldItemChange(spoofSlot));
                                    ((IAccessorPlayerControllerMP) mc.playerController).setCurrentPlayerItem(spoofSlot);
                                    canAttackThisTick = false;
                                }
                                if (this.blockHoldRemaining <= 0L) {
                                    this.blockCooldownRemaining += this.getBlockDelayDuration();
                                    this.blockStage = 0;
                                }
                                break;
                            default:
                                this.blockStage = 0;
                                break;
                        }
                    }
                    break;
                }
                case 5: {
                    Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                    this.blocking = true;
                    this.fakeBlocking = false;
                    if (!Myau.packetStateTracker.digging
                            && !Myau.packetStateTracker.placing
                            && mc.thePlayer.inventory.currentItem == syncedSlot
                            && (!this.isUsingSword() || this.blockHoldRemaining <= 0L)) {
                        int spoofSlot = this.findSpoofSlot(syncedSlot);
                        PacketUtil.sendPacket(new C09PacketHeldItemChange(spoofSlot));
                        PacketUtil.sendPacket(new C09PacketHeldItemChange(syncedSlot));
                        shouldStartBlock = true;
                        this.blockHoldRemaining += this.getBlockHoldDuration();
                    }
                    break;
                }
                case 6: {
                    Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                    this.blocking = true;
                    this.fakeBlocking = true;
                    if (mc.thePlayer.inventory.currentItem == syncedSlot
                            && !Myau.packetStateTracker.digging
                            && !Myau.packetStateTracker.placing) {
                        switch (this.blockStage) {
                            case 0:
                                if (!this.isUsingSword()) {
                                    shouldStartBlock = true;
                                    this.blockHoldRemaining += this.getBlockHoldDuration();
                                }
                                this.blockStage = 1;
                                break;
                            case 1:
                                if (this.blockHoldRemaining <= 0L) {
                                    if (this.isUsingSword()) {
                                        int swordSlot = this.findSecondarySwordSlot(syncedSlot);
                                        if (swordSlot != -1) {
                                            PacketUtil.sendPacket(new C09PacketHeldItemChange(swordSlot));
                                            ((IAccessorPlayerControllerMP) mc.playerController).setCurrentPlayerItem(swordSlot);
                                            this.sendBlockUse(mc.thePlayer.inventory.getStackInSlot(swordSlot));
                                        } else {
                                            this.releaseBlock();
                                        }
                                        canAttackThisTick = false;
                                    }
                                    this.blockCooldownRemaining += this.getBlockDelayDuration();
                                    this.blockStage = 0;
                                }
                                break;
                            default:
                                this.blockStage = 0;
                                break;
                        }
                    }
                    break;
                }
                case 7: {
                    Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                    this.blocking = true;
                    this.fakeBlocking = true;
                    if (!Myau.packetStateTracker.digging && !Myau.packetStateTracker.placing) {
                        switch (this.blockStage) {
                            case 0:
                                if (!this.isUsingSword()) {
                                    shouldStartBlock = true;
                                    this.blockHoldRemaining += this.getBlockHoldDuration();
                                }
                                this.blockStage = 1;
                                break;
                            case 1:
                                if (this.blockHoldRemaining <= 0L) {
                                    if (this.isUsingSword()) {
                                        this.releaseBlock();
                                        canAttackThisTick = false;
                                    }
                                    this.blockCooldownRemaining += this.getBlockDelayDuration();
                                    this.blockStage = 0;
                                }
                                break;
                            default:
                                this.blockStage = 0;
                                break;
                        }
                    }
                    break;
                }
                case 8: {
                    Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
                    this.blocking = false;
                    this.fakeBlocking = true;
                    if (PlayerUtil.isUsingItem()
                            && !this.isUsingSword()
                            && !Myau.packetStateTracker.digging
                            && !Myau.packetStateTracker.placing) {
                        shouldStartBlock = true;
                    }
                    break;
                }
            }
        }

        this.syncAttackDelayForApsMode(this.blocking);

        boolean didAttack = this.attackTarget(event, canAttackThisTick);
        if (shouldStartBlock) {
            if (didAttack) {
                this.interactAndBlock(event.getYaw(), event.getPitch());
            } else {
                this.startBlock();
            }
        }
    }

    private boolean attackTarget(UpdateEvent event, boolean canAttackThisTick) {
        boolean didAttack = false;
        if (this.target.visible && this.isInSwingRange(this.target.distance)) {
            if (this.rotations.getValue() == 2 || this.rotations.getValue() == 3) {
                float targetYaw;
                float targetPitch;
                if (this.isAugustusRotationMode()) {
                    Rotation augRot = this.augustusRotations.computeTargetRotation(
                            this.target.entity,
                            event.getLastYaw(),
                            event.getLastPitch(),
                            this.attackRange.getValue().doubleValue(),
                            this.throughWalls.getValue()
                    );
                    targetYaw = augRot.yaw;
                    targetPitch = MathHelper.clamp_float(augRot.pitch, -90.0F, 90.0F);
                } else {
                    float lastYaw = event.getLastYaw();
                    float lastPitch = event.getLastPitch();
                    float[] angleDelta = new float[]{
                            MathHelper.wrapAngleTo180_float(this.target.yaw - lastYaw),
                            this.target.pitch - lastPitch
                    };
                    if (Math.abs(angleDelta[0]) < 0.5F) {
                        angleDelta[0] = 0.0F;
                    }
                    if (Math.abs(angleDelta[1]) < 0.5F) {
                        angleDelta[1] = 0.0F;
                    }
                    angleDelta[0] = RotationUtil.clampAngle(angleDelta[0], this.angleStep.getValue().floatValue() * RandomUtil.nextFloat(0.75F, 1.0F));
                    angleDelta[1] = RotationUtil.clampAngle(angleDelta[1], this.angleStep.getValue().floatValue() * RandomUtil.nextFloat(0.75F, 1.0F) * 0.5F);
                    angleDelta[0] = RotationUtil.smoothAngle(angleDelta[0], this.smoothing.getValue().floatValue() / 100.0F + RandomUtil.nextFloat(-0.05F, 0.05F));
                    angleDelta[1] = RotationUtil.smoothAngle(angleDelta[1], this.smoothing.getValue().floatValue() / 100.0F + RandomUtil.nextFloat(-0.05F, 0.05F));
                    float sensitivityFactor = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
                    float gcdScale = sensitivityFactor * sensitivityFactor * sensitivityFactor * 8.0F;
                    if (angleDelta[0] == 0.0F && angleDelta[1] != 0.0F) {
                        angleDelta[0] += gcdScale * 0.15F * (RandomUtil.nextBoolean() ? 1.0F : -1.0F);
                    }
                    if (angleDelta[0] != 0.0F && angleDelta[1] == 0.0F) {
                        angleDelta[1] += gcdScale * 0.15F * (RandomUtil.nextBoolean() ? 1.0F : -1.0F);
                    }
                    targetYaw = RotationUtil.quantizeAngle(lastYaw + angleDelta[0], lastYaw);
                    targetPitch = RotationUtil.quantizeAngle(lastPitch + angleDelta[1], lastPitch);
                    targetPitch = MathHelper.clamp_float(targetPitch, -90.0F, 90.0F);
                }
                event.setRotation(targetYaw, targetPitch, 1);
                if (this.rotations.getValue() == 3 && (!this.isAugustusRotationMode() || !this.augustusRotations.isLegitTest())) {
                    Myau.rotationManager.setRotation(targetYaw, targetPitch, 1, true);
                }
                if (this.moveFix.getValue() != 0 || this.rotations.getValue() == 3) {
                    event.setMoveYaw(targetYaw, 1);
                }
            }
            if (canAttackThisTick) {
                didAttack = this.performAttack(event.getYaw(), event.getPitch());
            }
        }

        return didAttack;
    }

    @EventTarget(priority = -50)
    public void onPostUpdate(PostUpdateEvent event) {
        if (this.blinkResetPending) {
            this.blinkResetPending = false;
            Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
            Myau.blinkManager.setBlinkState(true, BlinkModules.AUTO_BLOCK);
        }
    }

    @EventTarget
    public void onTick(TickEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        this.synchronizeAutoBlock();
        if (this.isAdvancedAutoBlock()) {
            this.blockPaused = this.advancedBlockUnavailable();
            if (!this.blockPaused.isEmpty()) {
                this.resetAdvancedBlock(true, this.blockWorld == mc.theWorld);
            }
            BlockHitCounter.tick();
        }
        Vec3 eyePos = mc.thePlayer.getPositionEyes(1.0F);
        ArrayList<EntityBox> candidates = new ArrayList<>();
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (entity instanceof EntityLivingBase) {
                EntityLivingBase living = (EntityLivingBase) entity;
                if (this.isValidTarget(living)) {
                    double borderSize = living.getCollisionBorderSize();
                    AxisAlignedBB boundingBox = living.getEntityBoundingBox().expand(borderSize, borderSize, borderSize);
                    double distance = RotationUtil.distanceToBox(boundingBox, eyePos);
                    if (this.isInAnyRange(distance)) {
                        float angle = RotationUtil.angleToBox(boundingBox, eyePos);
                        if (!(angle > this.fov.getValue().floatValue())) {
                            float[] targetRotations = RotationUtil.getRotationsToBox(boundingBox);
                            float yaw = targetRotations[0];
                            float pitch = targetRotations[1];
                            boolean visible = true;
                            if (!this.throughWalls.getValue() && RotationUtil.isRayBlocked(boundingBox, eyePos, yaw, pitch, 8.0)) {
                                if (RotationUtil.isRayBlocked(boundingBox, eyePos, mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, 8.0)) {
                                    visible = false;
                                } else {
                                    yaw = mc.thePlayer.rotationYaw;
                                    pitch = mc.thePlayer.rotationPitch;
                                }
                            }
                            candidates.add(new EntityBox(
                                    living,
                                    boundingBox,
                                    living.posX,
                                    living.posY,
                                    living.posZ,
                                    yaw,
                                    pitch,
                                    distance,
                                    angle,
                                    visible
                            ));
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            this.target = null;
            this.targetInBlockRange = false;
            return;
        }

        this.targetInBlockRange = candidates.stream().anyMatch(box -> this.isInAutoBlockRange(box.distance));
        if (candidates.stream().anyMatch(box -> box.visible)) {
            candidates.removeIf(box -> !box.visible);
        }
        if (candidates.stream().anyMatch(box -> this.isInSwingRange(box.distance))) {
            candidates.removeIf(box -> !this.isInSwingRange(box.distance));
        }
        if (candidates.stream().anyMatch(box -> this.isInAttackRange(box.distance))) {
            candidates.removeIf(box -> !this.isInAttackRange(box.distance));
        }
        if (candidates.stream().anyMatch(box -> this.isEnemyPlayer(box.entity))) {
            candidates.removeIf(box -> !this.isEnemyPlayer(box.entity));
        }

        if (this.target != null && !this.switchTimer.hasTimeElapsed(this.switchDelay.getValue().longValue())) {
            Optional<EntityBox> currentTarget = candidates.stream()
                    .filter(box -> box.entity == this.target.entity)
                    .findFirst();
            if (currentTarget.isPresent()) {
                this.target = currentTarget.get();
                return;
            }
        }

        candidates.sort(this::compareTargets);
        if (this.mode.getValue() == 1 && this.attacked) {
            this.attacked = false;
            ++this.targetIndex;
        }
        if (this.mode.getValue() == 0 || this.targetIndex >= candidates.size()) {
            this.targetIndex = 0;
        }
        this.target = candidates.get(this.targetIndex);
        this.switchTimer.reset();
    }

    @EventTarget
    public void onPostTick(PostTickEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.isUsingSword() && !mc.thePlayer.isBlocking()) {
            mc.thePlayer.setItemInUse(mc.thePlayer.getHeldItem(), mc.thePlayer.getHeldItem().getMaxItemUseDuration());
        }
    }

    @EventTarget(priority = -100)
    public void onSendPacket(SendPacketEvent event) {
        if (!this.isEnabled() || event.isCancelled()) {
            return;
        }
        this.augustusRotations.onSendPacket(event.getPacket());
        if (event.getPacket() instanceof C07PacketPlayerDigging) {
            C07PacketPlayerDigging packet = (C07PacketPlayerDigging) event.getPacket();
            if (packet.getStatus() == Action.RELEASE_USE_ITEM) {
                this.blockingSent = false;
            }
        } else if (event.getPacket() instanceof C09PacketHeldItemChange) {
            this.blockingSent = false;
            if (this.blocking) {
                mc.thePlayer.stopUsingItem();
            }
        }
    }

    @EventTarget(priority = -100)
    public void onReceivePacket(ReceivePacketEvent event) {
        if (!this.isEnabled() || event.isCancelled()) {
            return;
        }
        this.receiveAdaptivePacket(event);
        if (this.debugLog.getValue() != 1 || mc.thePlayer == null) {
            return;
        }
        if (event.getPacket() instanceof S06PacketUpdateHealth) {
            S06PacketUpdateHealth packet = (S06PacketUpdateHealth) event.getPacket();
            this.logHealthDelta(packet.getHealth() - mc.thePlayer.getHealth());
        } else if (event.getPacket() instanceof S1CPacketEntityMetadata) {
            S1CPacketEntityMetadata packet = (S1CPacketEntityMetadata) event.getPacket();
            if (packet.getEntityId() == mc.thePlayer.getEntityId()) {
                for (WatchableObject watchable : packet.func_149376_c()) {
                    if (watchable.getDataValueId() == 6) {
                        this.logHealthDelta((Float) watchable.getObject() - mc.thePlayer.getHealth());
                    }
                }
            }
        }
    }

    @EventTarget
    public void onRightClickDelay(RightClickDelayEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.moveFix.getValue() == 1
                && this.rotations.getValue() != 3
                && RotationState.isRotated()
                && RotationState.getPriority() == 1.0F
                && MoveUtil.isForwardPressed()) {
            MoveUtil.fixStrafe(RotationState.getMoveYaw());
        }
    }

    @EventTarget
    public void onRender3D(Render3DEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (this.showTarget.getValue() != 0
                && this.target != null
                && TeamUtil.isEntityLoaded(this.target.entity)
                && this.isAttackAllowed()) {
            Color color = new Color(-1);
            switch (this.showTarget.getValue()) {
                case 1:
                    color = this.target.entity.hurtTime > 0 ? new Color(0xFF5555) : new Color(0x55FF55);
                    break;
                case 2:
                    color = ((HUD) Myau.moduleManager.modules.get(HUD.class)).getColor(System.currentTimeMillis());
                    break;
            }
            RenderUtil.enableRenderState();
            RenderUtil.drawEntityBox(this.target.entity, color.getRed(), color.getGreen(), color.getBlue(), 63, 0.1F);
            RenderUtil.disableRenderState();
        }
    }

    @EventTarget
    public void onLeftClick(LeftClickMouseEvent event) {
        if (this.blocking || this.blockTransitionPending) {
            event.setCancelled(true);
        } else if (this.isEnabled() && this.canEngageTarget() && this.isInSwingRange(this.target.distance)) {
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onRightClick(RightClickMouseEvent event) {
        if (this.isEnabled() && this.isAdvancedAutoBlock()) {
            if (this.ownsBlockInput || this.blockTransitionPending) {
                event.setCancelled(true);
            }
            return;
        }
        if (this.blocking) {
            event.setCancelled(true);
        } else if (this.isEnabled() && this.canEngageTarget() && this.isInSwingRange(this.target.distance)) {
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onHitBlock(HitBlockEvent event) {
        if (this.blocking) {
            event.setCancelled(true);
        } else if (this.isEnabled() && this.canEngageTarget() && this.isInSwingRange(this.target.distance)) {
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onCancelUse(CancelUseEvent event) {
        if (this.blocking) {
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        this.augustusRotations.onLoadWorld();
        if (this.isAdvancedAutoBlock() || this.trackedAutoBlock == 9 || this.trackedAutoBlock == 10) {
            this.resetAdvancedBlock(false, false);
            this.blockWorld = null;
            this.blockPlayer = null;
            this.target = null;
            this.targetInBlockRange = false;
            BlockHitCounter.resetForWorld(this.autoBlockHudResetOnWorld.getValue());
        }
    }

    private String getAutoBlockStatus() {
        if (!this.blockPaused.isEmpty()) {
            return "paused: " + this.blockPaused;
        }
        String status = this.isAdaptiveAutoBlock()
                ? this.adaptiveBlock.getDebugStatus()
                    + String.format(Locale.ROOT, " | ping %.0fms lead %.1ft pad %.1ft",
                            this.blockLatency.getPingMs(), this.blockPredictionLead(), this.blockPadding())
                : (this.slinkyBlock.isBlocking() ? "blocking " + this.slinkyBlock.getHeldTicks() + "t" : "idle")
                    + " | cooldown " + this.slinkyBlock.getCooldownTicks() + "t | lag " + this.slinkyBlock.getLagTicks()
                    + "t queued " + (this.blockPackets == null ? 0 : this.blockPackets.size());
        return status + (this.blockTarget == null ? "" : " | " + this.blockTarget.getName());
    }

    @EventTarget
    public void onRender2D(Render2DEvent event) {
        if (!this.isEnabled() || !this.isAdvancedAutoBlock() || !this.autoBlockHud.getValue()
                || mc.thePlayer == null || mc.theWorld == null || mc.gameSettings.hideGUI) {
            return;
        }
        ArrayList<String> lines = new ArrayList<>();
        if (this.autoBlockHudCounter.getValue()) {
            Collections.addAll(lines, BlockHitCounter.getSummaryLines());
        }
        if (this.autoBlockHudStatus.getValue()) {
            lines.add("\u00a77AutoBlock " + (this.isAdaptiveAutoBlock() ? "Adaptive" : "Slinky")
                    + " \u00a7f" + this.getAutoBlockStatus());
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        int y = resolution.getScaledHeight() / 2 + this.autoBlockHudOffsetY.getValue();
        for (String line : lines) {
            for (String wrapped : mc.fontRendererObj.listFormattedStringToWidth(line, Math.max(80, resolution.getScaledWidth() - 16))) {
                float x = (resolution.getScaledWidth() - mc.fontRendererObj.getStringWidth(wrapped)) / 2.0F;
                mc.fontRendererObj.drawStringWithShadow(wrapped, x, y, 0xFFFFFF);
                y += 11;
            }
        }
    }

    @Override
    public void onEnabled() {
        this.blockPaused = "";
        this.synchronizeAutoBlock();
        if (this.isAdvancedAutoBlock()) {
            this.resetAdvancedBlock(false, false);
            BlockHitCounter.reset();
        }
        this.target = null;
        this.targetInBlockRange = false;
        this.targetIndex = 0;
        this.attacked = false;
        this.attackDelay = 0L;
        this.blockHoldRemaining = 0L;
        this.blockCooldownRemaining = 0L;
        this.blockStage = 0;
        this.autoBlockApsActive = false;
        this.lastAutoBlockApsActive = false;
        this.augustusRotations.onEnable();
    }

    @Override
    public void onDisabled() {
        this.augustusRotations.onDisable();
        if (this.isAdvancedAutoBlock() || this.trackedAutoBlock == 9 || this.trackedAutoBlock == 10) {
            this.resetAdvancedBlock(this.blockWorld == mc.theWorld, this.blockWorld == mc.theWorld);
        }
        BlockHitCounter.setActive(false);
        Myau.blinkManager.setBlinkState(false, BlinkModules.AUTO_BLOCK);
        this.blinkResetPending = false;
        this.blockingSent = false;
        this.blocking = false;
        this.fakeBlocking = false;
        this.autoBlockApsActive = false;
        this.lastAutoBlockApsActive = false;
    }

    @Override
    public void verifyValue(String propertyName) {
        if (this.autoBlock.getName().equals(propertyName)) {
            if (this.isEnabled()) {
                this.synchronizeAutoBlock();
            }
        } else if (this.swingRange.getName().equals(propertyName)) {
            if (this.swingRange.getValue() < this.attackRange.getValue()) {
                this.attackRange.setValue(this.swingRange.getValue());
            }
        } else if (this.attackRange.getName().equals(propertyName)) {
            if (this.swingRange.getValue() < this.attackRange.getValue()) {
                this.swingRange.setValue(this.attackRange.getValue());
            }
        } else if (this.minAps.getName().equals(propertyName)) {
            if (this.minAps.getValue() > this.maxAps.getValue()) {
                this.maxAps.setValue(this.minAps.getValue());
            }
        } else if (this.maxAps.getName().equals(propertyName)) {
            if (this.minAps.getValue() > this.maxAps.getValue()) {
                this.minAps.setValue(this.maxAps.getValue());
            }
        } else if (this.autoBlockMinAps.getName().equals(propertyName)) {
            if (this.autoBlockMinAps.getValue() > this.autoBlockMaxAps.getValue()) {
                this.autoBlockMaxAps.setValue(this.autoBlockMinAps.getValue());
            }
        } else if (this.autoBlockMaxAps.getName().equals(propertyName)) {
            if (this.autoBlockMinAps.getValue() > this.autoBlockMaxAps.getValue()) {
                this.autoBlockMinAps.setValue(this.autoBlockMaxAps.getValue());
            }
        } else {
            this.augustusRotations.notifyPropertyChanged(propertyName);
        }
    }

    @Override
    public String[] getSuffix() {
        return new String[]{CaseFormat.UPPER_UNDERSCORE.to(CaseFormat.UPPER_CAMEL, this.mode.getModeString())};
    }
}
