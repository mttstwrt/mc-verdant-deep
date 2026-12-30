package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.DiscBlockTest;
import dev.syrval.verdantdeep.ravine.DiscFallSink;
import dev.syrval.verdantdeep.ravine.DiscGrowthSink;
import dev.syrval.verdantdeep.ravine.DiscPlot;
import dev.syrval.verdantdeep.ravine.DiscSkyTest;
import dev.syrval.verdantdeep.ravine.DiscSpringSink;
import dev.syrval.verdantdeep.ravine.DiscTheme;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

/**
 * Grows things on the discs of one chunk: what each disc's theme asks for itself, and then the features of the biome the
 * theme inherits from (see {@code DiscTheme}). A disc's biome is not one the level's biome source can produce, so vanilla
 * never runs a feature list for it; this does, in vanilla's own way but with each disc as the ground. What hangs under a
 * hole's roots (see {@code RootSettings.Growth}) is grown here too, after the discs.
 */
public final class DiscGrower {
    // Keeps these draws apart from vanilla's own decoration draws for the same chunk.
    private static final long SALT = 0x4F41_4752_4F57_5321L;
    // Feature seeds for the plots of a chunk are spaced this far apart, as vanilla spaces the features of a stage.
    private static final int FEATURES_PER_PLOT = 10_000;
    // What growth may leave in a fall's water: leaves and plants take the place of water, and a branch can cross a drop.
    private static final TagKey<Block> KEPT_OUT_OF_FALLS = TagKey.create(Registries.BLOCK, VerdantDeep.id("kept_out_of_falls"));
    private static final TagKey<Block> KEPT_OUT_OF_LINKS = TagKey.create(Registries.BLOCK, VerdantDeep.id("kept_out_of_links"));
    // What falls when the block under it goes: in a disc, a way out for its water.
    private static final TagKey<Block> KEPT_OUT_OF_DISCS = TagKey.create(Registries.BLOCK, VerdantDeep.id("kept_out_of_discs"));
    // Vanilla's last feature of every overworld biome: snow on the top layer where it is cold, and ice on the water.
    private static final ResourceKey<ConfiguredFeature<?, ?>> FREEZE_TOP_LAYER =
            ResourceKey.create(Registries.CONFIGURED_FEATURE, ResourceLocation.withDefaultNamespace("freeze_top_layer"));

    private DiscGrower() {}

