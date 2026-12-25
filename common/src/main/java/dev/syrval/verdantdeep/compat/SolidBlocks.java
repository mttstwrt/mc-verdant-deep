package dev.syrval.verdantdeep.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Whether a block fills its place with an opaque cube, asked the way each version asks it. */
final class SolidBlocks {
    private SolidBlocks() {}

    static boolean fills(BlockState state, BlockGetter level, BlockPos pos) {
        //? if <26.1 {
        return state.isSolidRender(level, pos);
        //?} else
        /*return state.isSolidRender();*/
    }
}
