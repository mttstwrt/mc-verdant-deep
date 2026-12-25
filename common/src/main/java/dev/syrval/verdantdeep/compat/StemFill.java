package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Makes the standing stems of one chunk whole (see {@code DiscBlocks.forEachStemBlock}). The painter gives a stem its material
 * only where the terrain made it and leaves a stem in the hole's wall to the wall's own rock, so a cave in the wall would
 * leave a gap in the stem. This fills what is open in a stem under the ground's surface with the stem's material, and takes a
 * stem that stands on the floor of the hole on down through any cave under its foot, to a block with a solid top. It runs as
 * the discs are painted, for the terrain's caves, and again after decoration, for what the city and features took out.
 */
final class StemFill {
    private StemFill() {}

    /** Fills a chunk that has been carved and not yet decorated. */
    static void inChunk(RavineFootprint footprint, LevelAccessor level, ChunkAccess chunk, RandomSource draws) {
        // The heightmap gives the highest solid block, and the city and features have not yet changed it.
        fill(footprint, level, chunk.getPos(), chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(), draws, new Target() {
            @Override
            public BlockGetter blocks() {
                return chunk;
            }

            @Override
            public int overGround(int x, int z) {
                return chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) + 1;
            }

            @Override
            public void set(BlockPos pos, BlockState state) {
                DiscPainter.write(chunk, pos, state);
            }
        });
    }

    /** Fills one chunk of a level after its decoration. */
    static void inLevel(RavineFootprint footprint, WorldGenLevel level, ChunkPos chunkPos, RandomSource draws) {
        fill(footprint, level, chunkPos, level.getMinBuildHeight(), level.getMaxBuildHeight(), draws, new Target() {
            @Override
            public BlockGetter blocks() {
                return level;
            }

            @Override
            public int overGround(int x, int z) {
                // The heightmap the painter went by, which decoration does not keep up to date; inside a stem it has not moved.
                return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            }

            @Override
            public void set(BlockPos pos, BlockState state) {
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            }
        });
    }

    private interface Target {
        BlockGetter blocks();

        /** The lowest height over the solid ground of a column. */
        int overGround(int x, int z);

        void set(BlockPos pos, BlockState state);
    }

    private static void fill(RavineFootprint footprint, LevelAccessor level, ChunkPos chunkPos, int minY, int maxY, RandomSource draws, Target target) {
        var pos = new BlockPos.MutableBlockPos();
        BlockGetter blocks = target.blocks();
        footprint.forEachStemBlock(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), minY, maxY, (x, y, z, block) -> {
            // A stem stands under its platform, so over the ground is only where a wide flare reaches out of the wall into
            // open land beyond it, which it must leave open.
            if (y < target.overGround(x, z) && !blocks.getBlockState(pos.set(x, y, z)).blocksMotion()) {
                target.set(pos, block.getState(draws, pos));
            }
        });
        footprint.forEachStemFoot(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), (x, z, foot, block) -> {
            for (int y = foot - 1; y >= minY; y--) {
                if (blocks.getBlockState(pos.set(x, y, z)).isFaceSturdy(blocks, pos, Direction.UP)) {
                    break;
                }
                target.set(pos, block.getState(draws, pos));
            }
        });
    }
}
