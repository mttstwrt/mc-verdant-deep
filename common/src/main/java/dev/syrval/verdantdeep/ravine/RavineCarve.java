package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Function;
import net.minecraft.resources.ResourceKey;
//? if <26.1 {
import net.minecraft.util.KeyDispatchDataCodec;
//?} else
//import net.minecraft.util.Interval;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;
//? if >=26.1 {
/*import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
*///?}
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Density function {@code verdant_deep:ravine_carve}: -1 inside the ravine volume, 1 outside, ramping across
 * {@code edge_falloff} blocks at the walls. Meant to be combined as {@code min(original, carve)}, so terrain outside
 * the ravine keeps its exact sign and therefore its blocks.
 *
 * <p>A cone (see {@link ConeSettings}) also has free-standing structures, which are rock where the original terrain may be
 * air (a cave, or above the surface), so {@code min} cannot make them. {@link #rock()} is a second function of the same type,
 * 1 inside those structures and -1 elsewhere, and the cone is combined as {@code max(min(original, carve), rock)}.
 *
 * <p>Vanilla wiring only hands the world seed to noise holders, so the carve is created unseeded by the codec and
 * re-created with the seed and the level's vertical bounds by the density hook ({@link #bind}); until then it is inert
 * and reads as solid everywhere.
 *
 * <p>The level's bounds are the floor every hole shares and the highest a hole's top may be. A cone whose top follows the
 * ground (see {@link RimSettings}) has a top of its own in each cell, so everything here works with the cell's own bounds
 * ({@link #boundsOf}).
 */
public final class RavineCarve implements /*? if <26.1 {*/ DensityFunction.SimpleFunction /*?} else {*/ /*DensityFunction *//*?}*/ {
    public static final MapCodec<RavineCarve> MAP_CODEC = RavineSettings.MAP_CODEC.xmap(RavineCarve::of, RavineCarve::settings);
    //? if <26.1
    private static final KeyDispatchDataCodec<RavineCarve> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    private static final double MIN_VALUE = -1;
    private static final double MAX_VALUE = 1;

    private static final double CAVERN_BIOME_MARGIN = 4;
    // One biome cell: enough for what stands on a disc's rim or hangs under it to be in the disc's biome.
    private static final double DISC_BIOME_MARGIN = 4;
    private static final int CHUNK_SIZE = 16;

    private final RavineSettings settings;
    private final long seed;
    // Null only for the unbound instance the codec produces.
    private final RavineBounds bounds;
    private final RavineSites sites;
    private final Output output;

    /** Which of a ravine's two functions an instance computes. */
    private enum Output { OPEN, ROCK }

    /** A cell that holds a hole in this level, and the heights that hole lies between. */
    private record Hole(RavineCell cell, RavineBounds bounds) {}

    private RavineCarve(RavineSettings settings, long seed, RavineBounds bounds, RavineSites sites, Output output) {
        this.settings = settings;
        this.seed = seed;
        this.bounds = bounds;
        this.sites = sites;
        this.output = output;
    }

    /** The carve of these settings as the codec makes it: unseeded, and inert until it is bound. */
    public static RavineCarve of(RavineSettings settings) {
        return new RavineCarve(settings, 0, null, new RavineSites(settings, null), Output.OPEN);
    }

    /** The ravine settings behind a datapack reference; fails loudly if the reference is not a ravine carve. */
    public static RavineSettings settingsOf(DensityFunction function) {
        if (function instanceof RavineCarve carve) {
            return carve.settings;
        }
        throw new IllegalStateException("Expected an verdant_deep:ravine_carve density function but got " + function);
    }

    public RavineCarve bind(long seed, RavineBounds bounds) {
        return new RavineCarve(settings, seed, bounds, new RavineSites(settings, bounds), Output.OPEN);
    }

    /**
     * The rock this ravine adds back, which only a cone has: 1 inside its structures, -1 elsewhere. Shares what this carve
     * knows of each cell.
     */
    public RavineCarve rock() {
        return new RavineCarve(settings, seed, bounds, sites, Output.ROCK);
    }

    public RavineSettings settings() {
        return settings;
    }

    public long seed() {
        return seed;
    }

    /** The level's bounds: the floor of every hole, and the highest a hole's top may be. */
    public RavineBounds bounds() {
        return bounds;
    }

    /** Only cells whose sample columns all pass {@code check} hold a ravine. Called once, before any chunk is built. */
    public void restrictToLand(LandCheck check) {
        sites.restrictToLand(check);
    }

    /**
     * A cone whose top follows the ground reads the ground from {@code ground}, and holds no hole where that is too near
     * {@code seaLevel}. Called once, before any chunk is built.
     */
    public void followGround(SurfaceProbe ground, int seaLevel) {
        sites.followGround(ground, seaLevel);
    }

    /** Themes kept to natural biomes read them from {@code biomes}; until then none is ruled out. Called once, before any chunk is built. */
    public void readBiomes(NaturalBiomes biomes) {
        sites.readBiomes(biomes);
    }

    /**
     * The ruins on this ravine's discs are made of {@code pieces}; until then there are none. Called once, before any chunk is
     * built.
     */
    public void furnishRuins(RuinPieces pieces) {
        sites.furnishRuins(pieces);
    }

    /** Falls keep out of {@code buildings}; until then there are none. Called once, before any chunk is built. */
    public void keepClearOf(HoleBuildings buildings) {
        sites.keepClearOf(buildings);
    }

    /**
     * The heights the cell's hole lies between in this level, or empty if it holds none: the hash may place one, but not over
     * an ocean, nor where the ground is too near sea level for a top that follows it.
     */
    public Optional<RavineBounds> boundsOf(RavineCell cell) {
        return bounds == null ? Optional.empty() : sites.boundsOf(cell);
    }

    /**
     * The cell holding the column, packed as {@link #gasOfCell} takes it. Only arithmetic: whether the cell holds a hole is
     * not asked, since that can mean reading terrain.
     */
    public long cellKeyAt(int x, int z) {
        int size = settings.cellSize();
        return packCell(Math.floorDiv(x, size), Math.floorDiv(z, size));
    }

    /**
     * The gas of the hole in a cell from {@link #cellKeyAt}, or empty if the cell holds none. The first call for a cell works
     * its hole's discs and gas out, which may read terrain and take a while; any thread.
     */
    public Optional<RavineFootprint.HoleGasAt> gasOfCell(long cellKey) {
        return RavineCells.at(seed, settings, cellX(cellKey), cellZ(cellKey))
                .flatMap(cell -> boundsOf(cell).map(own -> new RavineFootprint.HoleGasAt(cell.centreX(), cell.centreZ(), sites.gasOf(cell, own))));
    }

    // Cells are at least 64 blocks, so 24 bits each way hold every cell of a 30 million block world.
    private static long packCell(long cellX, long cellZ) {
        return (cellX & 0xFFFFFFL) << 24 | (cellZ & 0xFFFFFFL);
    }

    // Each half sign-extended back from its 24 bits.
    private static long cellX(long key) {
        return key << 16 >> 40;
    }

    private static long cellZ(long key) {
        return key << 40 >> 40;
    }

    /** Whether the cell holds a ravine in this level. */
    public boolean isActive(RavineCell cell) {
        return boundsOf(cell).isPresent();
    }

    /**
     * What the hole of the cell containing {@code (x, z)} holds, with what each piece holds given by {@code held}; empty if the
     * cell has no hole in this level. Reads the discs the carve has already built for the cell.
     */
    public Optional<ChasmStats> statsAt(int x, int z, Function<RuinSite, ChasmStats.Containers> held) {
        return holeAt(x, z).map(hole -> ChasmStats.of(settings, discsOf(hole), held));
    }

    /** The discs of the hole whose cell holds {@code (x, z)}, in layout order, or none outside a hole. */
    public List<DiscSummary> discsAt(int x, int z) {
        return holeAt(x, z).map(hole -> {
            CellDiscs cellDiscs = discsOf(hole);
            List<Disc> discs = cellDiscs.layout().discs();
            List<DiscSummary> summaries = new ArrayList<>(discs.size());
            for (int i = 0; i < discs.size(); i++) {
                Disc disc = discs.get(i);
                String support = switch (disc.support()) {
                    case Disc.Support.Bracket bracket -> "bracket";
                    case Disc.Support.Standing standing -> "standing";
                    case Disc.Support.Hanging hanging -> "hanging";
                };
                DiscShape shape = settings.discs();
                Optional<DiscSummary.Stem> stem = disc.support() instanceof Disc.Support.Standing standing
                        ? Optional.of(new DiscSummary.Stem(shape.stemRadiusFor(disc.radius()),
                                (int) Math.ceil(Math.max(standing.bottom(), hole.bounds().floorY())),
                                standing.bottom() <= hole.bounds().floorY(), disc.bowl(), shape.floorThickness()))
                        : Optional.empty();
                summaries.add(new DiscSummary(hole.cell().centreX(), hole.cell().centreZ(), i, disc.x(), disc.z(), disc.floor(),
                        disc.radius(), ChasmStats.labelOf(settings, cellDiscs.themes().get(i)), support, stem));
            }
            return List.copyOf(summaries);
        }).orElse(List.of());
    }

    /** The falls of the hole whose cell holds {@code (x, z)}, each cascade's from its first down, or none outside a hole. */
    public List<FallSummary> fallsAt(int x, int z) {
        return holeAt(x, z).map(hole -> {
            List<DiscFalls.Fall> falls = discsOf(hole).falls().falls();
            List<FallSummary> summaries = new ArrayList<>(falls.size());
            for (int i = 0; i < falls.size(); i++) {
                DiscFalls.Fall fall = falls.get(i);
                // A cascade is listed as it is made, each fall straight after the one it is led on from.
                boolean goesOn = i + 1 < falls.size() && falls.get(i + 1).step() == fall.step() + 1;
                summaries.add(new FallSummary(hole.cell().centreX(), hole.cell().centreZ(), i, fall.from(), fall.onto(), fall.step(), fall.x(), fall.z(),
                        fall.level(), fall.level() - fall.drop() - 1, fall.width(), goesOn ? OptionalInt.of(i + 1) : OptionalInt.empty()));
            }
            return List.copyOf(summaries);
        }).orElse(List.of());
    }

    /** The boxes of the buildings the falls of the hole whose cell holds {@code (x, z)} keep out of, or none outside a hole. */
    public List<BoundingBox> buildingsAt(int x, int z) {
        return holeAt(x, z).map(hole -> sites.buildingsOf(hole.cell())).orElse(List.of());
    }

    private Optional<Hole> holeAt(int x, int z) {
        return RavineCells.containing(seed, settings, x, z).flatMap(cell -> boundsOf(cell).map(own -> new Hole(cell, own)));
    }

    /** Whether the column at {@code (x, z)} is within reach of an active ravine's cell centre. */
    public boolean isInFootprint(int x, int z) {
        return holeAt(x, z)
                .filter(hole -> hole.cell().distanceToCentre(x, z) <= settings.maxReach())
                .isPresent();
    }

    /**
     * How far down its hole a point is, 0 at the mouth's height to 1 at the floor, or empty if the point is not in the hole's
     * open air, its discs' domes or within {@code margin} blocks of them.
     */
    public OptionalDouble depthShareIn(int x, int y, int z, double margin) {
        Optional<Hole> found = holeAt(x, z);
        if (found.isEmpty()) {
            return OptionalDouble.empty();
        }
        Hole hole = found.get();
        double distance = RavineShape.signedDistance(settings, hole.bounds(), hole.cell(), discsOf(hole).layout(), x, y, z);
        if (distance > margin) {
            return OptionalDouble.empty();
        }
        double floor = hole.bounds().floorY();
        return OptionalDouble.of(Math.clamp((hole.bounds().topY() - y) / (hole.bounds().topY() - floor), 0, 1));
    }

    /**
     * How far down its hole a point is measured from the mouth's edge on the point's own side, 0 at that edge to 1 at the floor,
     * or empty if the point is less than {@code below} blocks under the edge or outside the hole's open air and its discs' domes
     * by more than {@code margin}. Points supported by a surface shelf are excluded, including below the uphill lip.
     */
    public OptionalDouble interiorRimDepthShareIn(int x, int y, int z, double below, double margin) {
        Optional<Hole> found = holeAt(x, z);
        if (found.isEmpty()) {
            return OptionalDouble.empty();
        }
        Hole hole = found.get();
        double edge = hole.bounds().edgeAt(x - hole.cell().centreX(), z - hole.cell().centreZ());
        if (y > edge - below) {
            return OptionalDouble.empty();
        }
        CellDiscs discs = discsOf(hole);
        if (discs.hasSurfaceGroundAt(settings.discs(), x, y - 1, z)) {
            return OptionalDouble.empty();
        }
        double distance = RavineShape.signedDistance(settings, hole.bounds(), hole.cell(), discs.layout(), x, y, z);
        if (distance > margin) {
            return OptionalDouble.empty();
        }
        double floor = hole.bounds().floorY();
        return OptionalDouble.of(Math.clamp((edge - y) / (edge - floor), 0, 1));
    }

    /**
     * Whether a point in a hole is at the bottom: in the cavern or the city on its floor (under halfway up from the lowest layer
     * of discs to the next), or in the space of a disc of the lowest layer or of a rider standing on one. False outside every
     * hole and in holes without a cone.
     */
    public boolean atOrBelowLowestLayer(int x, int y, int z) {
        if (settings.cone().isEmpty()) {
            return false;
        }
        Optional<Hole> found = holeAt(x, z);
        if (found.isEmpty()) {
            return false;
        }
        if (y <= ConeDiscLayout.lowestLayerTop(settings, settings.cone().get(), found.get().bounds())) {
            return true;
        }
        CellDiscs discs = discsOf(found.get());
        OptionalInt owner = discs.ownerAt(settings.discs(), x, y, z, DISC_BIOME_MARGIN);
        return owner.isPresent() && discs.layout().isLowest(discs.layout().discs().get(owner.getAsInt()));
    }

    /** Whether a point is in the cavern's biome volume: the dome plus a margin around its surfaces. */
    public boolean isCavern(int x, int y, int z) {
        return holeAt(x, z)
                .filter(hole -> RavineShape.cavernContains(settings, hole.bounds(), hole.cell(), x, y, z, CAVERN_BIOME_MARGIN))
                .isPresent();
    }

    /**
     * Calls {@code sink} with every block that takes a disc's material in the chunk whose lowest corner is {@code (minX, minZ)},
     * between {@code minY} and {@code maxY} (exclusive). See {@link DiscBlocks}.
     */
    public void forEachDiscBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
        if (settings.discThemes().isEmpty()) {
            return;
        }
        // A cell is a whole number of chunks, so the chunk's corner is in the same cell as the rest of it.
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEach(settings, hole.bounds(), hole.cell(), discsOf(hole), minX, minZ, minY, maxY, sink));
    }

    /** See {@link RavineFootprint#forEachStemBlock} and {@link DiscBlocks#forEachStemBlock}. */
    void forEachStemBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
        if (settings.cone().isEmpty() || settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEachStemBlock(settings, settings.cone().get(),
                hole.bounds(), hole.cell(), discsOf(hole), minX, minZ, minY, maxY, sink));
    }

    /** See {@link RavineFootprint#forEachStemFoot} and {@link DiscBlocks#forEachStemFoot}. */
    void forEachStemFoot(int minX, int minZ, StemFootSink sink) {
        if (settings.cone().isEmpty() || settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEachStemFoot(settings, settings.cone().get(),
                hole.bounds(), hole.cell(), discsOf(hole), minX, minZ, sink));
    }

    boolean standingStemAt(int x, int y, int z) {
        if (settings.cone().isEmpty() || settings.discThemes().isEmpty()) {
            return false;
        }
        return holeAt(x, z).filter(hole -> DiscBlocks.standingStemAt(settings, settings.cone().get(), hole.bounds(), hole.cell(),
                discsOf(hole).layout(), x, y, z)).isPresent();
    }

    /** See {@link RavineFootprint#forEachDiscBlockToMend} and {@link DiscBlocks#forEachToMend}. */
    public void forEachDiscBlockToMend(int minX, int minZ, int minY, int maxY, DiscBlockTest loose, DiscBlockSink sink) {
        if (settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEachToMend(settings, hole.bounds(), hole.cell(), discsOf(hole), minX, minZ, minY, maxY, loose, sink));
    }

    /** Calls {@code sink} with every column where a disc holds water in the chunk whose lowest corner is {@code (minX, minZ)}. */
    public void forEachDiscWater(int minX, int minZ, DiscWaterSink sink) {
        if (settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEachWater(hole.cell(), discsOf(hole), minX, minZ, sink));
    }

    /**
     * Calls {@code sink} with every block of ground that stands over a disc's platform in the chunk whose lowest corner is
     * {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive). See {@link DiscGround}.
     */
    public void forEachMoundBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
        if (settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEachMound(discsOf(hole), minX, minZ, minY, maxY, sink));
    }

    /** Calls {@code sink} with every column where a fall's still water lies in the chunk whose lowest corner is {@code (minX, minZ)}. */
    public void forEachFallWater(int minX, int minZ, DiscFallSink sink) {
        if (settings.falls().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscBlocks.forEachFallWater(discsOf(hole), minX, minZ, sink));
    }

    /**
     * Calls {@code sink} with every spring whose first place is in the chunk whose lowest corner is {@code (minX, minZ)}: the
     * feature that makes it, and the places in the wall to try it at, in order. See {@link DiscFalls}.
     */
    public void forEachSpring(int minX, int minZ, DiscSpringSink sink) {
        Optional<FallSettings.Springs> springs = settings.falls().flatMap(FallSettings::springs);
        if (springs.isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> discsOf(hole).falls().forEachSpring(minX, minZ, spring -> {
            sink.begin(springs.get().feature());
            spring.tries().forEach(place -> sink.tryAt(place.x(), place.y(), place.z()));
        }));
    }

    /** The bowls that catch what the wall of the hole whose cell holds {@code (x, z)} lets out, if the hole has a wall that does. */
    public Optional<WallBowlSettings> wallBowlsAt(int x, int z) {
        return settings.dressing().wallBowls().filter(found -> holeAt(x, z).isPresent());
    }

    /**
     * Whether a block is the terrain's own and not this hole's: outside its open air and away from its discs' rock and its
     * falls, so that fluid there is the terrain's and not a pond or a fall the hole made.
     */
    public boolean isTerrainAt(int x, int y, int z) {
        return isTerrainAt(x, y, z, (disc, px, py, pz) -> disc.rockDistance(settings.discs(), px + 0.5, py + 0.5, pz + 0.5) <= 1);
    }

    /**
     * Whether fluid at a block is the terrain's own and not this hole's: outside its open air and its falls, and not in a disc's
     * platform, where its ponds take the place of the top. Water of the terrain's lying against a disc's underside is the
     * terrain's, and runs out like any other; so is water where a stem would pass through the terrain, which the stem is not
     * painted over (see {@code DiscBlocks}).
     */
    public boolean isTerrainFluidAt(int x, int y, int z) {
        return isTerrainAt(x, y, z, (disc, px, py, pz) -> disc.pointAt(settings.discs(), px, py, pz).orElse(null) instanceof DiscPoint.Platform);
    }

    private interface DiscClaim {
        boolean claims(Disc disc, int x, int y, int z);
    }

    private boolean isTerrainAt(int x, int y, int z, DiscClaim claim) {
        if (valueAt(x, y, z) <= 0) {
            return false;
        }
        Optional<Hole> found = holeAt(x, z);
        if (found.isEmpty()) {
            return true;
        }
        CellDiscs cellDiscs = discsOf(found.get());
        if (cellDiscs.falls().isNear(x, y, z)) {
            return false;
        }
        for (Disc disc : cellDiscs.layout().near(x, z)) {
            if (claim.claims(disc, x, y, z)) {
                return false;
            }
        }
        return true;
    }

    /**
     * How far a block is from what a hole's leaks must keep off, up to {@code cap}: the rock of a disc, the wood of a root, the
     * water of a fall (0 in or by one). {@code cap} where the column has no hole.
     */
    public double clearanceAt(int x, int y, int z, double cap) {
        Optional<Hole> found = holeAt(x, z);
        if (found.isEmpty()) {
            return cap;
        }
        CellDiscs cellDiscs = discsOf(found.get());
        if (cellDiscs.falls().isNear(x, y, z)) {
            return 0;
        }
        double nearest = cellDiscs.roots().surfaceDistance(x + 0.5, y + 0.5, z + 0.5, cap);
        for (Disc disc : cellDiscs.layout().near(x, z)) {
            nearest = Math.min(nearest, disc.rockDistance(settings.discs(), x + 0.5, y + 0.5, z + 0.5));
        }
        return Math.clamp(nearest, 0, cap);
    }

    /**
     * Calls {@code sink} with every block that is root in the chunk whose lowest corner is {@code (minX, minZ)}, between
     * {@code minY} and {@code maxY} (exclusive). See {@link RootBlocks}.
     */
    public void forEachRootBlock(int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
        if (settings.roots().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> RootBlocks.forEach(settings, hole.cell(), discsOf(hole), minX, minZ, minY, maxY, sink));
    }

    /**
     * Calls {@code sink} with every place under a root where the roots grow something in the chunk whose lowest corner is
     * {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive). See {@link RootBlocks#forEachGrowth}.
     */
    public void forEachRootGrowth(int minX, int minZ, int minY, int maxY, DiscGrowthSink sink) {
        if (settings.roots().isEmpty() || settings.roots().get().growth().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> RootBlocks.forEachGrowth(settings, hole.cell(), discsOf(hole), minX, minZ, minY, maxY, sink));
    }

    /**
     * Calls {@code sink} with every place where a disc's theme grows something in the chunk whose lowest corner is
     * {@code (minX, minZ)}, asking {@code sky} what stands over a block. See {@link DiscGrowth}.
     */
    public void forEachGrowth(int minX, int minZ, DiscSkyTest sky, DiscGrowthSink sink) {
        if (settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> DiscGrowth.forEach(settings, hole.cell(), discsOf(hole), minX, minZ, sky, sink));
    }

    /**
     * The ruins or the troves whose middle is in the chunk whose lowest corner is {@code (minX, minZ)}. See
     * {@link DiscRuinSites}. Structure starts are asked for in every chunk of a level, so a chunk out of the hole's reach is
     * answered without building the hole's discs.
     */
    public List<RuinSite> sitesIn(DiscSites which, int minX, int minZ) {
        if (settings.discThemes().stream().allMatch(theme -> which.of(theme).isEmpty())) {
            return List.of();
        }
        return holeAt(minX, minZ)
                .filter(hole -> hole.cell().distanceToCentre(minX + CHUNK_SIZE / 2.0, minZ + CHUNK_SIZE / 2.0) <= settings.maxReach() + CHUNK_SIZE)
                .map(hole -> discsOf(hole).sites(which).stream()
                        .filter(site -> site.x() >= minX && site.x() < minX + CHUNK_SIZE && site.z() >= minZ && site.z() < minZ + CHUNK_SIZE)
                        .toList())
                .orElse(List.of());
    }

    Optional<DiscPalette> bowlPaletteAt(int x, int y, int z) {
        Optional<Hole> hole = holeAt(x, z);
        if (hole.isEmpty()) {
            return Optional.empty();
        }
        CellDiscs cell = discsOf(hole.get());
        List<Disc> discs = cell.layout().discs();
        DiscPalette nearest = null;
        double best = 40 * 40;
        for (int i = 0; i < discs.size(); i++) {
            DiscPalette palette = cell.themes().get(i).map(DiscTheme::palette).orElse(null);
            Disc disc = discs.get(i);
            double fromAxis = Math.hypot(x - disc.x(), z - disc.z());
            double across = Math.max(0, fromAxis - disc.radius());
            double height = y - disc.topAt(Math.min(fromAxis, disc.radius()));
            double distance = across * across + height * height;
            if (distance < best) {
                best = distance;
                nearest = palette;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /**
     * The biome of the disc a point belongs to (see {@link CellDiscs#ownerAt}), if there is one: the point is in the disc's
     * dome or platform, or within a margin of them.
     */
    public Optional<ResourceKey<Biome>> discBiomeAt(int x, int y, int z) {
        if (settings.discThemes().isEmpty()) {
            return Optional.empty();
        }
        Optional<Hole> hole = holeAt(x, z).filter(h -> h.cell().distanceToCentre(x, z) <= settings.maxReach() + DISC_BIOME_MARGIN);
        if (hole.isEmpty()) {
            return Optional.empty();
        }
        CellDiscs cellDiscs = discsOf(hole.get());
        OptionalInt owner = cellDiscs.ownerAt(settings.discs(), x, y, z, DISC_BIOME_MARGIN);
        return owner.isPresent() ? cellDiscs.themes().get(owner.getAsInt()).flatMap(DiscTheme::biome) : Optional.empty();
    }

    /**
     * Calls {@code sink} with every disc whose theme inherits a biome's features and whose space reaches into the chunk whose
     * lowest corner is {@code (minX, minZ)}, as a plot to grow those features on.
     */
    public void forEachInheritingDisc(int minX, int minZ, DiscPlotSink sink) {
        if (settings.discThemes().isEmpty()) {
            return;
        }
        holeAt(minX, minZ).ifPresent(hole -> {
            CellDiscs cellDiscs = discsOf(hole);
            List<Disc> all = cellDiscs.layout().discs();
            for (int i = 0; i < all.size(); i++) {
                Disc disc = all.get(i);
                double reach = disc.radius() + DISC_BIOME_MARGIN;
                boolean inChunk = disc.x() + reach >= minX && disc.x() - reach <= minX + 15 && disc.z() + reach >= minZ && disc.z() - reach <= minZ + 15;
                Optional<DiscTheme.Inherits> inherits = cellDiscs.themes().get(i).flatMap(DiscTheme::inherits);
                if (inChunk && inherits.isPresent()) {
                    sink.accept(inherits.get(), new Plot(cellDiscs, i));
                }
            }
        });
    }

    private final class Plot implements DiscPlot {
        private final CellDiscs cellDiscs;
        private final int index;
        private final Disc disc;

        Plot(CellDiscs cellDiscs, int index) {
            this.cellDiscs = cellDiscs;
            this.index = index;
            this.disc = cellDiscs.layout().discs().get(index);
        }

        @Override
        public OptionalInt groundAt(int x, int z) {
            double fromAxis = Math.hypot(x - disc.x(), z - disc.z());
            return fromAxis < disc.radius() ? OptionalInt.of(cellDiscs.grounds().get(index).topBlockAt(x, z) + 1) : OptionalInt.empty();
        }

        @Override
        public boolean owns(int x, int y, int z) {
            OptionalInt owner = cellDiscs.ownerAt(settings.discs(), x, y, z, DISC_BIOME_MARGIN);
            return owner.isPresent() && owner.getAsInt() == index;
        }
    }

    private CellDiscs discsOf(Hole hole) {
        return sites.discsOf(hole.cell(), hole.bounds());
    }

    /** This function at a block: -1 to 1, open air where it is not above 0. */
    public double valueAt(int x, int y, int z) {
        Optional<Hole> hole = holeAt(x, z);
        return hole.isEmpty() ? nothing() : valueIn(hole.get(), discsOf(hole.get()).layout(), x, y, z);
    }

    private double valueIn(Hole hole, DiscLayout layout, int x, int y, int z) {
        double distance = output == Output.ROCK
                ? RavineShape.rockDistance(settings, hole.bounds(), hole.cell(), layout, x, y, z)
                : RavineShape.signedDistance(settings, hole.bounds(), hole.cell(), layout, x, y, z);
        return Math.clamp((output == Output.ROCK ? -distance : distance) / settings.edgeFalloff(), MIN_VALUE, MAX_VALUE);
    }

    // The value where the function has no say: solid for the carve, no added rock for the rock function.
    private double nothing() {
        return output == Output.ROCK ? MIN_VALUE : MAX_VALUE;
    }

    //? if <26.1 {
    @Override
    public double compute(FunctionContext context) {
        return valueAt(context.blockX(), context.blockY(), context.blockZ());
    }

    @Override
    public double minValue() {
        return MIN_VALUE;
    }

    @Override
    public double maxValue() {
        return MAX_VALUE;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
    //?} else {
    /*@Override
    public DensitySampler compileSampler(DensityFunction.CompileContext context) {
        return new Sampler();
    }

    @Override
    public DensityFunction rewriteChildren(DfRewriteRule rule) {
        return this;
    }

    @Override
    public Interval range() {
        return Interval.of((float) MIN_VALUE, (float) MAX_VALUE);
    }

    @Override
    public int domainAxes() {
        return ALL_AXES;
    }

    @Override
    public MapCodec<RavineCarve> codec() {
        return MAP_CODEC;
    }

    private final class Sampler implements DensitySampler {
        // The noise fill asks for a chunk at once, a column after another, so a column's hole is looked up once for all of it.
        @Override
        public void sampleVolume(SamplerContext context, DensityBuffer output, DensityVolume volume) {
            int index = 0;
            for (int x = 0; x < volume.sizeX(); x++) {
                for (int z = 0; z < volume.sizeZ(); z++) {
                    int blockX = volume.blockX(x);
                    int blockZ = volume.blockZ(z);
                    Optional<Hole> hole = holeAt(blockX, blockZ);
                    if (hole.isEmpty()) {
                        output.setRange(index, volume.sizeY(), (float) nothing());
                        index += volume.sizeY();
                        continue;
                    }
                    DiscLayout layout = discsOf(hole.get()).layout();
                    for (int y = 0; y < volume.sizeY(); y++) {
                        output.set(index++, (float) valueIn(hole.get(), layout, blockX, volume.blockY(y), blockZ));
                    }
                }
            }
        }

        @Override
        public float sampleValue(SamplerContext context, int x, int y, int z) {
            return (float) valueAt(x, y, z);
        }
    }
    *///?}
}
