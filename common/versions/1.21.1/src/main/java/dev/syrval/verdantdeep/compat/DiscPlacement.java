package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscPlot;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

/**
 * Finds where a placed feature goes on a disc, the way vanilla does, with two changes. Its placement rules are told the
 * disc's own height for a column (see {@link DiscHeights}), so they find the disc. And where a rule asks whether the biome at
 * the place lists the feature, the answer is whether the place is this disc's: the disc's own biome lists nothing, which is
 * what keeps other biomes' features off it, so the usual question would turn away the very features the disc inherits.
 */
final class DiscPlacement extends PlacementContext {
    private final DiscPlot plot;

    private DiscPlacement(WorldGenLevel level, ChunkGenerator generator, PlacedFeature feature, DiscPlot plot) {
        super(level, generator, Optional.of(feature));
        this.plot = plot;
    }

    static void forEachPlace(
            PlacedFeature placed, WorldGenLevel level, ChunkGenerator generator, RandomSource draws, BlockPos origin, DiscPlot plot, Consumer<BlockPos> sink) {
        PlacementContext context = new DiscPlacement(level, generator, placed, plot);
        Stream<BlockPos> places = Stream.of(origin);
        for (PlacementModifier rule : placed.placement()) {
            places = rule instanceof BiomeFilter
                    ? places.filter(pos -> plot.owns(pos.getX(), pos.getY(), pos.getZ()))
                    : places.flatMap(pos -> rule.getPositions(context, draws, pos));
        }
        places.forEach(sink);
    }

    @Override
    public int getHeight(Heightmap.Types heightmap, int x, int z) {
        return DiscHeights.at(getLevel(), plot, heightmap, x, z);
    }
}
