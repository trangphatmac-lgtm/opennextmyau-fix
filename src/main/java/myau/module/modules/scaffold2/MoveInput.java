package myau.module.modules.scaffold2;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public final class MoveInput {
    private static final Minecraft mc = Minecraft.getMinecraft();

    public static final DirectionalInput NONE = new DirectionalInput(false, false, false, false);
    public static final DirectionalInput FORWARDS = new DirectionalInput(true, false, false, false);
    public static final DirectionalInput BACKWARDS = new DirectionalInput(false, true, false, false);
    public static final DirectionalInput LEFT = new DirectionalInput(false, false, true, false);
    public static final DirectionalInput RIGHT = new DirectionalInput(false, false, false, true);
    public static final DirectionalInput FORWARDS_LEFT = new DirectionalInput(true, false, true, false);
    public static final DirectionalInput FORWARDS_RIGHT = new DirectionalInput(true, false, false, true);
    public static final DirectionalInput BACKWARDS_LEFT = new DirectionalInput(false, true, true, false);
    public static final DirectionalInput BACKWARDS_RIGHT = new DirectionalInput(false, true, false, true);

    public static final DirectionalInput[] EIGHT_DIRECTIONS = new DirectionalInput[]{
        FORWARDS, FORWARDS_RIGHT, RIGHT, BACKWARDS_RIGHT,
        BACKWARDS, BACKWARDS_LEFT, LEFT, FORWARDS_LEFT
    };

    private MoveInput() {
    }

    public static final class DirectionalInput {
        public final boolean forwards;
        public final boolean backwards;
        public final boolean left;
        public final boolean right;

        public DirectionalInput(boolean forwards, boolean backwards, boolean left, boolean right) {
            this.forwards = forwards;
            this.backwards = backwards;
            this.left = left;
            this.right = right;
        }

        public DirectionalInput(float moveForward, float moveStrafe) {
            this(moveForward > 0.0F, moveForward < 0.0F, moveStrafe > 0.0F, moveStrafe < 0.0F);
        }

        public float getForwardAxis() {
            if (this.forwards == this.backwards) {
                return 0.0F;
            }
            return this.forwards ? 1.0F : -1.0F;
        }

        public float getStrafeAxis() {
            if (this.left == this.right) {
                return 0.0F;
            }
            return this.left ? 1.0F : -1.0F;
        }

        public DirectionalInput invert() {
            return new DirectionalInput(this.backwards, this.forwards, this.right, this.left);
        }

        public boolean isMoving() {
            return this.forwards != this.backwards || this.left != this.right;
        }

        public boolean isAnyKeyDown() {
            return this.forwards || this.backwards || this.left || this.right;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof DirectionalInput)) {
                return false;
            }
            DirectionalInput that = (DirectionalInput) o;
            return this.forwards == that.forwards
                && this.backwards == that.backwards
                && this.left == that.left
                && this.right == that.right;
        }

        @Override
        public int hashCode() {
            return Objects.hash(this.forwards, this.backwards, this.left, this.right);
        }
    }

    public static final class PlayerKeys {
        public final boolean forward;
        public final boolean backward;
        public final boolean left;
        public final boolean right;
        public final boolean jump;
        public final boolean shift;
        public final boolean sprint;

        public PlayerKeys(
            boolean forward,
            boolean backward,
            boolean left,
            boolean right,
            boolean jump,
            boolean shift,
            boolean sprint
        ) {
            this.forward = forward;
            this.backward = backward;
            this.left = left;
            this.right = right;
            this.jump = jump;
            this.shift = shift;
            this.sprint = sprint;
        }
    }

    public static void addCollisionBoxes(IBlockState state, BlockPos pos, List<AxisAlignedBB> out) {
        if (state.getBlock().getMaterial() != Material.air) {
            AxisAlignedBB searchBox = new AxisAlignedBB(
                pos.getX() - 1.0, pos.getY() - 1.0, pos.getZ() - 1.0,
                pos.getX() + 2.0, pos.getY() + 2.0, pos.getZ() + 2.0
            );
            state.getBlock().addCollisionBoxesToList(mc.theWorld, pos, state, searchBox, out, null);
        }
    }

    public static float relativeYawFromVec(Vec3 vec, float playerYaw) {
        double targetYaw = VecMath.yawOf(vec);
        float wrapped = MathHelper.wrapAngleTo180_float(playerYaw);
        return MathHelper.wrapAngleTo180_float((float) targetYaw - wrapped);
    }

    public static DirectionalInput applyAngleToInput(DirectionalInput base, float relYaw, float deadzone) {
        boolean f = base.forwards;
        boolean b = base.backwards;
        boolean l = base.left;
        boolean r = base.right;

        if (relYaw > -90.0F + deadzone && relYaw < 90.0F - deadzone) {
            f = true;
        } else if (relYaw < -90.0F - deadzone || relYaw > 90.0F + deadzone) {
            b = true;
        }

        if (relYaw > deadzone && relYaw < 180.0F - deadzone) {
            r = true;
        } else if (relYaw > -180.0F + deadzone && relYaw < -deadzone) {
            l = true;
        }

        return new DirectionalInput(f, b, l, r);
    }

    public static DirectionalInput applyAngleToInput(DirectionalInput base, float relYaw) {
        return applyAngleToInput(base, relYaw, 20.0F);
    }

    public static DirectionalInput transformSilentInput(DirectionalInput rawInput, float playerYaw, float targetYaw) {
        if (!rawInput.isMoving()) {
            return rawInput;
        }
        float desiredMoveYaw = PlayerSimulation.getDirectionYaw(playerYaw, rawInput);
        DirectionalInput best = FORWARDS;
        float bestDiff = Float.MAX_VALUE;
        for (DirectionalInput candidate : EIGHT_DIRECTIONS) {
            float candidateYaw = PlayerSimulation.getDirectionYaw(targetYaw, candidate);
            float diff = Math.abs(MathHelper.wrapAngleTo180_float(candidateYaw - desiredMoveYaw));
            if (diff < bestDiff) {
                bestDiff = diff;
                best = candidate;
            }
        }
        return best;
    }

    public static Vec3 findEdgePoint(Vec3 from, Vec3 to) {
        return findEdgePoint(from, to, 0.5F);
    }

    public static Vec3 findEdgePoint(Vec3 from, Vec3 to, float maxDrop) {
        Vec3 delta = VecMath.sub(to, from);
        if (VecMath.lengthSqr(delta) <= 1.0E-12) {
            return null;
        }
        List<AxisAlignedBB> boxes = collectExpandedGroundBoxes(from, to, maxDrop);
        Vec3 current = from;
        Vec3 farBack = VecMath.add(from, VecMath.scale(delta, -1000.0));
        Vec3 farForward = VecMath.add(to, VecMath.scale(delta, 1000.0));
        HashSet<AxisAlignedBB> containing = new HashSet<>();

        while (true) {
            containing.clear();
            for (AxisAlignedBB bb : boxes) {
                if (bb.isVecInside(current)) {
                    containing.add(bb);
                }
            }
            if (containing.isEmpty()) {
                return current;
            }
            for (AxisAlignedBB bb : containing) {
                if (bb.isVecInside(to)) {
                    return null;
                }
            }
            Vec3 bestExit = null;
            double bestDistSq = Double.POSITIVE_INFINITY;
            for (AxisAlignedBB bb : containing) {
                MovingObjectPosition intercept = bb.calculateIntercept(farForward, farBack);
                if (intercept == null) {
                    return null;
                }
                double distSq = VecMath.distanceToSqr(intercept.hitVec, to);
                if (distSq < bestDistSq) {
                    bestDistSq = distSq;
                    bestExit = intercept.hitVec;
                }
            }
            if (bestExit == null) {
                return null;
            }
            current = bestExit;
            boxes.removeAll(containing);
        }
    }

    private static List<AxisAlignedBB> collectExpandedGroundBoxes(Vec3 from, Vec3 to, float maxDrop) {
        AxisAlignedBB union = VecMath.union(
            PlayerSimulation.playerBoxAt(from),
            PlayerSimulation.playerBoxAt(to)
        );
        BlockPos minPos = VecMath.toBlockPos(new Vec3(
            union.minX - 0.3 - 1.0E-7,
            union.minY - maxDrop - 1.0E-7,
            union.minZ - 0.3 - 1.0E-7
        ));
        BlockPos maxPos = VecMath.toBlockPos(new Vec3(
            union.maxX + 0.3 + 1.0E-7,
            union.minY + 1.0E-7,
            union.maxZ + 0.3 + 1.0E-7
        ));
        Vec3 delta = VecMath.sub(to, from);
        Vec3 farBack = VecMath.add(from, VecMath.scale(delta, -1000.0));
        Vec3 farForward = VecMath.add(to, VecMath.scale(delta, 1000.0));

        List<AxisAlignedBB> result = new ArrayList<>();
        List<AxisAlignedBB> temp = new ArrayList<>();
        for (BlockPos bp : BlockPos.getAllInBox(minPos, maxPos)) {
            IBlockState state = mc.theWorld.getBlockState(bp);
            temp.clear();
            addCollisionBoxes(state, bp, temp);
            for (AxisAlignedBB bb : temp) {
                AxisAlignedBB expanded = new AxisAlignedBB(
                    bb.minX - 0.3, bb.minY - 1.0, bb.minZ - 0.3,
                    bb.maxX + 0.3, bb.maxY + maxDrop + 0.05, bb.maxZ + 0.3
                );
                if (expanded.calculateIntercept(farBack, farForward) != null) {
                    result.add(expanded);
                }
            }
        }
        return result;
    }
}
