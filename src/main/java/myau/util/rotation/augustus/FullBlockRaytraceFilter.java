package myau.util.rotation.augustus;

import net.minecraft.block.Block;
import net.minecraft.block.BlockSlab;

public final class FullBlockRaytraceFilter {
    public static final FullBlockRaytraceFilter INSTANCE = new FullBlockRaytraceFilter();
    private boolean active = false;

    private FullBlockRaytraceFilter() {
    }

    public void enable() {
        this.active = true;
    }

    public void disable() {
        this.active = false;
    }

    public void setFullBlockOnly(boolean enabled) {
        this.active = enabled;
    }

    public boolean isActive() {
        return this.active;
    }

    public boolean isBlockRaytraceable(Block block) {
        if (!this.active) {
            return true;
        }
        if (block instanceof BlockSlab) {
            return false;
        }
        return block.getBlockBoundsMinX() == 0.0
            && block.getBlockBoundsMinY() == 0.0
            && block.getBlockBoundsMinZ() == 0.0
            && block.getBlockBoundsMaxX() == 1.0
            && block.getBlockBoundsMaxY() == 1.0
            && block.getBlockBoundsMaxZ() == 1.0;
    }
}