    public static void grow(WorldGenLevel level, ChunkAccess chunk, ChunkGenerator generator, StructureManager structures) {
        RavineFootprint footprint = ((RavineFootprintHolder) (Object) level.getLevel().getChunkSource().randomState()).verdantDeep$footprint();
        if (footprint == RavineFootprint.NONE) {
            return;
        }
        ChunkPos chunkPos = chunk.getPos();
        var draws = new WorldgenRandom(new XoroshiroRandomSource(level.getSeed() ^ SALT));
        long decorationSeed = draws.setDecorationSeed(level.getSeed() ^ SALT, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        // Vanilla grows a biome's trees and plants before it freezes the top layer, so snow lies on their crowns and plants
        // stand in it. Discs grow after all of vanilla's decoration, the freezing too, so the snow it laid on their ground is
        // taken off first and the top layer frozen again once they have grown.
        boolean thawed = thawDiscs(level, footprint, chunkPos);
        // A theme's own growth is its trees, and vanilla too grows a biome's trees before its grass: grass that came first
        // would hold the very blocks the trees start in. What is inherited then fills in around them.
        footprint.forEachGrowth(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), (x, y, z) -> skyOver(level, x, y, z),
                placing(level, generator, draws, "theme"));
        growInherited(level, generator, footprint, chunkPos, draws, decorationSeed);
        // Last of what grows, so that what hangs under a root finds a disc's trees already standing in its way.
        footprint.forEachRootGrowth(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), level.getMinBuildHeight(), level.getMaxBuildHeight(),
                placing(level, generator, draws, "root"));
        if (thawed) {
            freezeAgain(level, generator, chunkPos, draws);
        }
        footprint.forEachRockBandBlock(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), new RockBandPainter(level, structures, chunkPos));
        // Before the hole's own springs open, so that what the wall lets out is told apart from them.
        WallBowls.catchLeaks(level, footprint, chunkPos, draws);
        openSprings(level, generator, footprint, chunkPos, draws);
        mendDiscs(level, footprint, chunkPos, draws);
        keepFallsOpen(level, footprint, chunkPos);
        // After all that puts blocks in, so that a stem is whole again wherever the city or anything grown here took one out.
        StemFill.inLevel(footprint, level, chunkPos, draws);
        // Last, so that they are kept clear of whatever else stands on or below the wall.
        HangingPlantGrower.grow(level, footprint, chunkPos, draws);
        MistPools.place(level, footprint, chunkPos);
        keepLinksOpen(level, footprint, chunkPos);
    }

    // Like falls, walks need clearing again whenever a neighbouring chunk grows a tree or a curtain across them.
    private static void keepLinksOpen(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunk) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                footprint.forEachLinkColumn(chunk.getMinBlockX() + dx * 16, chunk.getMinBlockZ() + dz * 16, (floor, depth, stone, headroom) -> {
                    for (int i = 1; i <= headroom; i++) {
                        BlockPos p = floor.above(i);
                        BlockState state = level.getBlockState(p);
                        if (!state.isAir() && !state.hasBlockEntity() && state.is(KEPT_OUT_OF_LINKS)) {
                            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                });
            }
        }
    }

    /** Whether nothing but leaves stands over a block: the open sky, which is the sun on a surface shelf. */
    static boolean isUnderOpenSky(WorldGenLevel level, int x, int y, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) <= y;
    }

    // Filled as the heightmap judges what stands in a column: what blocks motion, or holds a fluid.
    private static DiscSkyTest.Sky skyOver(WorldGenLevel level, int x, int y, int z) {
        if (isUnderOpenSky(level, x, y, z)) {
            return DiscSkyTest.Sky.OPEN;
        }
        BlockState there = level.getBlockState(new BlockPos(x, y, z));
        return there.blocksMotion() || !there.getFluidState().isEmpty() ? DiscSkyTest.Sky.BURIED : DiscSkyTest.Sky.COVERED;
    }

    // Takes the snow off the ground of the discs in this chunk, and the snow off the grass under it; whether there was any.
    private static boolean thawDiscs(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunkPos) {
        var pos = new BlockPos.MutableBlockPos();
        boolean[] thawed = {false};
        footprint.forEachInheritingDisc(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), (inherits, plot) -> {
            for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
                for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                    OptionalInt ground = plot.groundAt(x, z);
                    if (ground.isEmpty() || !level.getBlockState(pos.set(x, ground.getAsInt(), z)).is(Blocks.SNOW)) {
                        continue;
                    }
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    BlockState under = level.getBlockState(pos.move(Direction.DOWN));
                    if (under.hasProperty(SnowyDirtBlock.SNOWY)) {
                        level.setBlock(pos, under.setValue(SnowyDirtBlock.SNOWY, false), Block.UPDATE_CLIENTS);
                    }
                    thawed[0] = true;
                }
            }
        });
        return thawed[0];
    }

    // The same feature vanilla froze the chunk with, which lays snow only where it is cold and finds none yet.
    private static void freezeAgain(WorldGenLevel level, ChunkGenerator generator, ChunkPos chunkPos, WorldgenRandom draws) {
        level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(FREEZE_TOP_LAYER).ifPresent(freeze ->
                freeze.value().place(level, generator, draws, new BlockPos(chunkPos.getMinBlockX(), level.getMinBuildHeight(), chunkPos.getMinBlockZ())));
    }

    /**
     * Gives a disc its own material back wherever this chunk's decoration left a loose block in it (see
     * {@code DiscBlocks.forEachToMend}). As with the falls below, the neighbours are looked at too, since vanilla's ores and
     * disks reach into them, so whichever chunk leaves gravel in a disc also takes it out.
     */
    private static void mendDiscs(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunkPos, WorldgenRandom draws) {
        var pos = new BlockPos.MutableBlockPos();
        DiscBlockTest loose = (x, y, z) -> level.getBlockState(pos.set(x, y, z)).is(KEPT_OUT_OF_DISCS);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkPos near = new ChunkPos(chunkPos.x + dx, chunkPos.z + dz);
                footprint.forEachDiscBlockToMend(near.getMinBlockX(), near.getMinBlockZ(), level.getMinBuildHeight(), level.getMaxBuildHeight(), loose,
                        (x, y, z, block) -> level.setBlock(pos.set(x, y, z), block.getState(draws, pos), Block.UPDATE_CLIENTS));
            }
        }
    }

    /**
     * Gives a fall's water back wherever growth has taken it. Nothing starts near a fall (see {@code DiscFalls}), but a crown
     * spreads further than that, and a single leaf in a drop stops the water there or a bush in a channel dams it. Growth
     * reaches into a chunk's neighbours, so their falls are looked at too: whichever chunk grows a block into a fall's water
     * also takes it out again, whatever order the chunks grow in.
     */
    private static void keepFallsOpen(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunkPos) {
        BlockState still = Blocks.WATER.defaultBlockState();
        BlockState falling = still.setValue(LiquidBlock.LEVEL, 8);
        var pos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkPos near = new ChunkPos(chunkPos.x + dx, chunkPos.z + dz);
                footprint.forEachFallWater(near.getMinBlockX(), near.getMinBlockZ(), new DiscFallSink() {
                    @Override
                    public void accept(int x, int surface, int z, int depth, int cut, boolean lip) {
                        for (int below = 0; below < depth; below++) {
                            giveBack(level, pos.set(x, surface - below, z), still);
                        }
                    }

                    @Override
                    public void flow(int x, int z, int top, int bottom) {
                        for (int y = top; y >= bottom; y--) {
                            giveBack(level, pos.set(x, y, z), falling);
                        }
                    }
                });
            }
        }
    }

    private static void giveBack(WorldGenLevel level, BlockPos.MutableBlockPos pos, BlockState water) {
        if (level.isOutsideBuildHeight(pos)) {
            return;
        }
        // The tag holds water too, as what trees may replace does.
        BlockState there = level.getBlockState(pos);
        if (there.is(KEPT_OUT_OF_FALLS) && !there.is(Blocks.WATER)) {
            level.setBlock(pos, water, Block.UPDATE_CLIENTS);
            // As the painter does for the water it lays: the game runs it when the chunk comes alive.
            level.getChunk(pos).markPosForPostprocessing(pos);
        }
    }

    // A spring is a feature given a block in the wall behind a disc. The wall is whatever the terrain left there, so the
    // feature is the judge of whether a place will do, and the places reckoned for it are tried until one does.
    private static void openSprings(WorldGenLevel level, ChunkGenerator generator, RavineFootprint footprint, ChunkPos chunkPos, WorldgenRandom draws) {
        Registry<ConfiguredFeature<?, ?>> features = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        footprint.forEachSpring(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), new DiscSpringSink() {
            private Optional<Holder.Reference<ConfiguredFeature<?, ?>>> spring = Optional.empty();
            private boolean open;

            @Override
            public void begin(ResourceKey<ConfiguredFeature<?, ?>> feature) {
                spring = features.getHolder(feature);
                open = false;
            }

            @Override
            public void tryAt(int x, int y, int z) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!open && spring.isPresent() && !level.isOutsideBuildHeight(pos)) {
                    open = spring.get().value().place(level, generator, draws, pos);
                }
            }
        });
    }

    // The parent biome's features, read now: the list is whatever the parent has after other mods have changed it.
    private static void growInherited(
            WorldGenLevel level, ChunkGenerator generator, RavineFootprint footprint, ChunkPos chunkPos, WorldgenRandom draws, long decorationSeed) {
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        // Vanilla starts every feature of a chunk from its lowest corner and lets the feature's own rules spread it out.
        BlockPos origin = new BlockPos(chunkPos.getMinBlockX(), level.getMinBuildHeight(), chunkPos.getMinBlockZ());
        int[] plots = {0};
        footprint.forEachInheritingDisc(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), (inherits, plot) -> {
            int plotIndex = plots[0]++;
            Optional<Holder.Reference<Biome>> parent = biomes.getHolder(inherits.biome());
            if (parent.isEmpty()) {
                return;
            }
            List<HolderSet<PlacedFeature>> byStage = parent.get().value().getGenerationSettings().features();
            for (GenerationStep.Decoration stage : inherits.stages()) {
                if (stage.ordinal() >= byStage.size()) {
                    continue;
                }
                int featureIndex = 0;
                for (Holder<PlacedFeature> feature : byStage.get(stage.ordinal())) {
                    featureIndex++;
                    if (feature.unwrapKey().filter(inherits.withoutFeatures()::contains).isPresent()) {
                        continue;
                    }
                    draws.setFeatureSeed(decorationSeed, plotIndex * FEATURES_PER_PLOT + featureIndex, stage.ordinal());
                    try {
                        placeOnPlot(feature.value(), level, generator, draws, origin, plot);
                    } catch (RuntimeException e) {
                        // These features were written for open ground, some by other mods, and one may not cope with a
                        // disc. It is left out of this chunk, since an exception here would stop the chunk generating at all.
                        VerdantDeep.LOGGER.error(
                                "Feature {} inherited from {} failed on a disc in chunk {} and is left out there: {}",
                                feature.unwrapKey().map(key -> key.location().toString()).orElse("(unnamed)"), inherits.biome().location(), chunkPos, e.toString());
                        VerdantDeep.LOGGER.debug("The failure in full", e);
                    }
                }
            }
        });
    }

    /**
     * Runs a placed feature the way vanilla does, with two changes. Its placement rules ask a {@link DiscPlacementContext} for
     * the ground, so they find the disc. And where a rule asks whether the biome at the place lists the feature, the answer
     * is whether the place is this disc's: the disc's own biome lists nothing, which is what keeps other biomes' features off
     * it, so the usual question would turn away the very features the disc inherits.
     */
    private static void placeOnPlot(PlacedFeature placed, WorldGenLevel level, ChunkGenerator generator, WorldgenRandom draws, BlockPos origin, DiscPlot plot) {
        PlacementContext context = new DiscPlacementContext(level, generator, placed, plot);
        Stream<BlockPos> places = Stream.of(origin);
        for (PlacementModifier rule : placed.placement()) {
            places = rule instanceof BiomeFilter
                    ? places.filter(pos -> plot.owns(pos.getX(), pos.getY(), pos.getZ()))
                    : places.flatMap(pos -> rule.getPositions(context, draws, pos));
        }
        ConfiguredFeature<?, ?> feature = placed.feature().value();
        // Asked again at the end, since a feature with no biome rule of its own would otherwise land anywhere in the chunk.
        places.filter(pos -> plot.owns(pos.getX(), pos.getY(), pos.getZ())).forEach(pos -> {
            TreeAttempts attempt = TreeAttempts.before(level, feature, pos);
            boolean grew = feature.place(level, generator, draws, pos);
            if (attempt != null) {
                attempt.log("inherited", placed.feature().unwrapKey().map(key -> key.location().toString()).orElse("(unnamed)"), pos, grew ? "grew" : "refused");
            }
        });
    }

    // Places a feature where a disc's theme or a hole's roots grow one, if the place is still what it was reckoned to be.
    // What it grows for is named in the log of tree attempts.
    private static DiscGrowthSink placing(WorldGenLevel level, ChunkGenerator generator, WorldgenRandom draws, String from) {
        Registry<ConfiguredFeature<?, ?>> features = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        return (x, y, z, feature, on) -> {
            BlockPos pos = new BlockPos(x, y, z);
            if (level.isOutsideBuildHeight(pos)) {
                return;
            }
            features.getHolder(feature).ifPresent(found -> {
                TreeAttempts attempt = TreeAttempts.before(level, found.value(), pos);
                if (!isOnItsSurface(level, pos, on)) {
                    if (attempt != null) {
                        attempt.log(from, feature.location().toString(), pos, "not on its surface " + on.getSerializedName());
                    }
                    return;
                }
                boolean grew = found.value().place(level, generator, draws, pos);
                if (attempt != null) {
                    attempt.log(from, feature.location().toString(), pos, grew ? "grew" : "refused");
                }
            });
        };
    }

    // The place must be open and still be on the disc's own surface: another disc's platform or stem may have taken it, the
    // water of a pond is left out where something stands on the platform, and a rim inside the hole's wall has no open side.
    // Under a root it is the same question as under a disc: a root runs into the wall, a platform and the floor alike.
    private static boolean isOnItsSurface(WorldGenLevel level, BlockPos pos, DiscTheme.Surface on) {
        return switch (on) {
            case TOP -> level.isEmptyBlock(pos) && isSturdy(level, pos.below(), Direction.UP);
            case WATER -> level.getBlockState(pos).is(Blocks.WATER) && isSturdy(level, pos.below(), Direction.UP);
            case LAVA -> level.isEmptyBlock(pos) && level.getBlockState(pos.below()).is(Blocks.LAVA);
            case UNDERSIDE -> level.isEmptyBlock(pos) && isSturdy(level, pos.above(), Direction.DOWN);
            case RIM -> level.isEmptyBlock(pos)
                    && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> isSturdy(level, pos.relative(side), side.getOpposite()));
        };
    }

    private static boolean isSturdy(WorldGenLevel level, BlockPos pos, Direction face) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, face);
    }
}
