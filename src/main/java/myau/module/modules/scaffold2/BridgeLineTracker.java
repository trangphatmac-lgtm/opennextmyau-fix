package myau.module.modules.scaffold2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class BridgeLineTracker {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final int MAX_RECENT_BLOCKS = 4;
    private static final double SURFACE_EPS = 0.001;
    private static final double OVERLAP_EPS = 0.02;
    private static final double[] FOOT_OFFSETS = new double[]{0.301, 0.0, -0.301};
    private static final float YAW_HYSTERESIS = 30.0F;

    private final Deque<BlockPos> recentBlocks = new ArrayDeque<>(MAX_RECENT_BLOCKS);
    private BlockPos currentSupportBlock = null;
    private BlockOffset lastSupportOffset = null;
    private float lockedYaw = Float.NaN;

    public static final class BlockOffset {
        public final BlockPos blockPos;
        public final double offsetX;
        public final double offsetZ;

        public BlockOffset(BlockPos blockPos, double offsetX, double offsetZ) {
            this.blockPos = blockPos;
            this.offsetX = offsetX;
            this.offsetZ = offsetZ;
        }
    }

    private static final class SupportCandidate implements Comparable<SupportCandidate> {
        final BlockPos blockPos;
        final double overlapArea;
        final double surfaceDelta;
        final double horizontalDistSq;

        SupportCandidate(BlockPos blockPos, double overlapArea, double surfaceDelta, double horizontalDistSq) {
            this.blockPos = blockPos;
            this.overlapArea = overlapArea;
            this.surfaceDelta = surfaceDelta;
            this.horizontalDistSq = horizontalDistSq;
        }

        boolean isCloseEnoughTo(SupportCandidate best) {
            if (this.surfaceDelta > best.surfaceDelta + SURFACE_EPS) {
                return false;
            }
            return !(this.overlapArea + OVERLAP_EPS < best.overlapArea);
        }

        @Override
        public int compareTo(SupportCandidate o) {
            if (this.surfaceDelta + SURFACE_EPS < o.surfaceDelta) {
                return -1;
            }
            if (o.surfaceDelta + SURFACE_EPS < this.surfaceDelta) {
                return 1;
            }
            if (this.overlapArea > o.overlapArea + OVERLAP_EPS) {
                return -1;
            }
            if (this.overlapArea + OVERLAP_EPS < o.overlapArea) {
                return 1;
            }
            return Double.compare(this.horizontalDistSq, o.horizontalDistSq);
        }
    }

    public void reset() {
        this.currentSupportBlock = null;
        this.lastSupportOffset = null;
        this.lockedYaw = Float.NaN;
        this.recentBlocks.clear();
    }

    public void recordPlacedBlock(BlockPos pos) {
        if (!pos.equals(this.recentBlocks.peekLast())) {
            while (this.recentBlocks.size() >= MAX_RECENT_BLOCKS) {
                this.recentBlocks.removeFirst();
            }
            this.recentBlocks.addLast(pos);
        }
    }

    public BlockPos getLastPlacedBlock() {
        return this.recentBlocks.peekLast();
    }

    public BlockOffset getLastSupportOffset() {
        return this.lastSupportOffset;
    }

    public Geometry.Line computeBridgeLine(MoveInput.DirectionalInput input) {
        float moveYaw = PlayerSimulation.getDirectionYaw(mc.thePlayer, input);
        Vec3 dir = this.computeDirectionWithHysteresis(moveYaw);
        BlockOffset support = this.findSupportBlock();
        if (support == null) {
            return null;
        }
        this.lastSupportOffset = support;
        Geometry.Line placedLine = this.lineFromLastTwoPlaced();
        Vec3 playerPos = PlayerSimulation.getPosition(mc.thePlayer);
        Vec3 origin;
        if (placedLine != null && !(placedLine.direction.dotProduct(dir) < 0.5)) {
            origin = placedLine.nearestPointTo(playerPos);
        } else {
            origin = new Vec3(
                support.blockPos.getX() + 0.5 + support.offsetX,
                playerPos.yCoord,
                support.blockPos.getZ() + 0.5 + support.offsetZ
            );
        }
        return new Geometry.Line(VecMath.withY(origin, playerPos.yCoord), dir);
    }

    private Vec3 computeDirectionWithHysteresis(float rawYaw) {
        if (!Float.isNaN(this.lockedYaw) && Math.abs(MathHelper.wrapAngleTo180_float(this.lockedYaw - rawYaw)) <= YAW_HYSTERESIS) {
            return VecMath.directionFromRotation(0.0F, this.lockedYaw);
        }
        float snapped = MathHelper.wrapAngleTo180_float(((float) Math.rint(rawYaw / 180.0F * 4.0F + 4.0F) - 4.0F) / 4.0F * 180.0F);
        this.lockedYaw = snapped;
        return VecMath.directionFromRotation(0.0F, snapped);
    }

    private Geometry.Line lineFromLastTwoPlaced() {
        if (this.recentBlocks.size() < 2) {
            return null;
        }
        BlockPos[] arr = this.recentBlocks.toArray(new BlockPos[0]);
        BlockPos latest = arr[arr.length - 1];
        Vec3 prev = VecMath.atBottomCenterOf(arr[arr.length - 2]);
        Vec3 curr = VecMath.atBottomCenterOf(latest);
        Vec3 mid = VecMath.scale(VecMath.add(prev, curr), 0.5);
        Vec3 dir = VecMath.sub(curr, prev).normalize();
        if (VecMath.isZero(dir)) {
            return null;
        }
        return new Geometry.Line(mid, dir);
    }

    private List<AxisAlignedBB> collisionBoxesFor(IBlockState state, BlockPos pos) {
        List<AxisAlignedBB> out = new ArrayList<>(1);
        if (state != null) {
            MoveInput.addCollisionBoxes(state, pos, out);
        }
        return out;
    }

    private SupportCandidate evaluateSupport(BlockPos pos) {
        AxisAlignedBB playerBB = mc.thePlayer.getEntityBoundingBox();
        IBlockState state = PlacementEngine.getBlockState(pos);
        double minSurfaceDelta = Double.POSITIVE_INFINITY;
        double totalOverlap = 0.0;
        for (AxisAlignedBB bb : this.collisionBoxesFor(state, pos)) {
            double ox = Math.min(playerBB.maxX, bb.maxX) - Math.max(playerBB.minX, bb.minX);
            double oz = Math.min(playerBB.maxZ, bb.maxZ) - Math.max(playerBB.minZ, bb.minZ);
            if (ox <= 0.0 || oz <= 0.0) {
                continue;
            }
            double surfDelta = Math.abs(playerBB.minY - bb.maxY);
            double area = ox * oz;
            if (surfDelta + SURFACE_EPS < minSurfaceDelta) {
                minSurfaceDelta = surfDelta;
                totalOverlap = area;
            } else if (Math.abs(surfDelta - minSurfaceDelta) <= SURFACE_EPS) {
                totalOverlap += area;
            }
        }
        return new SupportCandidate(
            pos,
            totalOverlap,
            minSurfaceDelta,
            VecMath.horizontalDistanceSqr(PlayerSimulation.getPosition(mc.thePlayer), pos.getX() + 0.5, pos.getZ() + 0.5)
        );
    }

    private Map<BlockPos, SupportCandidate> findCandidateSupports() {
        Map<BlockPos, SupportCandidate> map = new LinkedHashMap<>();
        Vec3 pos = PlayerSimulation.getPosition(mc.thePlayer);
        for (double ox : FOOT_OFFSETS) {
            for (double oz : FOOT_OFFSETS) {
                BlockPos bp = VecMath.toBlockPosOffset(pos, ox, -1.0, oz);
                if (!map.containsKey(bp)) {
                    IBlockState state = PlacementEngine.getBlockState(bp);
                    if (state != null && !this.collisionBoxesFor(state, bp).isEmpty()) {
                        map.put(bp, this.evaluateSupport(bp));
                    }
                }
            }
        }
        return map;
    }

    private BlockOffset findSupportBlock() {
        Map<BlockPos, SupportCandidate> map = this.findCandidateSupports();
        if (map.isEmpty()) {
            this.lastSupportOffset = null;
            this.currentSupportBlock = null;
            return null;
        }
        SupportCandidate best = null;
        for (SupportCandidate c : map.values()) {
            if (best == null || c.compareTo(best) < 0) {
                best = c;
            }
        }
        if (best == null) {
            return null;
        }
        BlockPos lastPlaced = this.recentBlocks.peekLast();
        SupportCandidate lastPlacedCand = lastPlaced == null ? null : map.get(lastPlaced);
        SupportCandidate prevSupportCand = this.currentSupportBlock == null ? null : map.get(this.currentSupportBlock);
        SupportCandidate chosen;
        if (lastPlacedCand != null && lastPlacedCand.isCloseEnoughTo(best)) {
            chosen = lastPlacedCand;
        } else if (prevSupportCand != null && prevSupportCand.isCloseEnoughTo(best)) {
            chosen = prevSupportCand;
        } else {
            chosen = best;
        }
        this.currentSupportBlock = chosen.blockPos;
        Vec3 playerPos = PlayerSimulation.getPosition(mc.thePlayer);
        return new BlockOffset(
            chosen.blockPos,
            playerPos.xCoord - (chosen.blockPos.getX() + 0.5),
            playerPos.zCoord - (chosen.blockPos.getZ() + 0.5)
        );
    }
}
