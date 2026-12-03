package myau.module.modules.scaffold2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.util.Vec3i;
import net.minecraft.world.World;

public final class PlacementEngine {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private static final Set<Block> DISALLOWED_BLOCKS = new HashSet<>(Arrays.asList(
        Blocks.tnt, Blocks.web, Blocks.portal
    ));
    private static final Set<Block> UNFAVORABLE_BLOCKS = new HashSet<>(Arrays.asList(
        Blocks.crafting_table, Blocks.enchanting_table, Blocks.cauldron
    ));

    private PlacementEngine() {
    }

    public enum SwingMode {
        DO_NOT_HIDE,
        HIDE_BOTH,
        HIDE_CLIENT,
        HIDE_SERVER;

        public void swing() {
            if (mc.thePlayer == null) {
                return;
            }
            switch (this) {
                case DO_NOT_HIDE:
                    mc.thePlayer.swingItem();
                    break;
                case HIDE_BOTH:
                    break;
                case HIDE_CLIENT:
                    if (mc.getNetHandler() != null) {
                        mc.getNetHandler().addToSendQueue(new C0APacketAnimation());
                    }
                    break;
                case HIDE_SERVER:
                    swingClientOnly(mc.thePlayer);
                    break;
            }
        }
    }

    private static void swingClientOnly(EntityPlayerSP player) {
        int end = player.isPotionActive(Potion.digSpeed)
            ? 6 - (1 + player.getActivePotionEffect(Potion.digSpeed).getAmplifier())
            : (player.isPotionActive(Potion.digSlowdown)
                ? 6 + (1 + player.getActivePotionEffect(Potion.digSlowdown).getAmplifier()) * 2
                : 6);
        if (!player.isSwingInProgress || player.swingProgressInt >= end / 2 || player.swingProgressInt < 0) {
            player.swingProgressInt = -1;
            player.isSwingInProgress = true;
        }
    }

    public enum RotationMode {
        CENTER,
        RANDOM,
        STABILIZED,
        NEAREST_ROTATION,
        EDGE_POINT
    }

    public static Block getBlockFromStack(ItemStack stack) {
        if (stack != null) {
            Item item = stack.getItem();
            if (item instanceof ItemBlock) {
                return ((ItemBlock) item).getBlock();
            }
        }
        return null;
    }

    public static boolean isValidBlock(ItemStack stack) {
        if (stack == null) {
            return false;
        }
        Block block = getBlockFromStack(stack);
        if (block == null) {
            return false;
        }
        if (!block.getMaterial().isSolid() || !block.isFullCube()) {
            return false;
        }
        return !(block instanceof BlockFalling) && !DISALLOWED_BLOCKS.contains(block);
    }

    public static boolean isUnfavorableBlock(ItemStack stack) {
        Block block = getBlockFromStack(stack);
        if (block == null) {
            return true;
        }
        if (block.slipperiness > 0.6F) {
            return true;
        }
        if (block instanceof BlockContainer) {
            return true;
        }
        return !block.isFullCube() || UNFAVORABLE_BLOCKS.contains(block);
    }

    private static double hardnessPenalty(ItemStack stack, boolean acceptRange) {
        Block block = ((ItemBlock) stack.getItem()).getBlock();
        float hardness = block.getBlockHardness(mc.theWorld, BlockPos.ORIGIN);
        return acceptRange && hardness >= 0.8 && hardness <= 2.0 ? 0.0 : Math.abs(1.7 - hardness);
    }

    public static final Comparator<ItemStack> BLOCK_STACK_COMPARATOR = (a, b) -> {
        int c = Boolean.compare(!isUnfavorableBlock(a), !isUnfavorableBlock(b));
        if (c != 0) return c;
        Block ba = ((ItemBlock) a.getItem()).getBlock();
        Block bb = ((ItemBlock) b.getItem()).getBlock();
        c = Boolean.compare(ba.isNormalCube(), bb.isNormalCube());
        if (c != 0) return c;
        c = Boolean.compare(ba.isFullCube(), bb.isFullCube());
        if (c != 0) return c;
        c = Double.compare(ba.slipperiness, bb.slipperiness);
        if (c != 0) return c;
        c = Double.compare(hardnessPenalty(b, true), hardnessPenalty(a, true));
        if (c != 0) return c;
        c = Integer.compare(b.stackSize, a.stackSize);
        if (c != 0) return c;
        return Double.compare(hardnessPenalty(b, false), hardnessPenalty(a, false));
    };

    public static IBlockState getBlockState(BlockPos pos) {
        return mc.theWorld == null ? null : mc.theWorld.getBlockState(pos);
    }

