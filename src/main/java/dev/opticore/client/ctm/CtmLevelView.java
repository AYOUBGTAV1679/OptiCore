package dev.opticore.client.ctm;

import dev.opticore.ctm.ConnectedTextureMatcher;
import dev.opticore.ctm.CtmFace;
import dev.opticore.ctm.CtmRuleCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Adapts a Minecraft level to the CTM core. Blocks connect by block, by exact state, or by the texture on the face. */
final class CtmLevelView implements ConnectedTextureMatcher.WorldView {
    private final BlockAndTintGetter level;
    private final BlockState self;
    private final Block block;
    private final CtmRuleCompiler.Connect connect;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    CtmLevelView(BlockAndTintGetter level, BlockState self, CtmRuleCompiler.Connect connect) {
        this.level = level;
        this.self = self;
        this.block = self.getBlock();
        this.connect = connect;
    }

    @Override
    public int groupAt(int x, int y, int z) {
        BlockState other = level.getBlockState(cursor.set(x, y, z));
        boolean same = connect == CtmRuleCompiler.Connect.STATE ? other == self : other.getBlock() == block;
        return same ? 1 : -1;
    }

    @Override
    public int groupAt(int x, int y, int z, CtmFace face) {
        if (connect != CtmRuleCompiler.Connect.TILE) return groupAt(x, y, z);
        String name = CtmRuntime.faceSpriteNames(level.getBlockState(cursor.set(x, y, z)))[face.ordinal()];
        return name == null ? -1 : CtmRuntime.groupId(name);
    }

    @Override
    public boolean isOpaqueFullBlock(int x, int y, int z) {
        cursor.set(x, y, z);
        return level.getBlockState(cursor).isSolidRender(level, cursor);
    }
}
