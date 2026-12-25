package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscPlot;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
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
 *
 * <p>The context the rules ask is a record here and cannot be extended, so PlacementContextMixin has it carry the plot.
 */
public final class DiscPlacement {
    private DiscPlacement() {}

    /** Added to {@code PlacementContext} by mixin: a context with a plot answers for the plot's disc. */
    public interface OnPlot {
        void verdantDeep$placeOn(DiscPlot plot);
    }

    static void forEachPlace(
            PlacedFeature placed, WorldGenLevel level, ChunkGenerator generator, RandomSource draws, BlockPos origin, DiscPlot plot, Consumer<BlockPos> sink) {
        var context = new PlacementContext(level, generator, Optional.of(placed));
        ((OnPlot) (Object) context).verdantDeep$placeOn(plot);
        follow(placed.placement(), 0, context, draws, origin, plot, sink);
    }

    // As vanilla goes: everything one place leads to before the next place.
    private static void follow(
            List<PlacementModifier> rules, int next, PlacementContext context, RandomSource draws, BlockPos pos, DiscPlot plot, Consumer<BlockPos> sink) {
        if (next == rules.size()) {
            sink.accept(pos);
            return;
        }
        PlacementModifier rule = rules.get(next);
        if (rule instanceof BiomeFilter) {
            if (plot.owns(pos.getX(), pos.getY(), pos.getZ())) {
                follow(rules, next + 1, context, draws, pos, plot, sink);
            }
            return;
        }
        // All of a rule's places first, so that its draws are not mixed with those of what is placed.
        List<BlockPos> places = new ArrayList<>();
        rule.modify(context, draws, pos, places::add);
        for (BlockPos place : places) {
            follow(rules, next + 1, context, draws, place, plot, sink);
        }
    }

    /** The height a context gives for a column on its plot, for the mixin. */
    public static int heightOn(DiscPlot plot, WorldGenLevel level, Heightmap.Types heightmap, int x, int z) {
        return DiscHeights.at(level, plot, heightmap, x, z);
    }
}