    public static IBlockState getBlockStateOrAir(BlockPos pos) {
        IBlockState state = getBlockState(pos);
        return state != null ? state : Blocks.air.getDefaultState();
    }

    public static boolean isAir(BlockPos pos) {
        IBlockState state = getBlockState(pos);
        return state == null || state.getBlock().getMaterial() == Material.air;
    }

    public static boolean hasSolidTop(BlockPos pos) {
        return getBlockState(pos) != null && World.doesBlockHaveSolidTopSurface(mc.theWorld, pos);
    }

    public static boolean isReplaceable(IBlockState state, BlockPos pos) {
        return state.getBlock().isReplaceable(mc.theWorld, pos);
    }

    public static AxisAlignedBB getBlockBounds(IBlockState state, BlockPos pos) {
        Block block = state.getBlock();
        block.setBlockBoundsBasedOnState(mc.theWorld, pos);
        AxisAlignedBB bb = new AxisAlignedBB(
            block.getBlockBoundsMinX(),
            block.getBlockBoundsMinY(),
            block.getBlockBoundsMinZ(),
            block.getBlockBoundsMaxX(),
            block.getBlockBoundsMaxY(),
            block.getBlockBoundsMaxZ()
        );
        if (VecMath.getXSize(bb) <= 0.0 || VecMath.getYSize(bb) <= 0.0 || VecMath.getZSize(bb) <= 0.0) {
            return VecMath.FULL_BLOCK_AABB;
        }
        return bb;
    }

    public static AxisAlignedBB getBlockBounds(BlockPos pos) {
        IBlockState state = getBlockState(pos);
        if (state != null && state.getBlock().getMaterial() != Material.air) {
            return getBlockBounds(state, pos);
        }
        return VecMath.FULL_BLOCK_AABB;
    }

    public static double getReachDistance() {
        return mc.playerController.getBlockReachDistance();
    }

    public static MovingObjectPosition raycast(RotationSystem.Rotation rot) {
        return raycast(rot, getReachDistance(), false, false, 1.0F);
    }

    public static MovingObjectPosition raycast(RotationSystem.Rotation rot, double range) {
        return raycast(rot, range, false, false, 1.0F);
    }

    public static MovingObjectPosition raycast(
        RotationSystem.Rotation rot,
        double range,
        boolean ignoreBlockWithoutBoundingBox,
        boolean stopOnLiquid,
        float partialTicks
    ) {
        return raycastFrom(
            range,
            ignoreBlockWithoutBoundingBox,
            stopOnLiquid,
            mc.thePlayer.getPositionEyes(partialTicks),
            rot.toDirectionVec()
        );
    }

    public static MovingObjectPosition raycastFrom(
        double range,
        boolean ignoreBlockWithoutBoundingBox,
        boolean stopOnLiquid,
        Vec3 eyePos,
        Vec3 dir
    ) {
        Vec3 end = eyePos.addVector(dir.xCoord * range, dir.yCoord * range, dir.zCoord * range);
        return mc.theWorld.rayTraceBlocks(eyePos, end, stopOnLiquid, ignoreBlockWithoutBoundingBox, false);
    }

