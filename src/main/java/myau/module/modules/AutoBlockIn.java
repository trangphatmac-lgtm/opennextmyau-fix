package myau.module.modules;

import myau.Myau;
import myau.event.EventTarget;
import myau.event.events.LoadWorldEvent;
import myau.event.events.PostUpdateEvent;
import myau.event.events.Render2DEvent;
import myau.event.events.RightClickDelayEvent;
import myau.event.events.UpdateEvent;
import myau.management.RotationState;
import myau.module.Module;
import myau.property.properties.BooleanProperty;
import myau.property.properties.FloatProperty;
import myau.util.MoveUtil;
import myau.util.PacketUtil;
import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.potion.Potion;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.util.Vec3i;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.input.Mouse;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;

public class AutoBlockIn extends Module {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final Random RANDOM = new Random();
    private static final int ROT_PRIORITY = 6;
    private static final int DEFAULT_JITTER_YAW = 3;

    public final FloatProperty delay = new FloatProperty("delay", 1.0f, 0.0f, 20.0f);
    public final BooleanProperty disableInCreative = new BooleanProperty("disable-in-creative", true);
    public final BooleanProperty disableObsidian = new BooleanProperty("disable-obsidian", true);
    public final BooleanProperty disableWhenComplete = new BooleanProperty("disable-when-complete", false);
    public final BooleanProperty onlyWhileMiddleClicking = new BooleanProperty("only-while-middle-clicking", true);
    public final BooleanProperty prioritizeStrongerBlocks = new BooleanProperty("prioritize-stronger-blocks", false);
    public final BooleanProperty showPercentage = new BooleanProperty("show-percentage", true);
    public final BooleanProperty silentAim = new BooleanProperty("silent-aim", true);
    public final BooleanProperty silentSwing = new BooleanProperty("silent-swing", false);
    public final BooleanProperty skipNearBed = new BooleanProperty("skip-near-bed", true);

    private static final class Node {
        final BlockPos pos;
        final int score;
        final int cost;

        Node(BlockPos pos, int score, int cost) {
            this.pos = pos;
            this.score = score;
            this.cost = cost;
        }
    }

    private static final class AimPoint {
        final float yaw;
        final float pitch;
        final Vec3 point;

