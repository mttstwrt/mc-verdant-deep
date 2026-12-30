package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** What a level's ravines do to the world around them, as seen by noise fill, biome assignment, disc materials, roots, growth and structures. */
public interface RavineFootprint {
    RavineFootprint NONE = new RavineFootprint() {
        @Override
        public boolean contains(int x, int z) {
            return false;
        }

        @Override
        public boolean isOpen(DensityFunction.FunctionContext context) {
            return false;
        }

        @Override
        public Optional<Holder<Biome>> biomeAt(int x, int y, int z) {
            return Optional.empty();
        }

        @Override
        public Optional<CurseSettings> curse() {
            return Optional.empty();
        }

        @Override
        public OptionalDouble depthShareIn(int x, int y, int z, double margin) {
            return OptionalDouble.empty();
        }

        @Override
        public OptionalDouble interiorRimDepthShareIn(int x, int y, int z, double below, double margin) {
            return OptionalDouble.empty();
        }

        @Override
        public boolean atOrBelowLowestLayer(int x, int y, int z) {
            return false;
        }

        @Override
        public void forEachDiscBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {}

        @Override
        public void forEachMoundBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {}

        @Override
        public void forEachDiscBlockToMend(int minX, int minZ, int minY, int maxY, DiscBlockTest loose, DiscBlockSink sink) {}

        @Override
        public void forEachDiscWater(int minX, int minZ, DiscWaterSink sink) {}

        @Override
        public void forEachFallWater(int minX, int minZ, DiscFallSink sink) {}

        @Override
        public void forEachSpring(int minX, int minZ, DiscSpringSink sink) {}

        @Override
        public void forEachRootBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {}

        @Override
        public void forEachGrowth(int minX, int minZ, DiscSkyTest sky, DiscGrowthSink sink) {}

        @Override
        public void forEachRootGrowth(int minX, int minZ, int minY, int maxY, DiscGrowthSink sink) {}

        @Override
        public void forEachInheritingDisc(int minX, int minZ, DiscPlotSink sink) {}

        @Override
        public List<RuinSite> sitesIn(DiscSites which, int minX, int minZ) {
            return List.of();
        }

        @Override
        public int carveCount() {
            return 0;
        }

        @Override
        public long cellKeyAt(int carve, int x, int z) {
            throw new IndexOutOfBoundsException(carve);
        }

        @Override
        public Optional<HoleGasAt> gasOfCell(int carve, long cellKey) {
            throw new IndexOutOfBoundsException(carve);
        }
    };

    /** Whether the column is touched by an active ravine, including wall noise and falloff. */
    boolean contains(int x, int z);

    /** Whether the point lies in the carved volume itself, as opposed to natural terrain next to it. */
    boolean isOpen(DensityFunction.FunctionContext context);

    /**
     * The biome a ravine gives this point in place of the level's own: that of the disc it belongs to, if the disc's theme has
     * one, or else the cavern's, if it is inside a cavern that has one configured.
     */
    Optional<Holder<Biome>> biomeAt(int x, int y, int z);

    /** The curse of descent the level's holes carry, if their settings have one. */
    Optional<CurseSettings> curse();

    /** How far down a hole a point is, 0 at its mouth to 1 at its floor, or empty if it is outside every hole by more than {@code margin}. */
    OptionalDouble depthShareIn(int x, int y, int z, double margin);

    /**
     * How far down a hole a point is, 0 at the mouth's edge on its side to 1 at the floor, or empty if it is less than
     * {@code below} blocks under that edge, outside every hole by more than {@code margin}, or on a surface shelf.
     */
    OptionalDouble interiorRimDepthShareIn(int x, int y, int z, double below, double margin);

    /**
     * Whether a point in a hole is no higher than the hole's lowest layer of discs: its cavern, the city on the cavern floor and
     * the lowest discs. False outside every hole.
     */
    boolean atOrBelowLowestLayer(int x, int y, int z);

