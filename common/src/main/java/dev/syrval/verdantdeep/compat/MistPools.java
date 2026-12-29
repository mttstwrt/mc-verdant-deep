package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscBank;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;

/** One shallow pool per natural bank. The bank's chosen chunk picks the site, after growth, never on reload. */
final class MistPools {
    private MistPools() {}

    static void place(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunk) {
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        if (!footprint.contains(x, z)) {
            return;
        }
        for (int i = 0; i < footprint.carveCount(); i++) {
            footprint.gasOfCell(i, footprint.cellKeyAt(i, x, z)).ifPresent(hole -> {
                for (DiscBank bank : hole.gas().banks()) {
                    if (bank.pool().filter(chunk::equals).isPresent()) {
                        place(level, hole, bank, chunk);
                    }
                }
            });
        }
    }

    // Stay one block inside the chunk so all four sides have already been dressed.
    private static void place(WorldGenLevel level, RavineFootprint.HoleGasAt hole, DiscBank bank, ChunkPos chunk) {
        BlockPos best = null;
        double nearest = bank.fog().bottomRadius() - 1;
        for (int x = chunk.getMinBlockX() + 1; x < chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ() + 1; z < chunk.getMaxBlockZ(); z++) {
                double distance = Math.hypot(x - bank.fog().x(), z - bank.fog().z());
                if (distance >= nearest || !hole.freeForPool(bank.disc(), x, z)) {
                    continue;
                }
                BlockPos pos = new BlockPos(x, hole.ground(bank.disc(), x, z), z);
                if (suitable(level, pos)) {
                    best = pos;
                    nearest = distance;
                }
            }
        }
        if (best != null) {
            level.setBlock(best.below(), Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(best, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(best.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean suitable(WorldGenLevel level, BlockPos pos) {
        BlockState top = level.getBlockState(pos);
        BlockState bed = level.getBlockState(pos.below());
        if (!clearable(level.getBlockState(pos.above()))) {
            return false;
        }
        if (top.is(Blocks.WATER) && top.getFluidState().isSource()) {
            // A flooded disc is deeper than one block. Its moss stands on whatever is under the surface.
            return soil(bed) || bed.getFluidState().is(FluidTags.WATER);
        }
        if (!soil(top) || !soil(bed)) {
            return false;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos wall = pos.relative(side);
            if (!level.getBlockState(wall).isFaceSturdy(level, wall, side.getOpposite())) {
                return false;
            }
        }
        return true;
    }

    // Both halves of a tall plant would have to go, so those stay.
    private static boolean clearable(BlockState state) {
        return state.isAir() || state.is(Blocks.MOSS_CARPET) || state.is(Blocks.LILY_PAD)
                || state.canBeReplaced() && state.getFluidState().isEmpty() && !(state.getBlock() instanceof DoublePlantBlock);
    }

    private static boolean soil(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.CLAY)
                || state.is(Blocks.MUD) || state.is(Blocks.PACKED_MUD) || state.is(Blocks.CALCITE)
                || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.AMETHYST_BLOCK) || state.is(BlockTags.TERRACOTTA)
                || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL);
    }
}
