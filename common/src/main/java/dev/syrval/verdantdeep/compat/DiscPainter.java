package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscFallSink;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * Gives the discs of one chunk their materials (see {@code DiscPalette}), by writing over the rock the terrain made them of,
 * then fills what the terrain left open in their stems (see {@link StemFill}) and in the shapes of the hole's wall (see
 * {@code WallShapes}), then the ground that stands over their
 * platforms (see {@code DiscGround}), their ponds and streams (see {@code DiscWater}), the channels and falling water of the hole's falls (see {@code DiscFalls}), and last the hole's roots (see {@code RootBlocks}), which go through
 * whatever is there. It writes straight into the chunk, as carvers do, so it handles plain blocks only: a block that needs a
 * block entity is placed without one.
 */
public final class DiscPainter {
    // Keeps these draws apart from vanilla's own decoration draws for the same chunk.
    private static final long SALT = 0x4F41_4449_5343_5321L;
    // Stems draw apart from the rest, so that how much of a stem was open does not change the mix of what is painted after it.
    private static final long STEM_SALT = 0x4F41_5354_454D_5321L;

    private DiscPainter() {}

    public static void paint(RandomState random, ChunkAccess chunk, long seed) {
        RavineFootprint footprint = ((RavineFootprintHolder) (Object) random).verdantDeep$footprint();
        if (footprint == RavineFootprint.NONE) {
            return;
        }
        ChunkPos chunkPos = chunk.getPos();
        // One sequence per chunk, drawn in the fixed order the blocks are visited, so a mix comes out the same every time.
        var draws = new WorldgenRandom(new XoroshiroRandomSource(seed ^ SALT));
        draws.setDecorationSeed(seed ^ SALT, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        var pos = new BlockPos.MutableBlockPos();
        footprint.forEachDiscBlock(
                chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(),
                (x, y, z, block) -> chunk.setBlockState(pos.set(x, y, z), block.getState(draws, pos), false));
        // Before the ground and water over platforms, which a stem standing on a platform keeps off.
        var stemDraws = new WorldgenRandom(new XoroshiroRandomSource(seed ^ STEM_SALT));
        stemDraws.setDecorationSeed(seed ^ STEM_SALT, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        StemFill.inChunk(footprint, chunk, stemDraws);
        // The caves and aquifers of the terrain run through the wall, and would cut its shelves loose and drain into its alcoves.
        footprint.forEachWallLiningBlock(
                chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(),
                (x, y, z, block) -> {
                    if (!chunk.getBlockState(pos.set(x, y, z)).blocksMotion()) {
                        chunk.setBlockState(pos, block.getState(stemDraws, pos), false);
                    }
                });
        // Ground over a platform is for open air: a stem that comes down on the platform, or the wall where the disc lies in it, stays.
        footprint.forEachMoundBlock(
                chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(),
                (x, y, z, block) -> {
                    if (chunk.getBlockState(pos.set(x, y, z)).isAir()) {
                        chunk.setBlockState(pos, block.getState(draws, pos), false);
                    }
                });
        BlockState water = Blocks.WATER.defaultBlockState();
        BlockState lava = Blocks.LAVA.defaultBlockState();
        footprint.forEachDiscWater(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), (x, surface, z, depth, fluid) -> {
            // Only under open air. Where a stem or a root stands on the platform, or the rock of the wall lies on it, the
            // ground painted above stays; so do the sides and beds that hold the water in.
            if (chunk.isOutsideBuildHeight(surface + 1) || !chunk.getBlockState(pos.set(x, surface + 1, z)).isAir()) {
                return;
            }
            BlockState held = switch (fluid) {
                case WATER -> water;
                case LAVA -> lava;
            };
            for (int below = 0; below < depth; below++) {
                chunk.setBlockState(pos.set(x, surface - below, z), held, false);
            }
        });
        BlockState air = Blocks.AIR.defaultBlockState();
        footprint.forEachFallWater(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), new DiscFallSink() {
            @Override
            public void accept(int x, int level, int z, int depth, int cut, boolean lip) {
                // The planner leaves rock around the channel and beneath its bed.
                if (chunk.isOutsideBuildHeight(level + cut + 1) || !chunk.getBlockState(pos.set(x, level + cut + 1, z)).isAir()) {
                    return;
                }
                for (int up = cut; up > 0; up--) {
                    chunk.setBlockState(pos.set(x, level + up, z), air, false);
                }
                for (int below = 0; below < depth; below++) {
                    chunk.setBlockState(pos.set(x, level - below, z), water, false);
                }
                if (lip) {
                    chunk.markPosForPostprocessing(pos.set(x, level, z));
                }
            }

            @Override
            public void flow(int x, int z, int top, int bottom) {
                // Generate the visible drop with its shelves. It remains ordinary falling water, fed by the source lip,
                // rather than depending on that lip's first tick to grow the whole waterfall after the player arrives.
                BlockState falling = water.setValue(LiquidBlock.LEVEL, 8);
                for (int y = Math.min(top, chunk.getMaxBuildHeight() - 1); y >= Math.max(bottom, chunk.getMinBuildHeight()); y--) {
                    BlockState existing = chunk.getBlockState(pos.set(x, y, z));
                    if (existing.isAir() || existing.is(Blocks.WATER)) {
                        chunk.setBlockState(pos, falling, false);
                        chunk.markPosForPostprocessing(pos);
                    }
                }
            }
        });
        footprint.forEachRootBlock(
                chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), chunk.getMinBuildHeight(), chunk.getMaxBuildHeight(),
                (x, y, z, block) -> chunk.setBlockState(pos.set(x, y, z), block.getState(draws, pos), false));
        // Build on the finished rock before structures and decoration. The plan has checked this whole
        // volume against falls, buildings, roots and the shaft. A root walk needs no new supporting blocks.
        footprint.forEachLinkColumn(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), (floor, depth, stone, headroom) -> {
            if (stone.isPresent()) {
                for (int i = 0; i < depth; i++) {
                    BlockPos p = floor.below(i);
                    if (!chunk.isOutsideBuildHeight(p.getY())) {
                        chunk.setBlockState(p, stone.get().getState(draws, p), false);
                    }
                }
            }
            for (int i = 1; i <= headroom; i++) {
                BlockPos p = floor.above(i);
                if (!chunk.isOutsideBuildHeight(p.getY()) && !chunk.getBlockState(p).isAir()) {
                    chunk.setBlockState(p, air, false);
                }
            }
        });
    }
}