    /**
     * Calls {@code sink} with every block that takes a disc's material in the chunk whose lowest corner is {@code (minX, minZ)},
     * between {@code minY} and {@code maxY} (exclusive).
     */
    void forEachDiscBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink);

    /**
     * Calls {@code sink} with every block of ground that stands over a disc's platform in the chunk whose lowest corner is
     * {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive). The blocks are for open air only.
     */
    void forEachMoundBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink);

    /**
     * Calls {@code sink} with every block of a disc, or of the ground over its platform, in the chunk whose lowest corner is
     * {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive), that {@code loose} picks out, with what it should
     * be. See {@link DiscBlocks#forEachToMend}.
     */
    void forEachDiscBlockToMend(int minX, int minZ, int minY, int maxY, DiscBlockTest loose, DiscBlockSink sink);

    /** Calls {@code sink} with every column where a disc holds water in the chunk whose lowest corner is {@code (minX, minZ)}. */
    void forEachDiscWater(int minX, int minZ, DiscWaterSink sink);

    /** Calls {@code sink} with every column where a fall's still water lies in the chunk whose lowest corner is {@code (minX, minZ)}. */
    void forEachFallWater(int minX, int minZ, DiscFallSink sink);

    /** Calls {@code sink} with every spring whose first place is in the chunk whose lowest corner is {@code (minX, minZ)}. */
    void forEachSpring(int minX, int minZ, DiscSpringSink sink);

    /**
     * Calls {@code sink} with every block that is one of a hole's roots in the chunk whose lowest corner is {@code (minX, minZ)},
     * between {@code minY} and {@code maxY} (exclusive).
     */
    void forEachRootBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink);

    /**
     * Calls {@code sink} with every place where a disc's theme grows something in the chunk whose lowest corner is
     * {@code (minX, minZ)}. {@code sky} tells what stands over a block, for the sun on a surface shelf (see {@link DiscLayout#sunAt}).
     */
    void forEachGrowth(int minX, int minZ, DiscSkyTest sky, DiscGrowthSink sink);

    /**
     * Calls {@code sink} with every place under a root where a hole's roots grow something in the chunk whose lowest corner is
     * {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive).
     */
    void forEachRootGrowth(int minX, int minZ, int minY, int maxY, DiscGrowthSink sink);

    /**
     * Calls {@code sink} with every disc whose theme inherits a biome's features and whose space reaches into the chunk whose
     * lowest corner is {@code (minX, minZ)}.
     */
    void forEachInheritingDisc(int minX, int minZ, DiscPlotSink sink);

    /** The pieces of one of the lists of sites with their middle in the chunk whose lowest corner is {@code (minX, minZ)}. */
    List<RuinSite> sitesIn(DiscSites which, int minX, int minZ);

    /** How many carves the level's ravines come from; each has its own grid of cells, at most one hole in each. */
    int carveCount();

    /**
     * The key of the cell of carve {@code carve} that holds the column, which tells that carve's cells apart. Arithmetic only,
     * whether or not the cell holds a hole, so it is cheap enough for every chunk that loads.
     */
    long cellKeyAt(int carve, int x, int z);

    /**
     * The gas of the hole in a cell of carve {@code carve}, by a key from {@link #cellKeyAt}, or empty where the cell holds
     * none. The first call for a cell works its hole's discs and gas out, which can read terrain: call it off the server
     * thread. Any thread.
     */
    Optional<HoleGasAt> gasOfCell(int carve, long cellKey);

    /**
     * What the hole of the cell containing {@code (x, z)} holds, with what each piece holds given by {@code held}; empty where
     * the cell has no hole.
     */
    default Optional<ChasmStats> statsAt(int x, int z, Function<RuinSite, ChasmStats.Containers> held) {
        return Optional.empty();
    }

    /**
     * Calls {@code sink} with every block of the standing stems, flare and all, in the chunk whose lowest corner is
     * {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive), with its material, whether or not the terrain
     * made it. The blocks are for filling what is open, such as a cave that crosses a stem in the hole's wall.
     */
    default void forEachStemBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {}

    /**
     * Calls {@code sink} with every block that is to be rock in and round the alcoves, shelves, ribs and overhangs of the hole's
     * wall, in the chunk whose lowest corner is {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive), whether
     * or not the terrain made it.
     */
    default void forEachWallLiningBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {}

    /** The wall positions in this chunk where a rock band can replace natural stone. */
    default void forEachRockBandBlock(int minX, int minZ, RockBand.Sink sink) {}

    /**
     * Calls {@code sink} with each column of the chunk whose lowest corner is {@code (minX, minZ)} where a plant is to hang from
     * the hole's wall below its rim. The place it hangs from is for the blocks to tell.
     */
    default void forEachHangingPlant(int minX, int minZ, HangingPlants.Sink sink) {}

    /**
     * Calls {@code sink} with each column of the chunk whose lowest corner is {@code (minX, minZ)} at a part of the rim whose
     * ground is too cold or dry for vines or glow berries to hang under it.
     */
    default void forEachHarshRimColumn(int minX, int minZ, HangingPlants.ColumnSink sink) {}

    /** Whether a block is in the dome of a disc (see {@link RavineCarve#isInDome}). */
    default boolean isInDome(int x, int y, int z) {
        return false;
    }

    /** Whether a block may hold one of those plants (see {@link RavineCarve#holdsPlantsAt}). */
    default boolean holdsPlantsAt(int x, int y, int z) {
        return false;
    }

    /** The rim of the hole whose cell holds {@code (x, z)} and what may hang under it, for an audit (see {@link RavineCarve#rimPlantsAt}). */
    default List<RimPlantSummary> rimPlantsAt(int x, int z) {
        return List.of();
    }

    /** Calls {@code sink} with each column of the chunk whose lowest corner is {@code (minX, minZ)} where a stem stands on the floor of the hole. */
    default void forEachStemFoot(int minX, int minZ, StemFootSink sink) {}

    /** Whether a block belongs to a standing stem, which a city template must leave to it, air and all. */
    default boolean standingStemAt(int x, int y, int z) {
        return false;
    }

    /** What the city of the hole whose cell holds {@code (x, z)} is laid out by, or empty where the cell has no hole with a cone. */
    default Optional<CityGround> cityGroundAt(int x, int z) {
        return Optional.empty();
    }

    /** Whether a block lies in the carved volume itself; see {@link #isOpen(DensityFunction.FunctionContext)}. */
    default boolean isOpen(int x, int y, int z) {
        return isOpen(new DensityFunction.SinglePointContext(x, y, z));
    }

    /**
     * Whether a block lies within a hole's edge falloff of its open air, so near the wall that a cave there may well open into
     * the hole. Includes the open air itself.
     */
    default boolean isNearOpen(int x, int y, int z) {
        return false;
    }

    /** The bowls that catch what the wall of the hole at {@code (x, z)} lets out of the terrain, if it has a wall that does. */
    default Optional<WallBowlSettings> wallBowlsAt(int x, int z) {
        return Optional.empty();
    }

    default List<BlockState> bowlPlantsAt(int x, int y, int z) {
        return List.of();
    }

    /** Whether a block is the terrain's own, outside every hole's open air, discs and falls (see {@link RavineCarve#isTerrainAt}). */
    default boolean isTerrainAt(int x, int y, int z) {
        return true;
    }

    /** Whether fluid at a block is the terrain's own and not a hole's pond or fall (see {@link RavineCarve#isTerrainFluidAt}). */
    default boolean isTerrainFluidAt(int x, int y, int z) {
        return true;
    }

    /** How far a block is from every disc's rock, root and fall, up to {@code cap} (see {@link RavineCarve#clearanceAt}). */
    default double clearanceAt(int x, int y, int z, double cap) {
        return cap;
    }

    /** The discs of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#discsAt}). */
    default List<DiscSummary> discsAt(int x, int z) {
        return List.of();
    }

    default List<DiscLink> linksAt(int x, int z) {
        return List.of();
    }

    @FunctionalInterface
    interface LinkSink {
        void accept(BlockPos floor, int depth, Optional<BlockStateProvider> stone, int headroom);
    }

    default void forEachLinkColumn(int minX, int minZ, LinkSink sink) {}

    /** The falls of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#fallsAt}). */
    default List<FallSummary> fallsAt(int x, int z) {
        return List.of();
    }

    /** The wild beehives of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#beehivesAt}). */
    default List<BeehiveSummary> beehivesAt(int x, int z) {
        return List.of();
    }

    /** The large shapes in the wall of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#wallShapesAt}). */
    default List<WallShapeSummary> wallShapesAt(int x, int z) {
        return List.of();
    }

    /** The ruins in the alcoves of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#wallRuinsAt}). */
    default List<WallRuinSummary> wallRuinsAt(int x, int z) {
        return List.of();
    }

    /** Whether the piece of a wall ruin placed from {@code corner} may have a block here (see {@link RavineCarve#holdsWallRuinAt}). */
    default boolean holdsWallRuinAt(BlockPos corner, int x, int y, int z) {
        return false;
    }

    /** The shapes in the slope of the entrance bowl of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#entranceShapesAt}). */
    default List<EntranceShapeSummary> entranceShapesAt(int x, int z) {
        return List.of();
    }

    /** The buildings of the hole whose cell holds {@code (x, z)}, for an audit (see {@link RavineCarve#buildingsAt}). */
    default List<BoundingBox> buildingsAt(int x, int z) {
        return List.of();
    }

    /** Whether a box reaches into a hole's central shaft (see {@link RavineCarve#reachesShaft}). */
    default boolean reachesShaft(BoundingBox box) {
        return false;
    }

    /** Whether a box meets a piece of a hole's city (see {@link RavineCarve#reachesCity}). */
    default boolean reachesCity(BoundingBox box) {
        return false;
    }

    /** The gas of one hole, and the column of the hole's middle, which its pulls draw gas towards. */
    record HoleGasAt(double x, double z, HoleGas gas, CellDiscs discs) {
        public int ground(int disc, int x, int z) {
            return discs.grounds().get(disc).topBlockAt(x, z);
        }

        /** Water can sit in a pool cut into the ground or a raised pond with its moss on top. */
        public int outletDistance(DiscBank bank, int x, int y, int z) {
            GasFog fog = bank.fog();
            double dx = x - fog.x();
            double dz = z - fog.z();
            if (dx * dx + dz * dz >= fog.bottomRadius() * fog.bottomRadius()) {
                return Integer.MAX_VALUE;
            }
            int above = y - ground(bank.disc(), x, z);
            return above >= -1 && above <= 2 ? Math.abs(above) : Integer.MAX_VALUE;
        }

        /** Whether a natural pool may stand there, clear of what else the hole has planned (see {@link PoolSites#isFree}). */
        public boolean freeForPool(int disc, int x, int z) {
            return PoolSites.isFree(discs, disc, x, z);
        }
    }

    /** One bound carve, the biome (if any) resolved for its cavern, and the biomes of its disc themes that exist in the level. */
    record Region(RavineCarve carve, Optional<Holder<Biome>> cavernBiome, Map<ResourceKey<Biome>, Holder<Biome>> discBiomes) {
        public Region {
            discBiomes = Map.copyOf(discBiomes);
        }
    }

    static RavineFootprint of(List<Region> regions) {
        List<Region> copy = List.copyOf(regions);
        if (copy.isEmpty()) {
            return NONE;
        }
        // These run for every open block or biome cell during generation, so avoid streams.
        return new RavineFootprint() {
            @Override
            public Optional<ChasmStats> statsAt(int x, int z, Function<RuinSite, ChasmStats.Containers> held) {
                for (Region region : copy) {
                    Optional<ChasmStats> stats = region.carve().statsAt(x, z, held);
                    if (stats.isPresent()) {
                        return stats;
                    }
                }
                return Optional.empty();
            }

            @Override
            public List<DiscSummary> discsAt(int x, int z) {
                for (Region region : copy) {
                    List<DiscSummary> discs = region.carve().discsAt(x, z);
                    if (!discs.isEmpty()) {
                        return discs;
                    }
                }
                return List.of();
            }

            @Override
            public List<DiscLink> linksAt(int x, int z) {
                for (Region region : copy) {
                    List<DiscLink> links = region.carve().linksAt(x, z);
                    if (!links.isEmpty()) {
                        return links;
                    }
                }
                return List.of();
            }

            @Override
            public void forEachLinkColumn(int minX, int minZ, LinkSink sink) {
                for (Region region : copy) {
                    region.carve().forEachLinkColumn(minX, minZ, sink);
                }
            }

            @Override
            public List<FallSummary> fallsAt(int x, int z) {
                for (Region region : copy) {
                    List<FallSummary> falls = region.carve().fallsAt(x, z);
                    if (!falls.isEmpty()) {
                        return falls;
                    }
                }
                return List.of();
            }

            @Override
            public List<BeehiveSummary> beehivesAt(int x, int z) {
                for (Region region : copy) {
                    List<BeehiveSummary> beehives = region.carve().beehivesAt(x, z);
                    if (!beehives.isEmpty()) {
                        return beehives;
                    }
                }
                return List.of();
            }

            @Override
            public List<WallRuinSummary> wallRuinsAt(int x, int z) {
                for (Region region : copy) {
                    List<WallRuinSummary> ruins = region.carve().wallRuinsAt(x, z);
                    if (!ruins.isEmpty()) {
                        return ruins;
                    }
                }
                return List.of();
            }

            @Override
            public boolean holdsWallRuinAt(BlockPos corner, int x, int y, int z) {
                for (Region region : copy) {
                    if (region.carve().holdsWallRuinAt(corner, x, y, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public List<WallShapeSummary> wallShapesAt(int x, int z) {
                for (Region region : copy) {
                    List<WallShapeSummary> shapes = region.carve().wallShapesAt(x, z);
                    if (!shapes.isEmpty()) {
                        return shapes;
                    }
                }
                return List.of();
            }

            @Override
            public List<EntranceShapeSummary> entranceShapesAt(int x, int z) {
                for (Region region : copy) {
                    List<EntranceShapeSummary> shapes = region.carve().entranceShapesAt(x, z);
                    if (!shapes.isEmpty()) {
                        return shapes;
                    }
                }
                return List.of();
            }

            @Override
            public List<BoundingBox> buildingsAt(int x, int z) {
                for (Region region : copy) {
                    List<BoundingBox> buildings = region.carve().buildingsAt(x, z);
                    if (!buildings.isEmpty()) {
                        return buildings;
                    }
                }
                return List.of();
            }

            @Override
            public boolean reachesShaft(BoundingBox box) {
                for (Region region : copy) {
                    if (region.carve().reachesShaft(box)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean reachesCity(BoundingBox box) {
                for (Region region : copy) {
                    if (region.carve().reachesCity(box)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean contains(int x, int z) {
                for (Region region : copy) {
                    if (region.carve().isInFootprint(x, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean isOpen(DensityFunction.FunctionContext context) {
                for (Region region : copy) {
                    if (region.carve().compute(context) <= 0) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean isNearOpen(int x, int y, int z) {
                var context = new DensityFunction.SinglePointContext(x, y, z);
                for (Region region : copy) {
                    // The carve rises from its open air to fully solid over the edge falloff.
                    if (region.carve().compute(context) < 1) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public Optional<WallBowlSettings> wallBowlsAt(int x, int z) {
                for (Region region : copy) {
                    Optional<WallBowlSettings> found = region.carve().wallBowlsAt(x, z);
                    if (found.isPresent()) {
                        return found;
                    }
                }
                return Optional.empty();
            }

            @Override
            public List<BlockState> bowlPlantsAt(int x, int y, int z) {
                for (Region region : copy) {
                    if (region.carve().wallBowlsAt(x, z).isPresent()) {
                        return region.carve().bowlPaletteAt(x, y, z).map(DiscPalette::bowlPlants).orElse(List.of());
                    }
                }
                return List.of();
            }

            @Override
            public boolean isTerrainAt(int x, int y, int z) {
                for (Region region : copy) {
                    if (!region.carve().isTerrainAt(x, y, z)) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            public boolean isTerrainFluidAt(int x, int y, int z) {
                for (Region region : copy) {
                    if (!region.carve().isTerrainFluidAt(x, y, z)) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            public double clearanceAt(int x, int y, int z, double cap) {
                double nearest = cap;
                for (Region region : copy) {
                    nearest = Math.min(nearest, region.carve().clearanceAt(x, y, z, cap));
                }
                return nearest;
            }

            @Override
            public Optional<Holder<Biome>> biomeAt(int x, int y, int z) {
                for (Region region : copy) {
                    // A disc standing in the cavern's airspace keeps its own biome there.
                    Optional<Holder<Biome>> disc = region.carve().discBiomeAt(x, y, z).map(region.discBiomes()::get);
                    if (disc.isPresent()) {
                        return disc;
                    }
                    if (region.cavernBiome().isPresent() && region.carve().isCavern(x, y, z)) {
                        return region.cavernBiome();
                    }
                }
                return Optional.empty();
            }

            @Override
            public Optional<CurseSettings> curse() {
                return copy.get(0).carve().settings().curse();
            }

            @Override
            public OptionalDouble depthShareIn(int x, int y, int z, double margin) {
                for (Region region : copy) {
                    OptionalDouble share = region.carve().depthShareIn(x, y, z, margin);
                    if (share.isPresent()) {
                        return share;
                    }
                }
                return OptionalDouble.empty();
            }

            @Override
            public OptionalDouble interiorRimDepthShareIn(int x, int y, int z, double below, double margin) {
                for (Region region : copy) {
                    OptionalDouble share = region.carve().interiorRimDepthShareIn(x, y, z, below, margin);
                    if (share.isPresent()) {
                        return share;
                    }
                }
                return OptionalDouble.empty();
            }

            @Override
            public boolean atOrBelowLowestLayer(int x, int y, int z) {
                for (Region region : copy) {
                    if (region.carve().atOrBelowLowestLayer(x, y, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void forEachDiscBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
                for (Region region : copy) {
                    region.carve().forEachDiscBlock(minX, minZ, minY, maxY, sink);
                }
            }

            @Override
            public void forEachStemBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
                for (Region region : copy) {
                    region.carve().forEachStemBlock(minX, minZ, minY, maxY, sink);
                }
            }

            @Override
            public void forEachWallLiningBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
                for (Region region : copy) {
                    region.carve().forEachWallLiningBlock(minX, minZ, minY, maxY, sink);
                }
            }

            @Override
            public void forEachRockBandBlock(int minX, int minZ, RockBand.Sink sink) {
                for (Region region : copy) {
                    region.carve().forEachRockBandBlock(minX, minZ, sink);
                }
            }

            @Override
            public void forEachHangingPlant(int minX, int minZ, HangingPlants.Sink sink) {
                for (Region region : copy) {
                    region.carve().forEachHangingPlant(minX, minZ, sink);
                }
            }

            @Override
            public void forEachHarshRimColumn(int minX, int minZ, HangingPlants.ColumnSink sink) {
                for (Region region : copy) {
                    region.carve().forEachHarshRimColumn(minX, minZ, sink);
                }
            }

            @Override
            public boolean isInDome(int x, int y, int z) {
                for (Region region : copy) {
                    if (region.carve().isInDome(x, y, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean holdsPlantsAt(int x, int y, int z) {
                for (Region region : copy) {
                    if (region.carve().holdsPlantsAt(x, y, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public List<RimPlantSummary> rimPlantsAt(int x, int z) {
                for (Region region : copy) {
                    List<RimPlantSummary> plants = region.carve().rimPlantsAt(x, z);
                    if (!plants.isEmpty()) {
                        return plants;
                    }
                }
                return List.of();
            }

            @Override
            public void forEachStemFoot(int minX, int minZ, StemFootSink sink) {
                for (Region region : copy) {
                    region.carve().forEachStemFoot(minX, minZ, sink);
                }
            }

            @Override
            public boolean standingStemAt(int x, int y, int z) {
                for (Region region : copy) {
                    if (region.carve().standingStemAt(x, y, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public Optional<CityGround> cityGroundAt(int x, int z) {
                for (Region region : copy) {
                    Optional<CityGround> ground = region.carve().cityGroundAt(x, z);
                    if (ground.isPresent()) {
                        return ground;
                    }
                }
                return Optional.empty();
            }

            @Override
            public void forEachMoundBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
                for (Region region : copy) {
                    region.carve().forEachMoundBlock(minX, minZ, minY, maxY, sink);
                }
            }

            @Override
            public void forEachDiscBlockToMend(int minX, int minZ, int minY, int maxY, DiscBlockTest loose, DiscBlockSink sink) {
                for (Region region : copy) {
                    region.carve().forEachDiscBlockToMend(minX, minZ, minY, maxY, loose, sink);
                }
            }

            @Override
            public void forEachDiscWater(int minX, int minZ, DiscWaterSink sink) {
                for (Region region : copy) {
                    region.carve().forEachDiscWater(minX, minZ, sink);
                }
            }

            @Override
            public void forEachFallWater(int minX, int minZ, DiscFallSink sink) {
                for (Region region : copy) {
                    region.carve().forEachFallWater(minX, minZ, sink);
                }
            }

            @Override
            public void forEachSpring(int minX, int minZ, DiscSpringSink sink) {
                for (Region region : copy) {
                    region.carve().forEachSpring(minX, minZ, sink);
                }
            }

            @Override
            public void forEachRootBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
                for (Region region : copy) {
                    region.carve().forEachRootBlock(minX, minZ, minY, maxY, sink);
                }
            }

            @Override
            public void forEachGrowth(int minX, int minZ, DiscSkyTest sky, DiscGrowthSink sink) {
                for (Region region : copy) {
                    region.carve().forEachGrowth(minX, minZ, sky, sink);
                }
            }

            @Override
            public void forEachRootGrowth(int minX, int minZ, int minY, int maxY, DiscGrowthSink sink) {
                for (Region region : copy) {
                    region.carve().forEachRootGrowth(minX, minZ, minY, maxY, sink);
                }
            }

            @Override
            public void forEachInheritingDisc(int minX, int minZ, DiscPlotSink sink) {
                for (Region region : copy) {
                    region.carve().forEachInheritingDisc(minX, minZ, sink);
                }
            }

            @Override
            public List<RuinSite> sitesIn(DiscSites which, int minX, int minZ) {
                var found = new ArrayList<RuinSite>();
                for (Region region : copy) {
                    found.addAll(region.carve().sitesIn(which, minX, minZ));
                }
                return found;
            }

            @Override
            public int carveCount() {
                return copy.size();
            }

            @Override
            public long cellKeyAt(int carve, int x, int z) {
                return copy.get(carve).carve().cellKeyAt(x, z);
            }

            @Override
            public Optional<HoleGasAt> gasOfCell(int carve, long cellKey) {
                return copy.get(carve).carve().gasOfCell(cellKey);
            }
        };
    }
}
