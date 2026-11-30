package dev.opticore.client.ctm;

import dev.opticore.ctm.ConnectedTextureMatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Adapts the chunk-compile region to the pure matcher. One instance per block lookup (not shared between threads).
 * A position connects when it holds the same block (or, for connect=state, the identical block state).
 */
final class CtmLevelView implements ConnectedTextureMatcher.WorldView {
    private final BlockAndTintGetter level;
    private final BlockState self;
    private final Block block;
    private final boolean exactState;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    CtmLevelView(BlockAndTintGetter level, BlockState self, boolean exactState) {
        this.level = level;
        this.self = self;
        this.block = self.getBlock();
        this.exactState = exactState;
    }

    @Override
    public int groupAt(int x, int y, int z) {
        BlockState other = level.getBlockState(cursor.set(x, y, z));
        boolean same = exactState ? other == self : other.getBlock() == block;
        return same ? 1 : -1;
    }

    @Override
    public boolean isOpaqueFullBlock(int x, int y, int z) {
        cursor.set(x, y, z);
        return level.getBlockState(cursor).isSolidRender(level, cursor);
    }
}