        AimPoint(float yaw, float pitch, Vec3 point) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.point = point;
        }
    }

    private enum Axis {
        X, Y, Z
    }

    public static boolean active;
    public static String percentText;
    private static int percentColor;
    private static float percentHalfWidth;
    private static float enclosed;
    private static long startedAt, stoppedAt;
    private static boolean middleHeld;
    private static boolean waitRelease;
    private static int previousSlot = -1, blockSlot = -1;
    private static BlockPos against;
    private static EnumFacing face;
    private static BlockPos targetPos;
    private static BlockPos aimedAgainst;
    private static EnumFacing aimedFace;
    private static List<BlockPos> path;
    private static final Deque<BlockPos> retry = new ArrayDeque<BlockPos>();
    private static final Set<BlockPos> retrySet = new HashSet<BlockPos>();
    private static final Set<BlockPos> failed = new HashSet<BlockPos>();
    private static EnumFacing[] facings;
    private static EnumFacing startFacing;
    private static final EnumFacing[] ORDER = {EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST, EnumFacing.UP, EnumFacing.DOWN};
    private static final EnumFacing[] ORDER_UP = {EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST, EnumFacing.DOWN};
    private static final BlockPos.MutableBlockPos MUTABLE = new BlockPos.MutableBlockPos();
    private static final BlockPos.MutableBlockPos SCRATCH = new BlockPos.MutableBlockPos();
    private static float aimYaw, aimPitch;
    private static Float fromYaw, fromPitch;
    private static Float lastYaw, lastPitch;
    private static Float refYaw;
    private static int steps, step;
    private static boolean roundUp = true;

    public AutoBlockIn() {
        super("AutoBlockIn", false, 0);
        MinecraftForge.EVENT_BUS.register(new ForgeMouseHandler());
    }

    public class ForgeMouseHandler {
        @SubscribeEvent
        public void onMouse(MouseEvent e) {
            if (AutoBlockIn.this.isEnabled() && e.buttonstate && e.button != 0 && active) {
                e.setCanceled(true);
            }
        }
    }

    private static float clamp01(float f) {
        return f < 0.0f ? 0.0f : Math.min(f, 1.0f);
    }

    private boolean isScaffoldActive() {
        if (Myau.moduleManager == null) {
            return false;
        }
        Module scaffold = Myau.moduleManager.modules.get(Scaffold.class);
        if (scaffold != null && scaffold.isEnabled()) {
            return true;
        }
        Module sca = Myau.moduleManager.modules.get(SCA.class);
        return sca != null && sca.isEnabled();
    }

    @EventTarget(priority = 50)
    public void onUpdate(UpdateEvent event) {
        if (!this.isEnabled()) {
            return;
        }
        float[] rotations = computeRotations(event.getLastYaw(), event.getLastPitch());
        if (rotations != null) {
            if (!this.silentAim.getValue()) {
                mc.thePlayer.rotationYaw = rotations[0];
                mc.thePlayer.rotationPitch = rotations[1];
            }
            event.setRotation(rotations[0], rotations[1], ROT_PRIORITY);
            event.setMoveYaw(rotations[0], ROT_PRIORITY);
        }
    }

    @EventTarget
    public void onMove(RightClickDelayEvent event) {
        if (this.isEnabled()
                && this.silentAim.getValue()
                && RotationState.isRotated()
                && RotationState.getPriority() == ROT_PRIORITY
                && MoveUtil.isForwardPressed()) {
            MoveUtil.fixStrafe(RotationState.getMoveYaw());
        }
    }

    @EventTarget
    public void onPostUpdate(PostUpdateEvent event) {
        if (!this.isEnabled() || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        if (lastYaw != null && lastPitch != null && !this.silentAim.getValue()) {
            mc.thePlayer.rotationYaw = lastYaw;
            mc.thePlayer.rotationPitch = lastPitch;
        }
        if (active) {
            int x = MathHelper.floor_double(mc.thePlayer.posX);
            int y = MathHelper.floor_double(mc.thePlayer.posY);
            int z = MathHelper.floor_double(mc.thePlayer.posZ);
            enclosed = enclosure(x, y, z);
            int percent = Math.round(enclosed * 100.0f);
            percentText = percent + "%";
            percentColor = percent != 100 ? -1 : Color.green.getRGB();
            percentHalfWidth = (float) mc.fontRendererObj.getStringWidth(percentText) / 2.0f - 2.0f;
            if (percent == 100 && this.disableWhenComplete.getValue()) {
                if (!this.onlyWhileMiddleClicking.getValue()) {
                    this.setEnabled(false);
                } else {
                    stop();
                    waitRelease = true;
                }
            }
        }
    }

    @EventTarget
    public void onRender2D(Render2DEvent event) {
        if (!this.showPercentage.getValue() || percentText == null) {
            return;
        }
        if (!canRender()) {
            return;
        }
        long now = System.currentTimeMillis();
        int a;
        long age;
        if (!active) {
            age = now - stoppedAt;
            if (age >= 125L) {
                a = 0;
                percentText = null;
            } else {
                a = (int) ((float) 240 - (float) age / (float) 125L * (float) 240);
            }
        } else {
            age = now - startedAt;
            if (age >= 125L) {
                a = 240;
            } else {
                a = (int) ((float) age / (float) 125L * (float) 240);
            }
        }
        if (a > 0) {
            ScaledResolution sr = new ScaledResolution(mc);
            float x = (float) sr.getScaledWidth() / 2.0f - percentHalfWidth;
            float y = (float) sr.getScaledHeight() / 2.0f + 11.0f;
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            mc.fontRendererObj.drawString(percentText, x, y, withAlpha(percentColor, clampAlpha(a)), true);
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.disableBlend();
        }
    }

    @EventTarget
    public void onLoadWorld(LoadWorldEvent event) {
        reset();
        waitRelease = false;
        percentText = null;
    }

    @Override
    public void onDisabled() {
        reset();
        waitRelease = false;
    }

    private float[] computeRotations(float yaw, float pitch) {
        if (mc.thePlayer == null || mc.theWorld == null
                || !mc.inGameHasFocus
                || !mc.thePlayer.capabilities.allowEdit
                || mc.currentScreen != null
                || (Myau.packetStateTracker != null && (Myau.packetStateTracker.attacked || Myau.packetStateTracker.digging))
                || isScaffoldActive()
                || (this.disableInCreative.getValue() && mc.thePlayer.capabilities.isCreativeMode)) {
            if (middleHeld) {
                stop();
            } else if (active) {
                reset();
            }
            return null;
        }
        if (this.onlyWhileMiddleClicking.getValue() && waitRelease) {
            if (Mouse.isButtonDown(2)) {
                return null;
            }
            waitRelease = false;
        }
        boolean run = !this.onlyWhileMiddleClicking.getValue() || Mouse.isButtonDown(2);
        if (!run && middleHeld) {
            stop();
        }
        middleHeld = run;
        if (!run) {
            return null;
        }
        if (!active) {
            blockSlot = findSlot();
            if (blockSlot == -1) {
                return null;
            }
            previousSlot = mc.thePlayer.inventory.currentItem;
            AutoTool autoTool = Myau.moduleManager != null
                    ? (AutoTool) Myau.moduleManager.modules.get(AutoTool.class)
                    : null;
            if (autoTool != null && autoTool.getPrevSlot() != -1) {
                previousSlot = autoTool.getPrevSlot();
            }
            mc.thePlayer.inventory.currentItem = blockSlot;
            active = true;
            startedAt = System.currentTimeMillis();
            resetSteps();
            resetAim();
            captureFacings();
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindAttack.getKeyCode(), false);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
        }
        ItemStack itemStack = mc.thePlayer.inventory.getStackInSlot(mc.thePlayer.inventory.currentItem);
        if (active && !usable(itemStack)) {
            int n = findSlot();
            if (n == -1) {
                stop();
                return null;
            }
            blockSlot = n;
            mc.thePlayer.inventory.currentItem = blockSlot;
            itemStack = mc.thePlayer.inventory.getStackInSlot(blockSlot);
        }
        failed.clear();
        AimPoint last = null;
        for (int i = 0; i < 5; ++i) {
            if (!(hasTarget() || findTarget() || retryTarget())) {
                clearTarget();
                break;
            }
            AimPoint aim = aimAtFace(against, face);
            if (aim == null) {
                markFailed();
                clearTarget();
                continue;
            }
            if (!canPlace(aim, itemStack)) {
                markFailed();
                clearTarget();
                continue;
            }
            aimAt(aim);
            if (steps > 0 && step < steps) {
                float t = clamp01(((float) step + 1.0f) / (float) steps);
                float startYaw = fromYaw != null ? fromYaw : (lastYaw != null ? unwrap(lastYaw, refYaw != null ? refYaw : mc.thePlayer.rotationYaw) : mc.thePlayer.rotationYaw);
                float startPitch = fromPitch != null ? fromPitch : (lastPitch != null ? lastPitch : mc.thePlayer.rotationPitch);
                float y = lerp(startYaw, aimYaw, t);
                float p = lerp(startPitch, aimPitch, t);
                ++step;
                return finish(y, p, yaw, pitch);
            }
            double reach = mc.playerController.getBlockReachDistance();
            float wrappedYaw = MathHelper.wrapAngleTo180_float(aimYaw);
            float aimP = aimPitch;
            MovingObjectPosition hit = rayTraceBlock(against, face, reach, wrappedYaw, aimP);
            if (hit != null && mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, itemStack, against, face, aim.point)) {
                swing(this.silentSwing.getValue(), true);
                if (path != null && !path.isEmpty() && path.get(0).equals(targetPos)) {
                    path.remove(0);
                }
                clearTarget();
                resetSteps();
                float y = lastYaw != null ? lastYaw : wrappedYaw;
                if (refYaw == null) {
                    refYaw = y;
                }
                float u = unwrap(y, refYaw);
                setFrom(u, lastPitch != null ? lastPitch : aimP);
                return finish(aimYaw, aimPitch, yaw, pitch);
            }
            last = aim;
            markFailed();
            clearTarget();
        }
        if (fromYaw != null || lastYaw != null) {
            int n = (int) (double) this.delay.getValue();
            if (n > 0 && step < n) {
                float t = clamp01(((float) step + 1.0f) / (float) n);
                float startYaw = fromYaw != null ? fromYaw : (lastYaw != null ? unwrap(lastYaw, refYaw != null ? refYaw : mc.thePlayer.rotationYaw) : mc.thePlayer.rotationYaw);
                float startPitch = fromPitch != null ? fromPitch : (lastPitch != null ? lastPitch : mc.thePlayer.rotationPitch);
                float y = lerp(startYaw, aimYaw, t);
                float p = lerp(startPitch, aimPitch, t);
                ++step;
                return finish(y, p, yaw, pitch);
            }
            return finish(aimYaw, aimPitch, yaw, pitch);
        }
        return last == null ? null : finish(last.yaw, last.pitch, yaw, pitch);
    }

    private static void aimAt(AimPoint aim) {
        boolean changed = aimedAgainst == null || !aimedAgainst.equals(against) || aimedFace != face;
        float dYaw = Math.abs(wrap(aim.yaw - aimYaw));
        float dPitch = Math.abs(aim.pitch - aimPitch);
        boolean moved = dYaw > 1.0f || dPitch > 1.0f;
        if (!changed && !moved && fromYaw != null) {
            float ref = refYaw != null ? refYaw : mc.thePlayer.rotationYaw;
            aimYaw = unwrap(aim.yaw, ref);
            aimPitch = aim.pitch;
        } else {
            float y = lastYaw != null ? lastYaw : mc.thePlayer.rotationYaw;
            float p = lastPitch != null ? lastPitch : mc.thePlayer.rotationPitch;
            if (refYaw == null) {
                refYaw = y;
            }
            float u = unwrap(y, refYaw);
            float target = unwrap(aim.yaw, refYaw);
            setFrom(u, p);
            aimYaw = target;
            aimPitch = aim.pitch;
            aimedAgainst = against;
            aimedFace = face;
        }
    }

    private static boolean ownVertical(BlockPos pos, EnumFacing facing) {
        BlockPos own = playerPos();
        return pos.equals(own) && (facing == EnumFacing.UP || facing == EnumFacing.DOWN);
    }

    private boolean retryTarget() {
        int n = retry.size();
        while (n-- > 0 && !retry.isEmpty()) {
            BlockPos pos = retry.pollFirst();
            if (pos == null) continue;
            if (skip(pos) || !isReplaceable(pos)) {
                retrySet.remove(pos);
                continue;
            }
            if (findSupport(pos)) {
                retrySet.remove(pos);
                return true;
            }
            retry.addLast(pos);
        }
        return false;
    }

    private boolean findTarget() {
        BlockPos own = playerPos();
        BlockPos roof = own.up(2);
        if (path != null && !path.isEmpty()) {
            while (!path.isEmpty() && (retrySet.contains(path.get(0)) || isPlayerBlock(path.get(0)))) {
                path.remove(0);
            }
            BlockPos next;
            if (!path.isEmpty() && !skip(next = path.get(0)) && findSupport(next)) {
                return true;
            }
        }
        if (isReplaceable(roof) && hasSupport(roof)) {
            if (!skip(roof) && findSupport(roof)) {
                return true;
            }
        }
        List<BlockPos> list;
        BlockPos next;
        if (isReplaceable(roof) && (list = findPath(roof, own, 8, -2, 6)) != null && !list.isEmpty()) {
            path = list;
            while (!path.isEmpty() && isPlayerBlock(path.get(0))) {
                path.remove(0);
            }
            if (!path.isEmpty() && !skip(next = path.get(0)) && findSupport(next)) {
                return true;
            }
        }
        for (EnumFacing facing : facings()) {
            BlockPos below = own.down().offset(facing);
            BlockPos feet = own.offset(facing);
            BlockPos head = feet.up();
            check:
            {
                if (isReplaceable(below)) {
                    if (hasSupport(below)) {
                        if (!skip(below)) {
                            if (!findSupportUp(below)) {
                                break check;
                            }
                            return true;
                        }
                    } else {
                        list = findPath(below, own, Math.max(3, 8 / 2), -6, 0);
                        if (list != null && !list.isEmpty()) {
                            path = list;
                            while (!path.isEmpty() && isPlayerBlock(path.get(0))) {
                                path.remove(0);
                            }
                            if (!path.isEmpty() && !skip(next = path.get(0)) && findSupport(next)) {
                                return true;
                            }
                        }
                    }
                }
            }
            if (isReplaceable(feet)) {
                if (!skip(feet) && findSupportBeside(feet, own, facing)) {
                    return true;
                }
                if (!hasSupport(feet)) {
                    list = findPath(feet, own, Math.max(2, 8 / 2), -3, 1);
                    if (list != null && !list.isEmpty()) {
                        path = list;
                        while (!path.isEmpty() && isPlayerBlock(path.get(0))) {
                            path.remove(0);
                        }
                        if (!path.isEmpty() && !skip(next = path.get(0)) && findSupport(next)) {
                            return true;
                        }
                    }
                } else if (!skip(feet) && findSupport(feet, ORDER)) {
                    return true;
                }
            }
            if (!isReplaceable(head)) continue;
            if (hasSupport(head)) {
                if (skip(head) || !findSupport(head, ORDER)) continue;
                return true;
            }
            list = findPath(head, own, Math.max(2, 8 / 2), -2, 2);
            if (list == null || list.isEmpty()) continue;
            path = list;
            while (!path.isEmpty() && isPlayerBlock(path.get(0))) {
                path.remove(0);
            }
            if (path.isEmpty() || skip(next = path.get(0)) || !findSupport(next)) continue;
            return true;
        }
        return isReplaceable(roof) && hasSupport(roof) && !skip(roof) && findSupport(roof);
    }

    private static int score(Node n) {
        return n.score;
    }

    private static void captureFacings() {
        EnumFacing f = startFacing = mc.thePlayer.getHorizontalFacing();
        facings = new EnumFacing[]{f, f.rotateY(), f.getOpposite(), f.rotateYCCW()};
    }

    private int findSlot() {
        int slot = -1;
        int most = 0;
        float best = -1.0f;
        for (int i = 0; i < 9; ++i) {
            ItemStack itemStack = mc.thePlayer.inventory.getStackInSlot(i);
            if (!usable(itemStack)) continue;
            Block block = blockOf(itemStack);
            int size = itemStack.stackSize;
            if (this.prioritizeStrongerBlocks.getValue()) {
                float f = breakTicks(block, null, true);
                if (f < 0.0f) continue;
                if (!(f > best || f == best && size > most)) continue;
                best = f;
                most = size;
                slot = i;
                continue;
            }
            if (size <= most) continue;
            most = size;
            slot = i;
        }
        return slot;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private boolean usable(ItemStack itemStack) {
        if (!isBlockItem(itemStack)) {
            return false;
        }
        Block block = blockOf(itemStack);
        if (!isPlaceable(block)) {
            return false;
        }
        if (block == Blocks.pumpkin || this.disableObsidian.getValue() && block == Blocks.obsidian) {
            return false;
        }
        return itemStack.stackSize > 0;
    }

    private static boolean findSupportBeside(BlockPos pos, BlockPos own, EnumFacing facing) {
        if (isPlayerBlock(pos)) {
            return false;
        }
        if (pos.getY() == own.getY()) {
            if (!ownVertical(own, facing) && isSupport(getBlock(own))) {
                against = own;
                face = facing;
                targetPos = pos;
                return true;
            }
            BlockPos below = pos.down();
            if (!ownVertical(below, EnumFacing.UP) && isSupport(getBlock(below))) {
                against = below;
                face = EnumFacing.UP;
                targetPos = pos;
                return true;
            }
        }
        return findSupport(pos, ORDER);
    }

    private boolean skip(BlockPos pos) {
        return failed.contains(pos) || isPlayerBlock(pos) || this.skipNearBed.getValue() && bedAdjacent(pos);
    }

    private static void stop() {
        if (mc.thePlayer != null && previousSlot >= 0 && previousSlot < 9) {
            mc.thePlayer.inventory.currentItem = previousSlot;
        }
        reset();
    }

    private static boolean canPlace(AimPoint aim, ItemStack itemStack) {
        if (!isBlockItem(itemStack)) {
            return false;
        }
        if (against == null || face == null || targetPos == null) {
            return false;
        }
        double reach = mc.playerController.getBlockReachDistance();
        MovingObjectPosition hit = rayTraceBlock(against, face, reach, aim.yaw, aim.pitch);
        return hit != null && canPlaceOnSide(hit, itemStack);
    }

    private static List<BlockPos> findPath(BlockPos pos, BlockPos own, int r, int minY, int maxY) {
        HashSet<BlockPos> solids = new HashSet<BlockPos>();
        HashSet<BlockPos> open = new HashSet<BlockPos>();
        scan(solids, open, retrySet, own, r, minY, maxY);
        if (open.isEmpty()) {
            return null;
        }
        for (EnumFacing f : EnumFacing.VALUES) {
            if (solids.contains(pos.offset(f.getOpposite()))) {
                return null;
            }
        }
        ArrayList<BlockPos> starts = new ArrayList<BlockPos>();
        touching(starts, solids, open, own);
        if (starts.isEmpty()) {
            return null;
        }
        HashSet<BlockPos> goals = new HashSet<BlockPos>();
        for (EnumFacing f : EnumFacing.VALUES) {
            BlockPos p = pos.offset(f.getOpposite());
            if (open.contains(p) && !retrySet.contains(p)) {
                goals.add(p);
            }
        }
        if (goals.isEmpty()) {
            return null;
        }
        int size = open.size();
        int limit = Math.min(8000, Math.max(500, size * 2));
        PriorityQueue<Node> queue = new PriorityQueue<Node>(Comparator.comparingInt(AutoBlockIn::score));
        HashMap<BlockPos, Integer> cost = new HashMap<BlockPos, Integer>(size);
        HashMap<BlockPos, BlockPos> parent = new HashMap<BlockPos, BlockPos>(size);
        for (BlockPos p : starts) {
            int h = nearestDistance(p, goals);
            cost.put(p, 0);
            queue.add(new Node(p, h, 0));
            parent.put(p, null);
        }
        HashSet<BlockPos> closed = new HashSet<BlockPos>();
        int visited = 0;
        BlockPos found = null;
        while (!queue.isEmpty()) {
            Node node = queue.poll();
            BlockPos p = node.pos;
            if (closed.contains(p)) continue;
            closed.add(p);
            if (goals.contains(p)) {
                found = p;
                break;
            }
            if (++visited > limit) {
                break;
            }
            int c = cost.get(p);
            for (EnumFacing f : EnumFacing.VALUES) {
                BlockPos n = p.offset(f);
                if (!open.contains(n) || closed.contains(n)) continue;
                int stepCost = 1 + (p.getY() != n.getY() ? 1 : 0);
                int nc = c + stepCost;
                Integer old = cost.get(n);
                if (old == null || nc < old) {
                    cost.put(n, nc);
                    parent.put(n, p);
                    int h = nearestDistance(n, goals);
                    queue.add(new Node(n, nc + h, nc));
                }
            }
        }
        if (found == null) {
            return null;
        }
        ArrayList<BlockPos> route = new ArrayList<BlockPos>();
        for (BlockPos p = found; p != null; p = parent.get(p)) {
            route.add(p);
        }
        Collections.reverse(route);
        ArrayList<BlockPos> out = new ArrayList<BlockPos>();
        for (BlockPos p : route) {
            if (!isSupport(getBlock(p)) && !isPlayerBlock(p)) {
                out.add(p);
            }
        }
        return out;
    }

    private static void markFailed() {
        if (targetPos != null) {
            failed.add(targetPos);
            if (path != null && !path.isEmpty() && targetPos.equals(path.get(0))) {
                if (!retrySet.contains(targetPos)) {
                    addRetry(targetPos);
                }
                path = null;
            }
            if (!retrySet.contains(targetPos)) {
                if (!isPlayerBlock(targetPos)) {
                    addRetry(targetPos);
                }
            }
        }
    }

    private static void addRetry(BlockPos pos) {
        if (retry.size() >= 3) {
            BlockPos old = retry.pollFirst();
            if (old != null) {
                retrySet.remove(old);
            }
        }
        retry.addLast(pos);
        retrySet.add(pos);
    }

    private static void resetAim() {
        fromYaw = null;
        fromPitch = null;
        aimYaw = 0.0f;
        aimPitch = 0.0f;
        aimedAgainst = null;
        aimedFace = null;
    }

    private static boolean hasTarget() {
        return against != null && face != null && targetPos != null && !isPlayerBlock(targetPos) && isReplaceable(targetPos);
    }

    private static float wrap(float f) {
        f %= 360.0f;
        if (f >= 180.0f) {
            f -= 360.0f;
        }
        if (f < -180.0f) {
            f += 360.0f;
        }
        return f;
    }

    private static void reset() {
        if (active) {
            active = false;
            stoppedAt = System.currentTimeMillis();
        }
        middleHeld = false;
        roundUp = true;
        previousSlot = -1;
        blockSlot = -1;
        path = null;
        retry.clear();
        retrySet.clear();
        failed.clear();
        step = 0;
        resetAim();
        lastPitch = null;
        lastYaw = null;
        refYaw = null;
        clearTarget();
        startFacing = null;
        facings = null;
    }

    private static void setFrom(float yaw, float pitch) {
        fromYaw = yaw;
        fromPitch = pitch;
    }

    private static float[] finish(float yaw, float pitch, float prevYaw, float prevPitch) {
        float[] rot = fixSensitivity(yaw, pitch, prevYaw, prevPitch);
        lastYaw = rot[0];
        lastPitch = rot[1];
        if (refYaw == null) {
            refYaw = lastYaw;
        }
        refYaw = unwrap(lastYaw, refYaw);
        return new float[]{lastYaw, lastPitch};
    }

    private static void clearTarget() {
        against = null;
        face = null;
        targetPos = null;
    }

    private void resetSteps() {
        double d = this.delay.getValue();
        if (d % 1.0 == 0.5) {
            d = Math.floor(d);
            if (roundUp) {
                ++d;
            }
            roundUp = !roundUp;
        }
        steps = (int) d;
        step = 0;
    }

    private static boolean findSupportUp(BlockPos pos) {
        if (isPlayerBlock(pos)) {
            return false;
        }
        return findSupport(pos, ORDER_UP);
    }

    private static float enclosure(int x, int y, int z) {
        int n = 0;
        if (solid(x, y + 2, z)) ++n;
        if (solid(x + 1, y, z)) ++n;
        if (solid(x - 1, y, z)) ++n;
        if (solid(x, y, z + 1)) ++n;
        if (solid(x, y, z - 1)) ++n;
        if (solid(x + 1, y + 1, z)) ++n;
        if (solid(x - 1, y + 1, z)) ++n;
        if (solid(x, y + 1, z + 1)) ++n;
        if (solid(x, y + 1, z - 1)) ++n;
        return (float) n / 9.0f;
    }

    private static EnumFacing[] facings() {
        return facings != null ? facings : new EnumFacing[]{EnumFacing.EAST, EnumFacing.WEST, EnumFacing.NORTH, EnumFacing.SOUTH};
    }

    private static float unwrap(float yaw, float ref) {
        float d = wrap(yaw - ref);
        return ref + d;
    }

    private static boolean solid(int x, int y, int z) {
        MUTABLE.set(x, y, z);
        return isSupport(getBlock(MUTABLE));
    }

    private static boolean findSupport(BlockPos pos) {
        BlockPos own = playerPos();
        if (!pos.equals(own.north()) && !pos.equals(own.south())) {
            BlockPos below = own.down();
            return !pos.equals(below.east()) && !pos.equals(below.west()) && !pos.equals(below.north()) && !pos.equals(below.south())
                    ? findSupport(pos, ORDER) : findSupportUp(pos);
        }
        return false;
    }

    private static boolean findSupport(BlockPos pos, EnumFacing[] order) {
        if (isPlayerBlock(pos)) {
            return false;
        }
        for (EnumFacing f : order) {
            BlockPos n = pos.offset(f.getOpposite());
            if (ownVertical(n, f)) continue;
            Block block = getBlock(n);
            if (isSupport(block)) {
                against = n;
                face = f;
                targetPos = pos;
                return true;
            }
        }
        return false;
    }

    // ==================== OpenB4 BlockUtils / RotationUtils / PlayerUtils / RenderUtils helpers ====================

    private static IBlockState getState(BlockPos pos) {
        return mc.theWorld.getBlockState(pos);
    }

    private static Block getBlock(BlockPos pos) {
        return getState(pos).getBlock();
    }

    private static BlockPos playerPos() {
        return new BlockPos(
                MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posY),
                MathHelper.floor_double(mc.thePlayer.posZ)
        );
    }

    private static boolean isPlayerBlock(BlockPos pos) {
        BlockPos p = playerPos();
        return pos.equals(p) || pos.equals(p.up());
    }

    private static boolean isReplaceable(BlockPos pos) {
        Block block = getBlock(pos);
        return block == Blocks.air || block == Blocks.fire || block instanceof BlockLiquid || block.getMaterial().isReplaceable();
    }

    private static boolean isPassable(BlockPos pos) {
        if (isReplaceable(pos)) {
            return true;
        }
        Block block = getBlock(pos);
        if (!block.isFullBlock()) {
            return block instanceof BlockSlab || block == Blocks.snow_layer;
        }
        return false;
    }

    private static boolean isContainer(Block block) {
        return block instanceof BlockContainer || block == Blocks.crafting_table || block == Blocks.anvil;
    }

    private static boolean isInteractable(Block block) {
        if (isContainer(block) || block == Blocks.bed || block == Blocks.lever) {
            return true;
        }
        if (block instanceof BlockTrapDoor || block instanceof BlockFence || block instanceof BlockFenceGate) {
            return true;
        }
        if (!(block instanceof BlockDoor)) {
            return false;
        }
        return block != Blocks.iron_door;
    }

    private static boolean isSupport(Block block) {
        if (block == null || block == Blocks.air) {
            return false;
        }
        if (block instanceof BlockLiquid) {
            return false;
        }
        if (block.getMaterial().isReplaceable()) {
            return false;
        }
        return !isInteractable(block);
    }

    private static boolean isBlockItem(ItemStack itemStack) {
        return itemStack != null && itemStack.getItem() instanceof ItemBlock;
    }

    private static Block blockOf(ItemStack itemStack) {
        return isBlockItem(itemStack) ? ((ItemBlock) itemStack.getItem()).getBlock() : null;
    }

    private static boolean isPlaceable(Block block) {
        return block == Blocks.glass
                || block.isFullBlock()
                && block != Blocks.gravel
                && block != Blocks.sand
                && block != Blocks.soul_sand
                && block != Blocks.tnt
                && block != Blocks.crafting_table
                && block != Blocks.furnace
                && block != Blocks.dispenser
                && block != Blocks.dropper
                && block != Blocks.noteblock
                && block != Blocks.command_block;
    }

    private static boolean canPlaceOnSide(MovingObjectPosition hit, ItemStack itemStack) {
        return ((ItemBlock) itemStack.getItem()).canPlaceBlockOnSide(mc.theWorld, hit.getBlockPos(), hit.sideHit, mc.thePlayer, itemStack);
    }

    private static float digSpeed(ItemStack stack, Block block, boolean ignoreSlowdowns) {
        int n;
        float f = stack == null ? 1.0f : stack.getItem().getStrVsBlock(stack, block);
        if (f > 1.0f && (n = EnchantmentHelper.getEnchantmentLevel(Enchantment.efficiency.effectId, stack)) > 0) {
            f += (float) (n * n + 1);
        }
        if (mc.thePlayer.isPotionActive(Potion.digSpeed)) {
            f *= 1.0f + (float) (mc.thePlayer.getActivePotionEffect(Potion.digSpeed).getAmplifier() + 1) * 0.2f;
        }
        if (!ignoreSlowdowns) {
            if (mc.thePlayer.isPotionActive(Potion.digSlowdown)) {
                float f3;
                switch (mc.thePlayer.getActivePotionEffect(Potion.digSlowdown).getAmplifier()) {
                    case 0:
                        f3 = 0.3f;
                        break;
                    case 1:
                        f3 = 0.09f;
                        break;
                    case 2:
                        f3 = 0.0027f;
                        break;
                    default:
                        f3 = 8.1E-4f;
                }
                f *= f3;
            }
            if (mc.thePlayer.isInsideOfMaterial(Material.water) && !EnchantmentHelper.getAquaAffinityModifier(mc.thePlayer)) {
                f /= 5.0f;
            }
            if (!mc.thePlayer.onGround) {
                f /= 5.0f;
            }
        }
        return f;
    }

    private static float breakSpeed(Block block, ItemStack stack, boolean ignoreSlowdowns) {
        if (block == null) {
            return 0.0f;
        }
        float hardness = block.getBlockHardness(mc.theWorld, mc.thePlayer.getPosition());
        if (hardness < 0.0f) {
            return 0.0f;
        }
        boolean harvest = block.getMaterial().isToolNotRequired() || stack != null && stack.canHarvestBlock(block);
        if (harvest) {
            return digSpeed(stack, block, ignoreSlowdowns) / hardness / 30.0f;
        }
        return digSpeed(stack, block, ignoreSlowdowns) / hardness / 100.0f;
    }

    private static float breakTicks(Block block, ItemStack itemStack, boolean ignoreSlowdowns) {
        float f = breakSpeed(block, itemStack, ignoreSlowdowns);
        if (f <= 0.0f) {
            return 0.0f;
        }
        return 1.0f / f;
    }

    private static boolean hasSupport(BlockPos pos) {
        for (EnumFacing facing : EnumFacing.VALUES) {
            if (!isSupport(getBlock(pos.offset(facing.getOpposite())))) continue;
            return true;
        }
        return false;
    }

    private static boolean bedAdjacent(BlockPos pos) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        return getBlock(SCRATCH.set(x + 1, y, z)) == Blocks.bed
                || getBlock(SCRATCH.set(x - 1, y, z)) == Blocks.bed
                || getBlock(SCRATCH.set(x, y, z + 1)) == Blocks.bed
                || getBlock(SCRATCH.set(x, y, z - 1)) == Blocks.bed
                || getBlock(SCRATCH.set(x, y - 1, z)) == Blocks.bed;
    }

    private static boolean samePos(BlockPos a, BlockPos b) {
        return a == b || a.getX() == b.getX() && a.getY() == b.getY() && a.getZ() == b.getZ();
    }

    private static int horizontalDistance(BlockPos a, BlockPos b) {
        return Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ()));
    }

    private static void scan(Set<BlockPos> solids, Set<BlockPos> open, Set<BlockPos> exclude, BlockPos center, int r, int minY, int maxY) {
        int x = center.getX();
        int y = center.getY();
        int z = center.getZ();
        for (int i = -r; i <= r; ++i) {
            int ai = Math.abs(i);
            for (int j = -r; j <= r; ++j) {
                if (Math.max(ai, Math.abs(j)) > r) continue;
                for (int k = minY - 1; k <= maxY + 1; ++k) {
                    BlockPos p;
                    SCRATCH.set(x + i, y + k, z + j);
                    if (isPlayerBlock(SCRATCH)) continue;
                    if (isSupport(getBlock(SCRATCH))) {
                        solids.add(new BlockPos((Vec3i) SCRATCH));
                        continue;
                    }
                    if (k < minY || k > maxY || !isPassable(SCRATCH) || exclude.contains(p = new BlockPos((Vec3i) SCRATCH))) continue;
                    open.add(p);
                }
            }
        }
    }

    private static void touching(List<BlockPos> out, Set<BlockPos> solids, Set<BlockPos> candidates, BlockPos center) {
        block0:
        for (BlockPos p : candidates) {
            if (horizontalDistance(p, center) > 3) continue;
            for (EnumFacing facing : EnumFacing.VALUES) {
                if (!solids.contains(p.offset(facing))) continue;
                out.add(p);
                continue block0;
            }
        }
    }

    private static int nearestDistance(BlockPos pos, Set<BlockPos> set) {
        int n = Integer.MAX_VALUE;
        for (BlockPos p : set) {
            int dx = Math.abs(pos.getX() - p.getX());
            int dz = Math.abs(pos.getZ() - p.getZ());
            int dy = Math.abs(pos.getY() - p.getY());
            int d = Math.max(dx, dz) + dy * 2;
            if (d >= n) continue;
            n = d;
        }
        return n == Integer.MAX_VALUE ? 0 : n;
    }

    private static Vec3 getVectorForRotation(float yaw, float pitch) {
        float f3 = MathHelper.cos((yaw *= -((float) Math.PI / 180)) - (float) Math.PI);
        float f4 = MathHelper.sin(yaw - (float) Math.PI);
        float f5 = -MathHelper.cos(pitch *= -((float) Math.PI / 180));
        float f6 = MathHelper.sin(pitch);
        return new Vec3(f4 * f5, f6, f3 * f5);
    }

    private static MovingObjectPosition rayTraceBlocks(double range, float yaw, float pitch) {
        Vec3 from = new Vec3(mc.thePlayer.posX, mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight(), mc.thePlayer.posZ);
        Vec3 dir = getVectorForRotation(yaw, pitch);
        Vec3 to = from.addVector(dir.xCoord * range, dir.yCoord * range, dir.zCoord * range);
        return mc.theWorld.rayTraceBlocks(from, to, false, false, false);
    }

    private static MovingObjectPosition rayTraceBlock(BlockPos pos, EnumFacing facing, double range, float yaw, float pitch) {
        MovingObjectPosition hit = rayTraceBlocks(range, yaw, pitch);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return null;
        }
        if (!samePos(hit.getBlockPos(), pos) || facing != null && hit.sideHit != facing) {
            return null;
        }
        return hit;
    }

    private static float[] currentRotation() {
        if (RotationState.isRotated(1) && lastYaw != null && lastPitch != null) {
            return new float[]{lastYaw, lastPitch};
        }
        return new float[]{mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch};
    }

    private static float[] fromDelta(double dx, double dy, double dz) {
        double d4 = Math.sqrt(dx * dx + dz * dz);
        float f = (float) (Math.atan2(dz, dx) * (double) 57.29578f) - 90.0f;
        float f2 = (float) (-(Math.atan2(dy, d4) * (double) 57.29578f));
        float[] current = currentRotation();
        f = current[0] + MathHelper.wrapAngleTo180_float(f - current[0]);
        f2 = MathHelper.clamp_float(current[1] + MathHelper.wrapAngleTo180_float(f2 - current[1]), -90.0f, 90.0f);
        return new float[]{f, f2};
    }

    private static float[] toPosition(double x, double y, double z) {
        return fromDelta(x - mc.thePlayer.posX, y - (mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight()), z - mc.thePlayer.posZ);
    }

    private static AimPoint aimAtFace(BlockPos pos, EnumFacing facing) {
        double reach = mc.playerController.getBlockReachDistance();
        for (Vec3 p : facePoints(pos, facing)) {
            float[] r = toPosition(p.xCoord, p.yCoord, p.zCoord);
            if (rayTraceBlock(pos, facing, reach, r[0], r[1]) == null) continue;
            return new AimPoint(r[0], r[1], p);
        }
        return null;
    }

    private static List<Vec3> facePoints(BlockPos pos, EnumFacing facing) {
        Axis a;
        Axis b;
        ArrayList<Vec3> list = new ArrayList<Vec3>((2 * 2 + 1) * (2 * 2 + 1) + 8);
        double x = (double) pos.getX() + 0.5 + 0.5 * (double) facing.getFrontOffsetX();
        double y = (double) pos.getY() + 0.5 + 0.5 * (double) facing.getFrontOffsetY();
        double z = (double) pos.getZ() + 0.5 + 0.5 * (double) facing.getFrontOffsetZ();
        if (Math.abs(facing.getFrontOffsetY()) == 1) {
            a = Axis.X;
            b = Axis.Z;
        } else if (Math.abs(facing.getFrontOffsetZ()) == 1) {
            a = Axis.X;
            b = Axis.Y;
        } else {
            a = Axis.Z;
            b = Axis.Y;
        }
        double stepSize = 0.49 / (double) 2;
        list.add(jitter(x, y, z));
        for (int i = 1; i <= 2; ++i) {
            list.add(offset(x, y, z, a, (double) i * stepSize, b, 0.0));
            list.add(offset(x, y, z, a, (double) (-i) * stepSize, b, 0.0));
            list.add(offset(x, y, z, a, 0.0, b, (double) i * stepSize));
            list.add(offset(x, y, z, a, 0.0, b, (double) (-i) * stepSize));
            for (int j = -i; j <= i; ++j) {
                for (int k = -i; k <= i; ++k) {
                    int ak;
                    int aj = Math.abs(j);
                    if (Math.max(aj, ak = Math.abs(k)) != i || j == 0 && ak == i || k == 0 && aj == i) continue;
                    list.add(offset(x, y, z, a, (double) j * stepSize, b, (double) k * stepSize));
                }
            }
        }
        return list;
    }

    private static double randomBetween(double min, double max) {
        return min + (max - min) * Math.random();
    }

    private static int randomInt(int min, int max) {
        return RANDOM.nextInt(max - min + 1) + min;
    }

    private static Vec3 jitter(double x, double y, double z) {
        double d6 = 0.04;
        double d7 = 0.01;
        double lo;
        double hi;
        if (x % 1.0 != 0.0) {
            lo = Math.floor(x += randomBetween(-d6, d6));
            hi = Math.ceil(x);
            x = Math.max(lo + d7, Math.min(hi - d7, x));
        }
        if (y % 1.0 != 0.0) {
            lo = Math.floor(y += randomBetween(-d6, d6));
            hi = Math.ceil(y);
            y = Math.max(lo + d7, Math.min(hi - d7, y));
        }
        if (z % 1.0 != 0.0) {
            lo = Math.floor(z += randomBetween(-d6, d6));
            hi = Math.ceil(z);
            z = Math.max(lo + d7, Math.min(hi - d7, z));
        }
        return new Vec3(x, y, z);
    }

    private static Vec3 offset(double x, double y, double z, Axis a, double da, Axis b, double db) {
        if (a == Axis.X) {
            x += da;
        } else if (a == Axis.Y) {
            y += da;
        } else {
            z += da;
        }
        if (b == Axis.X) {
            x += db;
        } else if (b == Axis.Y) {
            y += db;
        } else {
            z += db;
        }
        return jitter(x, y, z);
    }

    private static float[] fixSensitivity(float yaw, float pitch, float prevYaw, float prevPitch) {
        float f5 = yaw - prevYaw;
        float f6 = Math.abs(f5);
        float f7 = pitch - prevPitch;
        float f8 = mc.gameSettings.mouseSensitivity * 0.6f + 0.2f;
        double d = (double) (f8 * f8 * f8) * 1.2;
        float f9 = (float) ((double) Math.round((double) f5 / d) * d);
        float f10 = (float) ((double) Math.round((double) f7 / d) * d);
        yaw = prevYaw + f9;
        pitch = prevPitch + f10;
        if ((double) f6 >= d && DEFAULT_JITTER_YAW > 0) {
            int n2 = randomInt(-DEFAULT_JITTER_YAW, DEFAULT_JITTER_YAW);
            yaw += (float) ((double) n2 * d);
        }
        return new float[]{yaw, MathHelper.clamp_float(pitch, -90.0f, 90.0f)};
    }

    private static void swing(boolean packetOnly, boolean resetEquip) {
        if (packetOnly) {
            PacketUtil.sendPacket(new C0APacketAnimation());
        } else {
            mc.thePlayer.swingItem();
            if (resetEquip) {
                mc.getItemRenderer().resetEquippedProgress();
            }
        }
    }

    private static boolean canRender() {
        return mc.thePlayer != null
                && mc.theWorld != null
                && !mc.gameSettings.showDebugInfo
                && (mc.currentScreen == null || mc.currentScreen instanceof GuiChat);
    }

    private static int withAlpha(int rgb, int alpha) {
        return rgb & 0xFFFFFF | alpha << 24;
    }

    private static int clampAlpha(int n) {
        if (n > 255) return 255;
        if (n < 4) return 4;
        return n;
    }
}
