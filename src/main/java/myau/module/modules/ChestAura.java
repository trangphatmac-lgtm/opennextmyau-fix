package myau.module.modules;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.KeyEvent;
import myau.event.events.LoadWorldEvent;
import myau.event.events.MoveInputEvent;
import myau.event.events.PostUpdateEvent;
import myau.event.events.ReceivePacketEvent;
import myau.event.events.RightClickDelayEvent;
import myau.event.events.RightClickMouseEvent;
import myau.event.events.UpdateEvent;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.property.properties.ModeProperty;
import myau.util.MoveUtil;
import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.network.play.server.S24PacketBlockAction;
import net.minecraft.potion.Potion;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;

public class ChestAura extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final DecimalFormat df = new DecimalFormat("0.0", new DecimalFormatSymbols(Locale.US));

    private static final int MANUAL_IDLE = 0;
    private static final int MANUAL_STOP_SPRINT = 1;
    private static final int MANUAL_OPEN_CHEST = 2;
    private static final int MANUAL_RESTORE_SPRINT = 3;

    public final ModeProperty mode = new ModeProperty("mode", 0, new String[]{"Auto", "Manual"});
    public final FloatProperty range = new FloatProperty("range", 4.0f, 1.0f, 6.0f);
    public final BooleanProperty throughWalls = new BooleanProperty("through-walls", true);
    public final ModeProperty moveFix = new ModeProperty("move-fix", 1, new String[]{"None", "Silent", "Strict"});

    private final List<BlockPos> openedChests = new ArrayList<>();
    private TileEntityChest targetChest;
    private TileEntityChest manualTargetChest;
    private float[] rotations;
    private boolean isRotating;
    private int manualStage = MANUAL_IDLE;
    private boolean manualReadyToOpen;
    private boolean manualWasSprinting;
    private boolean cancelRightClick;
    private boolean scaffoldWasEnabled = false;
    private boolean scaffold2WasEnabled = false;

    public ChestAura() {
        super("ChestAura", false, 0);
    }

    @Override
    public void onEnabled() {
        if (this.mode.getValue() == 0) {
            Scaffold scaffold = (Scaffold) Myau.moduleManager.getModule(Scaffold.class);
            if (scaffold != null && scaffold.isEnabled()) {
                this.scaffoldWasEnabled = true;
                scaffold.setEnabled(false);
            }
            Scaffold2 scaffold2 = (Scaffold2) Myau.moduleManager.getModule(Scaffold2.class);
            if (scaffold2 != null && scaffold2.isEnabled()) {
                this.scaffold2WasEnabled = true;
                scaffold2.setEnabled(false);
            }
        }
        this.openedChests.clear();
        this.resetManualState();
    }

    @Override
    public void onDisabled() {
        if (this.scaffoldWasEnabled) {
            Scaffold scaffold = (Scaffold) Myau.moduleManager.getModule(Scaffold.class);
            if (scaffold != null) {
                scaffold.setEnabled(true);
            }
            this.scaffoldWasEnabled = false;
        }
        if (this.scaffold2WasEnabled) {
            Scaffold2 scaffold2 = (Scaffold2) Myau.moduleManager.getModule(Scaffold2.class);
            if (scaffold2 != null) {
                scaffold2.setEnabled(true);
            }
            this.scaffold2WasEnabled = false;
        }
        this.targetChest = null;
        this.isRotating = false;
        this.resetManualState();
    }

    private void resetManualState() {
        this.manualTargetChest = null;
        this.manualStage = MANUAL_IDLE;
        this.manualReadyToOpen = false;
        this.manualWasSprinting = false;
        this.cancelRightClick = false;
    }

    private boolean isSprintActive() {
        Sprint sprint = (Sprint) Myau.moduleManager.getModule(Sprint.class);
        return (sprint != null && sprint.isEnabled()) || mc.gameSettings.keyBindSprint.isKeyDown();
    }

    private boolean canRestoreSprint() {
        return mc.thePlayer != null
                && mc.thePlayer.movementInput != null
                && mc.thePlayer.movementInput.moveForward >= 0.8f
                && !mc.thePlayer.isCollidedHorizontally
                && !mc.thePlayer.isSneaking()
                && !mc.thePlayer.isUsingItem()
                && !mc.thePlayer.isPotionActive(Potion.blindness)
                && (mc.thePlayer.getFoodStats().getFoodLevel() > 6 || mc.thePlayer.capabilities.allowFlying);
    }

    private void abortManualToRestore() {
        this.manualTargetChest = null;
        this.targetChest = null;
        this.isRotating = false;
        this.manualReadyToOpen = false;
        this.cancelRightClick = false;
        this.manualStage = this.manualWasSprinting ? MANUAL_RESTORE_SPRINT : MANUAL_IDLE;
    }

    @EventTarget
    public void onWorldLoad(LoadWorldEvent event) {
        this.openedChests.clear();
        this.scaffoldWasEnabled = false;
        this.scaffold2WasEnabled = false;
        this.targetChest = null;
        this.isRotating = false;
        this.resetManualState();
    }

    private void addOpenedChest(BlockPos pos) {
        if (!this.openedChests.contains(pos)) {
            this.openedChests.add(pos);
        }
        if (mc.theWorld == null) {
            return;
        }
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        if (block instanceof BlockChest) {
            for (EnumFacing facing : EnumFacing.HORIZONTALS) {
                BlockPos neighbor = pos.offset(facing);
                if (mc.theWorld.getBlockState(neighbor).getBlock() == block) {
                    if (!this.openedChests.contains(neighbor)) {
                        this.openedChests.add(neighbor);
                    }
                }
            }
        }
    }

    private void syncOpenChests() {
        if (mc.theWorld == null) {
            return;
        }
        for (TileEntity tileEntity : mc.theWorld.loadedTileEntityList) {
            if (tileEntity instanceof TileEntityChest) {
                TileEntityChest chest = (TileEntityChest) tileEntity;
                if (chest.numPlayersUsing > 0) {
                    this.addOpenedChest(chest.getPos());
                }
            }
        }
    }

    private boolean isKillAuraTargeting() {
        KillAura killAura = (KillAura) Myau.moduleManager.getModule(KillAura.class);
        return killAura != null && killAura.isEnabled() && killAura.getTarget() != null;
    }

    private boolean isChestInRangeAndUnopened(TileEntityChest chest) {
        if (chest == null || mc.thePlayer == null || mc.theWorld == null) {
            return false;
        }
        BlockPos pos = chest.getPos();
        if (this.openedChests.contains(pos) || chest.isInvalid()) {
            return false;
        }
        double maxDistSq = this.range.getValue() * this.range.getValue();
        if (mc.thePlayer.getDistanceSq(pos) > maxDistSq) {
            return false;
        }
        return this.throughWalls.getValue() || mc.thePlayer.canEntityBeSeen(
                new EntityItem(mc.theWorld, pos.getX(), pos.getY(), pos.getZ()));
    }

    private void applyChestRotation(UpdateEvent event, TileEntityChest chest) {
        double x = chest.getPos().getX() + 0.5 - mc.thePlayer.posX;
        double y = chest.getPos().getY() + 0.5 - mc.thePlayer.posY - mc.thePlayer.getEyeHeight();
        double z = chest.getPos().getZ() + 0.5 - mc.thePlayer.posZ;
        double dist = Math.sqrt(x * x + z * z);

        float yaw = (float) (Math.atan2(z, x) * 180.0 / Math.PI) - 90.0f;
        float pitch = (float) -(Math.atan2(y, dist) * 180.0 / Math.PI);

        this.rotations = new float[]{yaw, pitch};

        event.setRotation(this.rotations[0], this.rotations[1], 1);
        mc.thePlayer.rotationYawHead = this.rotations[0];
        mc.thePlayer.renderYawOffset = this.rotations[0];
        this.isRotating = true;

        if (this.moveFix.getValue() != 0) {
            event.setMoveYaw(this.rotations[0], 1);
        }
    }

    private void openChest(TileEntityChest chest) {
        BlockPos pos = chest.getPos();
        if (mc.playerController.onPlayerRightClick(
                mc.thePlayer,
                mc.theWorld,
                mc.thePlayer.inventory.getCurrentItem(),
                pos,
                EnumFacing.UP,
                new Vec3(pos.getX(), pos.getY(), pos.getZ())
        )) {
            mc.thePlayer.swingItem();
            this.addOpenedChest(pos);
        }
    }

    @Override
    public String[] getSuffix() {
        return new String[]{this.mode.getModeString(), df.format(this.range.getValue())};
    }

    @EventTarget
    public void onKey(KeyEvent event) {
        if (!this.isEnabled() || this.mode.getValue() != 1 || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        if (event.getKey() != mc.gameSettings.keyBindUseItem.getKeyCode()) {
            return;
        }
        if (mc.currentScreen instanceof GuiContainer || mc.currentScreen instanceof GuiInventory) {
            return;
        }
        if (this.isKillAuraTargeting()) {
            return;
        }
        if (this.manualStage == MANUAL_STOP_SPRINT || this.manualStage == MANUAL_OPEN_CHEST) {
            this.cancelRightClick = true;
            return;
        }

        this.syncOpenChests();
        TileEntityChest chest = this.getClosestChest();
        if (chest != null) {
            this.manualWasSprinting = this.manualWasSprinting
                    || mc.thePlayer.isSprinting()
                    || (this.isSprintActive() && MoveUtil.isForwardPressed());
            mc.thePlayer.setSprinting(false);
            this.manualTargetChest = chest;
            this.manualStage = MANUAL_STOP_SPRINT;
            this.manualReadyToOpen = false;
            this.cancelRightClick = true;
        }
    }

    @EventTarget
    public void onRightClick(RightClickMouseEvent event) {
        if (!this.isEnabled() || this.mode.getValue() != 1) {
            return;
        }
        if (this.cancelRightClick) {
            this.cancelRightClick = false;
            event.setCancelled(true);
        }
    }

    @EventTarget
    public void onPacket(ReceivePacketEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        if (event.getPacket() instanceof S24PacketBlockAction) {
            S24PacketBlockAction packet = (S24PacketBlockAction) event.getPacket();
            if (packet.getData2() == 1) {
                this.addOpenedChest(packet.getBlockPosition());
            }
        }
    }

    @EventTarget
    public void onUpdate(UpdateEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        if (this.isKillAuraTargeting()) {
            if (this.manualStage == MANUAL_STOP_SPRINT || this.manualStage == MANUAL_OPEN_CHEST) {
                this.abortManualToRestore();
            } else {
                this.targetChest = null;
                this.isRotating = false;
            }
            return;
        }

        if (mc.currentScreen instanceof GuiContainer || mc.currentScreen instanceof GuiInventory) {
            if (this.manualStage == MANUAL_STOP_SPRINT || this.manualStage == MANUAL_OPEN_CHEST) {
                this.abortManualToRestore();
            } else {
                this.targetChest = null;
                this.isRotating = false;
            }
            return;
        }

        this.syncOpenChests();
        this.isRotating = false;

        if (this.mode.getValue() == 1) {
            if (this.manualStage == MANUAL_STOP_SPRINT) {
                this.targetChest = null;
                if (!this.isChestInRangeAndUnopened(this.manualTargetChest)) {
                    this.abortManualToRestore();
                }
                return;
            }
            if (this.manualStage == MANUAL_OPEN_CHEST) {
                if (!this.isChestInRangeAndUnopened(this.manualTargetChest)) {
                    this.abortManualToRestore();
                    return;
                }
                this.targetChest = this.manualTargetChest;
                this.applyChestRotation(event, this.targetChest);
                this.manualReadyToOpen = true;
                return;
            }
            this.targetChest = null;
            return;
        }

        if (this.manualStage != MANUAL_IDLE) {
            this.resetManualState();
        }

        this.targetChest = this.getClosestChest();

        if (this.targetChest != null) {
            this.applyChestRotation(event, this.targetChest);
            this.openChest(this.targetChest);
        }
    }

    @EventTarget
    public void onMoveInput(MoveInputEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || this.mode.getValue() != 1) {
            return;
        }
        if (this.manualStage == MANUAL_STOP_SPRINT || this.manualStage == MANUAL_OPEN_CHEST) {
            mc.thePlayer.setSprinting(false);
        } else if (this.manualStage == MANUAL_RESTORE_SPRINT) {
            if (this.manualWasSprinting && this.canRestoreSprint()) {
                mc.thePlayer.setSprinting(true);
            }
            this.manualStage = MANUAL_IDLE;
            this.manualWasSprinting = false;
        }
    }

    @EventTarget
    public void onPostUpdate(PostUpdateEvent event) {
        this.cancelRightClick = false;
        if (!this.isEnabled() || this.mode.getValue() != 1) {
            return;
        }
        if (this.manualStage == MANUAL_STOP_SPRINT) {
            if (this.isChestInRangeAndUnopened(this.manualTargetChest)) {
                this.manualStage = MANUAL_OPEN_CHEST;
            } else {
                this.abortManualToRestore();
            }
            return;
        }
        if (!this.manualReadyToOpen) {
            return;
        }
        TileEntityChest chest = this.manualTargetChest;
        this.manualReadyToOpen = false;
        this.manualTargetChest = null;
        this.targetChest = null;
        this.isRotating = false;
        this.manualStage = this.manualWasSprinting ? MANUAL_RESTORE_SPRINT : MANUAL_IDLE;

        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        if (mc.currentScreen instanceof GuiContainer || mc.currentScreen instanceof GuiInventory) {
            return;
        }
        if (this.isKillAuraTargeting()) {
            return;
        }
        if (this.isChestInRangeAndUnopened(chest)) {
            this.openChest(chest);
        }
    }

    @EventTarget
    public void onMove(RightClickDelayEvent event) {
        if (!this.isEnabled()) {
            return;
        }

        if (this.isKillAuraTargeting()) {
            return;
        }

        if (this.isRotating && this.targetChest != null) {
            if (this.moveFix.getValue() == 1 && MoveUtil.isForwardPressed()) {
                MoveUtil.fixStrafe(this.rotations[0]);
            }
        }
    }

    private TileEntityChest getClosestChest() {
        List<TileEntityChest> chests = mc.theWorld.loadedTileEntityList.stream()
                .filter(e -> e instanceof TileEntityChest)
                .map(e -> (TileEntityChest) e)
                .filter(e -> !this.openedChests.contains(e.getPos()))
                .filter(e -> mc.thePlayer.getDistanceSq(e.getPos()) <= this.range.getValue() * this.range.getValue())
                .filter(e -> this.throughWalls.getValue() || mc.thePlayer.canEntityBeSeen(
                        new EntityItem(mc.theWorld, e.getPos().getX(), e.getPos().getY(), e.getPos().getZ())))
                .sorted(Comparator.comparingDouble(e -> mc.thePlayer.getDistanceSq(e.getPos())))
                .collect(Collectors.toList());

        return chests.isEmpty() ? null : chests.get(0);
    }
}