    public static boolean rightClickSimple(MovingObjectPosition hit, SilentHotbar hotbar) {
        int slot = hotbar.getServerSlot();
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
        int oldCount = stack == null ? 0 : stack.stackSize;
        if (!mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, stack, hit.getBlockPos(), hit.sideHit, hit.hitVec)) {
            return false;
        }
        if (stack != null && stack.stackSize == 0) {
            mc.thePlayer.inventory.mainInventory[slot] = null;
        } else if (stack != null && (stack.stackSize != oldCount || mc.playerController.isInCreativeMode())) {
            mc.entityRenderer.itemRenderer.resetEquippedProgress();
        }
        return true;
    }

    public static void rightClickWithSwing(
        MovingObjectPosition hit,
        SilentHotbar hotbar,
        BooleanSupplier onBlockPlaced,
        BooleanSupplier onItemUsed,
        SwingMode swingMode
    ) {
        int slot = hotbar.getServerSlot();
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
        int oldCount = stack == null ? 0 : stack.stackSize;
        if (mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, stack, hit.getBlockPos(), hit.sideHit, hit.hitVec)) {
            if (onBlockPlaced.getAsBoolean()) {
                swingMode.swing();
            }
            if (stack != null && stack.stackSize == 0) {
                mc.thePlayer.inventory.mainInventory[slot] = null;
            } else if (stack != null && (stack.stackSize != oldCount || mc.playerController.isInCreativeMode())) {
                mc.entityRenderer.itemRenderer.resetEquippedProgress();
            }
        } else if (stack != null && mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, stack)) {
            if (onItemUsed.getAsBoolean()) {
                swingMode.swing();
            }
            mc.entityRenderer.itemRenderer.resetEquippedProgress2();
        }
    }

    public static final class BlockPlacement {
        public final BlockPos interactedBlockPos;
        public final BlockPos placedBlock;
        public final EnumFacing direction;
        public final double minPlacementY;
        public final RotationSystem.Rotation rotation;
        public final Vec3 hitVec;

        public BlockPlacement(
            BlockPos interactedBlockPos,
            BlockPos placedBlock,
            EnumFacing direction,
            double minPlacementY,
            RotationSystem.Rotation rotation
        ) {
            this(interactedBlockPos, placedBlock, direction, minPlacementY, rotation, null);
        }

        public BlockPlacement(
            BlockPos interactedBlockPos,
            BlockPos placedBlock,
            EnumFacing direction,
            double minPlacementY,
            RotationSystem.Rotation rotation,
            Vec3 hitVec
        ) {
            this.interactedBlockPos = interactedBlockPos;
            this.placedBlock = placedBlock;
            this.direction = direction;
            this.minPlacementY = minPlacementY;
            this.rotation = rotation;
            this.hitVec = hitVec;
        }

        public boolean matchesHit(MovingObjectPosition hit) {
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                return false;
            }
            if (!hit.getBlockPos().equals(this.interactedBlockPos)) {
                return false;
            }
            return hit.sideHit == this.direction && !(hit.hitVec.yCoord < this.minPlacementY);
        }

        public boolean matchesHitIgnoringMinY(MovingObjectPosition hit) {
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                return false;
            }
            return hit.getBlockPos().equals(this.interactedBlockPos) && hit.sideHit == this.direction;
        }

        public Vec3 getFaceHitVec() {
            if (this.hitVec != null) {
                return this.hitVec;
            }
            return VecMath.add(
                VecMath.atCenterOf(this.interactedBlockPos),
                this.direction.getFrontOffsetX() * 0.5,
                this.direction.getFrontOffsetY() * 0.5,
                this.direction.getFrontOffsetZ() * 0.5
            );
        }

        public MovingObjectPosition toFaceHit() {
            return new MovingObjectPosition(this.getFaceHitVec(), this.direction, this.interactedBlockPos);
        }

        public MovingObjectPosition toFallbackHit() {
            return new MovingObjectPosition(VecMath.atCenterOf(this.interactedBlockPos), this.direction, this.interactedBlockPos);
        }
    }

    public static final class EyePosition {
        public final Vec3 feetPos;
        public final boolean sneaking;

        public EyePosition(Vec3 feetPos, boolean sneaking) {
            this.feetPos = feetPos;
            this.sneaking = sneaking;
        }

        public static float eyeHeight(boolean sneaking) {
            return sneaking ? 1.54F : 1.62F;
        }

        public Vec3 getEyePos() {
            return VecMath.add(this.feetPos, 0.0, eyeHeight(this.sneaking), 0.0);
        }
    }

    public enum BlockSearchOrder {
        NO_OFFSET(Collections.singletonList(BlockPos.ORIGIN)),
        NORMAL(buildOffsets(0, -1, 1)),
        DOWN(buildOffsets(0, -1, 1, -2, 2));

        private final List<BlockPos> offsets;

        BlockSearchOrder(List<BlockPos> offsets) {
            this.offsets = offsets;
        }

        public List<BlockPos> getOffsets() {
            return this.offsets;
        }

        private static List<BlockPos> buildOffsets(int... coords) {
            List<Long> packed = new ArrayList<>(coords.length * coords.length * 2);
            for (int x : coords) {
                for (int z : coords) {
                    long p0 = new BlockPos(x, 0, z).toLong();
                    long pm1 = new BlockPos(x, -1, z).toLong();
                    if (!packed.contains(p0)) {
                        packed.add(p0);
                    }
                    if (!packed.contains(pm1)) {
                        packed.add(pm1);
                    }
                }
            }
            List<BlockPos> list = new ArrayList<>(packed.size());
            for (long v : packed) {
                list.add(BlockPos.fromLong(v));
            }
            list.sort(Comparator.comparingLong(VecMath::lengthSqrLong)
                .thenComparingInt(Vec3i::getY)
                .thenComparingInt(Vec3i::getX)
                .thenComparingInt(Vec3i::getZ));
            return Collections.unmodifiableList(list);
        }
    }

    public static Comparator<BlockPos> comparatorByLine(final Geometry.Line line) {
        return Comparator.comparingDouble(pos -> {
            AxisAlignedBB bb = getBlockBounds(pos).offset(pos.getX(), pos.getY(), pos.getZ());
            Geometry.NearestPoint np = line.nearestPointToBox(bb);
            return -(np != null ? np.distanceSquared : Double.POSITIVE_INFINITY);
        });
    }

    public static Comparator<BlockPos> comparatorByPoint(final Vec3 point) {
        return Comparator.comparingDouble(pos -> {
            AxisAlignedBB bb = getBlockBounds(pos).offset(pos.getX(), pos.getY(), pos.getZ());
            return -VecMath.distanceSqToBox(bb, point);
        });
    }

    public abstract static class HitVecStrategy {
        protected Geometry.Face shrinkFace(Geometry.Face face) {
            Vec3 margin = VecMath.scale(face.getDimensions(), 0.15);
            Vec3 from = face.getFrom();
            Vec3 to = face.getTo();
            Vec3 center = face.getCenter();
            double minX = from.xCoord + margin.xCoord;
            double maxX = to.xCoord - margin.xCoord;
            double minY = from.yCoord + margin.yCoord;
            double maxY = to.yCoord - margin.yCoord;
            double minZ = from.zCoord + margin.zCoord;
            double maxZ = to.zCoord - margin.zCoord;
            if (minX > maxX) {
                minX = center.xCoord;
                maxX = center.xCoord;
            }
            if (minY > maxY) {
                minY = center.yCoord;
                maxY = center.yCoord;
            }
            if (minZ > maxZ) {
                minZ = center.zCoord;
                maxZ = center.zCoord;
            }
            return new Geometry.Face(
                new Vec3(VecMath.clamp(from.xCoord, minX, maxX), VecMath.clamp(from.yCoord, minY, maxY), VecMath.clamp(from.zCoord, minZ, maxZ)),
                new Vec3(VecMath.clamp(to.xCoord, minX, maxX), VecMath.clamp(to.yCoord, minY, maxY), VecMath.clamp(to.zCoord, minZ, maxZ))
            );
        }

        public abstract Vec3 selectPoint(Geometry.Face face, BlockPos blockPos);
    }

    public static final class CenterHitVecStrategy extends HitVecStrategy {
        public static final CenterHitVecStrategy INSTANCE = new CenterHitVecStrategy();

        @Override
        public Vec3 selectPoint(Geometry.Face face, BlockPos blockPos) {
            return face.getCenter();
        }
    }

    public static final class RandomHitVecStrategy extends HitVecStrategy {
        public static final RandomHitVecStrategy INSTANCE = new RandomHitVecStrategy();

        @Override
        public Vec3 selectPoint(Geometry.Face face, BlockPos blockPos) {
            return this.shrinkFace(face).randomPoint();
        }
    }

    public static final class NearestRotationHitVecStrategy extends HitVecStrategy {
        private final Vec3 eyePos;
        private final RotationSystem.ScaffoldRotationManager rotMgr;

        public NearestRotationHitVecStrategy(Vec3 eyePos, RotationSystem.ScaffoldRotationManager rotMgr) {
            this.eyePos = eyePos;
            this.rotMgr = rotMgr;
        }

        public Vec3 selectOnFace(BlockPos blockPos, Geometry.Face face) {
            if (Geometry.approxEquals(face.getArea(), 0.0)) {
                return face.getFrom();
            }
            RotationSystem.Rotation serverRot = this.rotMgr.getServerRotation();
            Geometry.Line sightLine = new Geometry.Line(
                VecMath.sub(this.eyePos, blockPos.getX(), blockPos.getY(), blockPos.getZ()),
                serverRot.toDirectionVec()
            );
            return face.nearestPointToLine(sightLine);
        }

        @Override
        public Vec3 selectPoint(Geometry.Face face, BlockPos blockPos) {
            return this.selectOnFace(blockPos, this.shrinkFace(face));
        }
    }

    public static final class StabilizedHitVecStrategy extends HitVecStrategy {
        private final Vec3 eyePos;
        private final Geometry.Line bridgeLine;
        private final RotationSystem.ScaffoldRotationManager rotMgr;

        public StabilizedHitVecStrategy(Vec3 eyePos, Geometry.Line bridgeLine, RotationSystem.ScaffoldRotationManager rotMgr) {
            this.eyePos = eyePos;
            this.bridgeLine = bridgeLine;
            this.rotMgr = rotMgr;
        }

        @Override
        public Vec3 selectPoint(Geometry.Face face, BlockPos blockPos) {
            Geometry.Face worldFace = this.shrinkFace(face).offset(blockPos);
            Geometry.Face restricted = this.restrictFace(mc.thePlayer, worldFace);
            if (restricted == null) {
                restricted = worldFace;
            }
            Geometry.Face localFace = restricted.offset(new Vec3(-blockPos.getX(), -blockPos.getY(), -blockPos.getZ()));
            return new NearestRotationHitVecStrategy(this.eyePos, this.rotMgr).selectOnFace(blockPos, localFace);
        }

        private Geometry.Face restrictFace(EntityPlayerSP player, Geometry.Face worldFace) {
            if (this.bridgeLine == null) {
                return null;
            }
            Vec3 playerPos = PlayerSimulation.getPosition(player);
            Vec3 onLine = this.bridgeLine.nearestPointTo(playerPos);
            Vec3 awayDir = VecMath.sub(playerPos, onLine).normalize();
            Geometry.Line eyeLine = new Geometry.Line(this.eyePos, this.bridgeLine.direction);
            Vec3 intersect = worldFace.toPlane().intersect(eyeLine);
            if (intersect == null) {
                return null;
            }
            Vec3 extended = VecMath.add(playerPos, VecMath.scale(awayDir, 2.0));
            AxisAlignedBB clipBox = new AxisAlignedBB(
                intersect.xCoord, playerPos.yCoord - 2.0, intersect.zCoord,
                extended.xCoord, playerPos.yCoord + 1.0, extended.zCoord
            );
            Geometry.Face clamped = worldFace.clampToBox(clipBox);
            return clamped.getArea() < 1.0E-4 ? null : clamped;
        }
    }

    public static final class EdgePointHitVecStrategy extends HitVecStrategy {
        private final Vec3 eyePos;
        private final RotationSystem.ScaffoldRotationManager rotMgr;

        public EdgePointHitVecStrategy(Vec3 eyePos, RotationSystem.ScaffoldRotationManager rotMgr) {
            this.eyePos = eyePos;
            this.rotMgr = rotMgr;
        }

        @Override
        public Vec3 selectPoint(Geometry.Face face, BlockPos blockPos) {
            Geometry.Face shrunk = this.shrinkFace(face);
            if (!PlayerSimulation.getUntransformedInput().isAnyKeyDown()) {
                return new NearestRotationHitVecStrategy(this.eyePos, this.rotMgr).selectOnFace(blockPos, shrunk);
            }
            Vec3 edge = this.farthestCorner(blockPos, shrunk);
            return edge != null ? edge : new NearestRotationHitVecStrategy(this.eyePos, this.rotMgr).selectOnFace(blockPos, shrunk);
        }

        private Vec3 farthestCorner(BlockPos blockPos, Geometry.Face face) {
            Vec3 from = face.getFrom();
            Vec3 to = face.getTo();
            AxisAlignedBB bb = new AxisAlignedBB(from.xCoord, from.yCoord, from.zCoord, to.xCoord, to.yCoord, to.zCoord);
            Vec3 localPlayer = VecMath.sub(PlayerSimulation.getPosition(mc.thePlayer), blockPos.getX(), blockPos.getY(), blockPos.getZ());
            Vec3 best = null;
            double bestDistSq = Double.NEGATIVE_INFINITY;
            for (Vec3 corner : VecMath.getBoxCorners(bb)) {
                double d = VecMath.distanceToSqr(corner, localPlayer);
                if (d > bestDistSq) {
                    bestDistSq = d;
                    best = corner;
                }
            }
            return best;
        }
    }

    public static final class SearchConfig {
        public final List<? extends Vec3i> offsets;
        public final Comparator<BlockPos> comparator;
        public final HitVecStrategy hitVecStrategy;
        public final boolean allowBackFaces;
        public final ItemStack stack;
        public final EyePosition eyePosition;

        public SearchConfig(
            List<? extends Vec3i> offsets,
            Comparator<BlockPos> comparator,
            HitVecStrategy hitVecStrategy,
            boolean allowBackFaces,
            ItemStack stack,
            EyePosition eyePosition
        ) {
            this.offsets = offsets;
            this.comparator = comparator;
            this.hitVecStrategy = hitVecStrategy;
            this.allowBackFaces = allowBackFaces;
            this.stack = stack;
            this.eyePosition = eyePosition;
        }
    }

    private static final class CandidateFace {
        final BlockPos blockPos;
        final EnumFacing side;
        final Vec3 center;

        CandidateFace(BlockPos blockPos, EnumFacing side) {
            this.blockPos = blockPos;
            this.side = side;
            AxisAlignedBB bb = new AxisAlignedBB(
                blockPos.getX(), blockPos.getY(), blockPos.getZ(),
                blockPos.getX() + 1.0, blockPos.getY() + 1.0, blockPos.getZ() + 1.0
            );
            this.center = VecMath.getFaceCenter(bb, side);
        }

        double facingDot(Vec3 eyePos) {
            Vec3 toEye = VecMath.sub(eyePos, this.center);
            double len = VecMath.length(toEye);
            if (len == 0.0) {
                return 0.0;
            }
            return toEye.dotProduct(VecMath.vec3FromVec3i(this.side.getDirectionVec())) / len;
        }
    }

    private static final class EvaluatedFace {
        final Geometry.Face fullFace;
        final EnumFacing side;
        final Vec3 point;

        EvaluatedFace(Geometry.Face fullFace, EnumFacing side, Vec3 point) {
            this.fullFace = fullFace;
            this.side = side;
            this.point = point;
        }
    }

    private static final Comparator<EvaluatedFace> EVALUATED_FACE_COMPARATOR = Comparator.<EvaluatedFace>comparingDouble(f -> {
        Vec3 rel = VecMath.sub(f.point, 0.5, 0.5, 0.5);
        Vec3 prod = VecMath.multiply(rel, VecMath.vec3FromVec3i(f.side.getDirectionVec()));
        return VecMath.lengthSqr(prod);
    }).thenComparingDouble(f -> f.point.yCoord);

    private static boolean isAirOrLiquid(IBlockState state) {
        Material m = state.getBlock().getMaterial();
        return m == Material.air || m.isLiquid();
    }

    private static boolean isBlockingSolidTop(IBlockState state, BlockPos pos) {
        if (isAirOrLiquid(state)) {
            return false;
        }
        AxisAlignedBB bb = getBlockBounds(state, pos);
        return bb.maxY >= 1.0 && bb.minX <= 0.5 && bb.maxX >= 0.5 && bb.minZ <= 0.5 && bb.maxZ >= 0.5;
    }

    private static CandidateFace buildCandidate(BlockPos targetPos, EnumFacing side, boolean placeAtNeighbor) {
        if (placeAtNeighbor) {
            BlockPos neighbor = targetPos.offset(side.getOpposite());
            IBlockState state = getBlockState(neighbor);
            if (state == null || state.getBlock().isReplaceable(mc.theWorld, neighbor)) {
                return null;
            }
            return new CandidateFace(neighbor, side);
        }
        return new CandidateFace(targetPos, side);
    }

    private static CandidateFace pickBestCandidate(
        BlockPos targetPos,
        boolean placeAtNeighbor,
        SearchConfig config,
        RotationSystem.ScaffoldRotationManager rotMgr
    ) {
        Vec3 eye = config.eyePosition.getEyePos();
        List<CandidateFace> candidates = new ArrayList<>(6);
        for (EnumFacing side : EnumFacing.values()) {
            CandidateFace cf = buildCandidate(targetPos, side, placeAtNeighbor);
            if (cf != null && (config.allowBackFaces || !(cf.facingDot(eye) < 0.0))) {
                candidates.add(cf);
            }
        }
        RotationSystem.Rotation serverRot = rotMgr.getServerRotation();
        CandidateFace best = null;
        float bestAngle = Float.POSITIVE_INFINITY;
        for (CandidateFace cf : candidates) {
            RotationSystem.Rotation rot = RotationSystem.Rotation.lookingAt(cf.center, eye);
            float angle = serverRot.angleTo(rot);
            if (angle < bestAngle) {
                bestAngle = angle;
                best = cf;
            }
        }
        return best;
    }

    private static EvaluatedFace evaluateFace(IBlockState state, BlockPos pos, CandidateFace candidate, SearchConfig config) {
        AxisAlignedBB bounds = getBlockBounds(state, pos);
        Geometry.Face fullFace = VecMath.getFace(bounds, candidate.side);
        Geometry.Face workingFace = fullFace;
        if (workingFace.getTo().yCoord >= 0.9) {
            Geometry.Face clamped = workingFace.clampMinY(0.6).nonEmptyOrNull();
            if (clamped != null) {
                workingFace = clamped;
            }
        }
        Vec3 hitPoint = config.hitVecStrategy.selectPoint(workingFace, pos);
        if (hitPoint == null) {
            return null;
        }
        return new EvaluatedFace(fullFace, candidate.side, hitPoint);
    }

    public static BlockPlacement findPlacement(
        BlockPos targetBlock,
        SearchConfig config,
        RotationSystem.ScaffoldRotationManager rotMgr
    ) {
        if (isBlockingSolidTop(getBlockStateOrAir(targetBlock), targetBlock)) {
            return null;
        }
        List<Vec3i> sortedOffsets = new ArrayList<>(config.offsets);
        sortedOffsets.sort((a, b) -> config.comparator.compare(targetBlock.add(b), targetBlock.add(a)));

        for (Vec3i offset : sortedOffsets) {
            BlockPos candidatePos = targetBlock.add(offset);
            IBlockState state = getBlockStateOrAir(candidatePos);
            if (isBlockingSolidTop(state, candidatePos)) {
                continue;
            }
            boolean placeAtNeighbor = isAirOrLiquid(state);
            if (!placeAtNeighbor && !isReplaceable(state, candidatePos)) {
                continue;
            }
            CandidateFace candidate = pickBestCandidate(candidatePos, placeAtNeighbor, config, rotMgr);
            if (candidate == null) {
                continue;
            }
            BlockPos interactedPos = candidate.blockPos;
            EvaluatedFace evaluated = evaluateFace(getBlockStateOrAir(interactedPos), interactedPos, candidate, config);
            if (evaluated != null) {
                Vec3 worldHit = VecMath.add(evaluated.point, interactedPos.getX(), interactedPos.getY(), interactedPos.getZ());
                RotationSystem.Rotation rot = RotationSystem.Rotation.lookingAt(worldHit, config.eyePosition.getEyePos());
                double minY = evaluated.fullFace.getFrom().yCoord + interactedPos.getY();
                return new BlockPlacement(interactedPos, candidatePos, evaluated.side, minY, rot, worldHit);
            }
        }
        return null;
    }

    private static final class ClutchCandidate {
        final BlockPlacement placement;
        final double targetDistSq;
        final double eyeDistSq;
        final float angleDiff;

        ClutchCandidate(BlockPlacement placement, double targetDistSq, double eyeDistSq, float angleDiff) {
            this.placement = placement;
            this.targetDistSq = targetDistSq;
            this.eyeDistSq = eyeDistSq;
            this.angleDiff = angleDiff;
        }

        boolean isBetterThan(ClutchCandidate other) {
            if (other == null) {
                return true;
            }
            if (Math.abs(this.targetDistSq - other.targetDistSq) > 1.0E-4) {
                return this.targetDistSq < other.targetDistSq;
            }
            if (Math.abs(this.eyeDistSq - other.eyeDistSq) > 1.0E-4) {
                return this.eyeDistSq < other.eyeDistSq;
            }
            return this.angleDiff < other.angleDiff;
        }
    }

    private static boolean canClutchPlaceAt(BlockPos placePos, AxisAlignedBB playerBB) {
        if (placePos.getY() < 0 || placePos.getY() >= 256) {
            return false;
        }
        IBlockState state = getBlockStateOrAir(placePos);
        if (!isAirOrLiquid(state) && !isReplaceable(state, placePos)) {
            return false;
        }
        if (playerBB != null) {
            AxisAlignedBB placeBB = new AxisAlignedBB(
                placePos.getX(), placePos.getY(), placePos.getZ(),
                placePos.getX() + 1.0, placePos.getY() + 1.0, placePos.getZ() + 1.0
            );
            if (playerBB.intersectsWith(placeBB)) {
                return false;
            }
        }
        return true;
    }

    private static ClutchCandidate evaluateClutchPlacePos(
        BlockPos placePos,
        Vec3 targetCenter,
        Vec3 eye,
        double maxReach,
        double reachSq,
        AxisAlignedBB playerBB,
        RotationSystem.ScaffoldRotationManager rotMgr,
        boolean allowDownFace
    ) {
        if (!canClutchPlaceAt(placePos, playerBB)) {
            return null;
        }
        NearestRotationHitVecStrategy nearestStrategy = new NearestRotationHitVecStrategy(eye, rotMgr);
        RotationSystem.Rotation serverRot = rotMgr != null ? rotMgr.getServerRotation() : RotationSystem.Rotation.ZERO;
        double targetDistSq = VecMath.distanceToSqr(VecMath.atCenterOf(placePos), targetCenter);

        ClutchCandidate best = null;
        for (EnumFacing offset : EnumFacing.values()) {
            EnumFacing clickFace = offset.getOpposite();
            BlockPos neighborPos = placePos.offset(offset);
            if (clickFace == EnumFacing.DOWN && (!allowDownFace || eye.yCoord > neighborPos.getY() + 0.01)) {
                continue;
            }
            IBlockState neighborState = getBlockState(neighborPos);
            if (neighborState == null
                || isAirOrLiquid(neighborState)
                || isReplaceable(neighborState, neighborPos)
                || !neighborState.getBlock().getMaterial().blocksMovement()) {
                continue;
            }

            CandidateFace cf = new CandidateFace(neighborPos, clickFace);
            if (cf.facingDot(eye) < 0.0) {
                continue;
            }

            AxisAlignedBB bounds = getBlockBounds(neighborState, neighborPos);
            Geometry.Face fullFace = VecMath.getFace(bounds, clickFace);
            Vec3 localPoint = nearestStrategy.selectPoint(fullFace, neighborPos);
            if (localPoint == null) {
                localPoint = fullFace.getCenter();
            }
            Vec3 worldHit = VecMath.add(localPoint, neighborPos.getX(), neighborPos.getY(), neighborPos.getZ());
            double eyeDistSq = VecMath.distanceToSqr(eye, worldHit);
            if (eyeDistSq > reachSq) {
                continue;
            }

            RotationSystem.Rotation rot = RotationSystem.Rotation.lookingAt(worldHit, eye);
            MovingObjectPosition los = raycastFrom(maxReach, false, false, eye, rot.toDirectionVec());
            if (los != null
                && los.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && !los.getBlockPos().equals(neighborPos)) {
                continue;
            }

            double minY = fullFace.getFrom().yCoord + neighborPos.getY();
            BlockPlacement placement = new BlockPlacement(neighborPos, placePos, clickFace, minY, rot, worldHit);
            float angleDiff = serverRot.angleTo(rot);
            ClutchCandidate cand = new ClutchCandidate(placement, targetDistSq, eyeDistSq, angleDiff);
            if (cand.isBetterThan(best)) {
                best = cand;
            }
        }
        return best;
    }

    private static BlockPlacement searchClutchLayer(
        BlockPos basePos,
        int dy,
        int radius,
        Vec3 targetCenter,
        Vec3 eye,
        double maxReach,
        double reachSq,
        AxisAlignedBB playerBB,
        RotationSystem.ScaffoldRotationManager rotMgr,
        boolean allowDownFace
    ) {
        ClutchCandidate best = null;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos placePos = basePos.add(dx, dy, dz);
                ClutchCandidate cand = evaluateClutchPlacePos(
                    placePos, targetCenter, eye, maxReach, reachSq, playerBB, rotMgr, allowDownFace
                );
                if (cand != null && cand.isBetterThan(best)) {
                    best = cand;
                }
            }
        }
        return best != null ? best.placement : null;
    }

    public static BlockPlacement findClutchPlacement(
        BlockPos targetBlock,
        Vec3 playerPos,
        boolean sneaking,
        RotationSystem.ScaffoldRotationManager rotMgr,
        double maxReach
    ) {
        if (mc.thePlayer == null || mc.theWorld == null || targetBlock == null || playerPos == null) {
            return null;
        }
        if (isBlockingSolidTop(getBlockStateOrAir(targetBlock), targetBlock)) {
            return null;
        }

        Vec3 eye = new EyePosition(playerPos, sneaking).getEyePos();
        Vec3 targetCenter = VecMath.atCenterOf(targetBlock);
        double reachSq = maxReach * maxReach;
        AxisAlignedBB playerBB = mc.thePlayer.getEntityBoundingBox();

        // Pass 1: Same Y level, wide horizontal search (±5) like reference Scaffold
        BlockPlacement sameLayer = searchClutchLayer(
            targetBlock, 0, 5, targetCenter, eye, maxReach, reachSq, playerBB, rotMgr, false
        );
        if (sameLayer != null) {
            return sameLayer;
        }

        // Pass 2: Below Y levels (dy = -1..-4) to catch onto lower ledges / pillars / during ascent
        int maxDrop = (int) Math.ceil(maxReach);
        for (int dy = -1; dy >= -maxDrop; dy--) {
            BlockPlacement belowLayer = searchClutchLayer(
                targetBlock, dy, 4, targetCenter, eye, maxReach, reachSq, playerBB, rotMgr, false
            );
            if (belowLayer != null) {
                return belowLayer;
            }
        }

        // Pass 3: Slightly above Y (dy = +1..+2) for 1-block-thick bridge side/underside recovery
        for (int dy = 1; dy <= 2; dy++) {
            BlockPlacement aboveLayer = searchClutchLayer(
                targetBlock, dy, 4, targetCenter, eye, maxReach, reachSq, playerBB, rotMgr, true
            );
            if (aboveLayer != null) {
                return aboveLayer;
            }
        }

        return null;
    }
}
