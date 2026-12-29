package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscBank;
import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** One shallow pool per natural bank. Only the centre chunk chooses a site, after growth, never on reload. */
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
                    GasFog fog = bank.fog();
                    int cx = (int) Math.floor(fog.x());
                    int cz = (int) Math.floor(fog.z());
                    if (bank.natural() && (cx >> 4) == chunk.x && (cz >> 4) == chunk.z) {
                        place(level, hole, bank, cx, cz);
                    }
                }
            });
        }
    }

    // Stay one block inside the chunk so all four sides have already been dressed.
    private static void place(WorldGenLevel level, RavineFootprint.HoleGasAt hole, DiscBank bank, int cx, int cz) {
        BlockPos best = null;
        double nearest = bank.fog().bottomRadius() - 1;
        for (int x = (cx & ~15) + 1; x <= (cx & ~15) + 14; x++) {
            for (int z = (cz & ~15) + 1; z <= (cz & ~15) + 14; z++) {
                double distance = Math.hypot(x - bank.fog().x(), z - bank.fog().z());
                if (distance >= nearest || hole.reserved(bank.disc(), x, z)) {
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
        }
    }

    private static boolean suitable(WorldGenLevel level, BlockPos pos) {
        BlockState top = level.getBlockState(pos);
        if (!level.isEmptyBlock(pos.above()) || !soil(level.getBlockState(pos.below()))) {
            return false;
        }
        if (top.is(Blocks.WATER) && top.getFluidState().isSource()) {
            return true;
        }
        if (!soil(top)) {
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

    private static boolean soil(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.CLAY)
                || state.is(Blocks.MUD) || state.is(Blocks.PACKED_MUD) || state.is(Blocks.CALCITE)
                || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.AMETHYST_BLOCK) || state.is(BlockTags.TERRACOTTA)
                || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL);
    }
}
