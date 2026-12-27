package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The falls of one hole (see {@link FallSettings}), found once for its cell and then only read.
 *
 * <p>A fall starts where a disc's own stream or pond comes up against the bank inside its rim. Surface gardens may instead
 * start with a pool on their open inner half and a channel led inward across the platform. Still water is led on from there
 * through the bank, at the same level, to the platform's last column, the lip. Discs of one layer at one floor run into one
 * another, a surface tier's shelves above all, and their platforms are then one ground: the water is led on across them to
 * where that ground ends, since a lip at its own disc's rim would only spill on to its neighbour. Its validated drop is
 * generated as falling water, and the game ticks both the drop and its source lip when their chunks come alive. It lands
 * in a pool on a lower disc, and from the pool it may be led on to that disc's rim and over again. A fall is only made where it
 * comes down on a disc's top with room for that pool: never on the hole's floor, a ruin, a root, a stem or the wall. Water from
 * above the lowest layer of discs never comes down on that layer, wherever it started. None of
 * its water, still or falling, goes through a building (see {@link HoleBuildings}), though it may run past beside one. A disc
 * whose theme has lava for water starts none and takes none, nor a spring. A disc whose theme needs a fall (see
 * {@link DiscWater#needsFall}) is given one first, if it can have one, besides the hole's count. Short cascades come last (see
 * {@link FallSettings.ShortCascades}), each on discs of its own.
 *
 * <p>All of a fall's water but what the game runs is water that cannot leave: every column of it has ground, or water of its
 * own level, on each side but a lip's open one, and a block of its platform under it. Ground that stands higher than the
 * water is cut down to it, by no more than leaves that block.
 */
final class DiscFalls {
    static final DiscFalls NONE = new DiscFalls(List.of(), List.of(), List.of(), List.of(), Set.of(), Set.of());
    // Level ground kept round a fall's water, for a bank to stand on, and clear of what a disc grows.
    static final double CLEAR = 2.5;
    // Round the column a fall comes down, from its head to where it lands, a disc grows nothing this far out, so that no crown
    // or bush is spread over the drop, into it or under it.
    static final double CLEAR_UNDER = 7;
    // Blocks up or down from a fall's water within which a place on a disc counts as beside it.
    private static final int BESIDE_IN_HEIGHT = 4;
    private static final int CHUNK_BITS = 4;
    private static final int HASH_BASE = 1_400_000;
    private static final int COUNT_DRAW = HASH_BASE;
    private static final int ORDER_DRAWS = HASH_BASE + 10;
    private static final int CURTAIN_DRAWS = HASH_BASE + 100_000;
    private static final int WIDTH_DRAWS = HASH_BASE + 200_000;
    private static final int CHAIN_DRAWS = HASH_BASE + 300_000;
    private static final int SPRING_COUNT_DRAW = HASH_BASE + 1;
    private static final int SPRING_DRAWS = HASH_BASE + 400_000;
    private static final int SHORT_COUNT_DRAW = HASH_BASE + 2;
    private static final int SHORT_CHAIN_DRAWS = HASH_BASE + 490_000;
    private static final int SHORT_WIDTH_DRAWS = HASH_BASE + 500_000;
    // A spring's draws: its place in the order, how far round from straight away from the hole's middle, and how high.
    private static final int DRAWS_A_SPRING = 3;
    // A spring comes out within this angle either way of straight away from the hole's middle.
    private static final double SPRING_ARC = 0.6;
    // The pool at a spring's foot is this far across from its middle, as much of that as lies on the disc.
    private static final double SPRING_POOL = 3;
    // A spring wants rock under it and an open side, so the wall it is in may lean in by no more than this for a block's rise.
    private static final double UPRIGHT = 0.5;
    private static final int[][] BESIDE = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    // A start is looked for every so many blocks along the inside of a bank.
    private static final double BETWEEN_STARTS = 2;
    // Dry ground kept inside the rim of a disc whose theme has no water of its own to say how much.
    private static final int BANK = 3;
    // A fall keeps this far from a root, so that it is not run down one.
    private static final double FROM_A_ROOT = 1.5;
    // The side of the cubes roots' knots are sorted into: over the thickest a root may be with that margin.
    private static final int ROOT_GRID = 18;
    // The ways a pool's water is tried towards the rim: straight for the middle of the hole, then more and more to each side.
    private static final double[] TURNS = {0, 0.45, -0.45, 0.9, -0.9, 1.4, -1.4};
    // A short cascade's water is tried every way, since what it is to land on may lie to any side: these too, further from the middle.
    private static final double[] TURNS_AWAY = {1.8, -1.8, 2.25, -2.25, 2.7, -2.7, Math.PI};

    /** One column of one disc. */
    private record Key(int disc, int x, int z) {}

    /**
     * One column of a fall's still water: the height of its top block, how deep it is, how many blocks of ground over it are
     * cleared away, and whether it is a lip, where the water leaves its disc.
     */
    record Column(int disc, int x, int z, int level, int depth, int cut, boolean lip) {}

    /**
     * One fall: the disc it leaves, the column it falls down and from what height, how wide its lip is, how many blocks of
     * open air it falls through, the disc it lands on, and how many falls came before it in its chain.
     */
    record Fall(int from, int x, int z, int level, int width, int drop, int onto, int step) {}

    /** A column of falling water, from its top block down to its last open block above the receiver. */
    record Flow(int x, int z, int top, int bottom) {}

    /** A place in the world. */
    record Place(int x, int y, int z) {}

    /**
     * One spring: the disc it is over, the places in the wall where it may be made, the first that takes it being the one, and
     * the column its water comes down on the disc, with the height of the pool there.
     */
    record Spring(int disc, List<Place> tries, int x, int z, int level) {
        Spring {
            tries = List.copyOf(tries);
        }
    }

    private final List<Column> columns;
    private final List<Fall> falls;
    private final List<Spring> springs;
    private final Set<Integer> dry;
    private final Map<Long, List<Flow>> flowsByChunk = new HashMap<>();
    private final Map<Long, List<Spring>> springsByChunk = new HashMap<>();
    private final Set<Long> springRock = new HashSet<>();
    private final Map<Long, List<Column>> byChunk = new HashMap<>();
    private final Set<Key> held = new HashSet<>();
    // The heights the falls' water spans near each column, by the column's place (see columnOf).
    private final Map<Long, List<InclusiveRange<Integer>>> near = new HashMap<>();
    private final Map<Integer, List<DiscGround.Flat>> clear = new HashMap<>();

    /**
     * {@code under} is each disc whose platform lies under a column of still water: the column's own and any other of its
     * layer that runs into it there, all of which are to keep their own water and ground out of it.
     */
    private DiscFalls(List<Column> columns, List<Fall> falls, List<Spring> springs, List<Flow> flows, Set<Key> under, Set<Integer> dry) {
        this.columns = List.copyOf(columns);
        this.falls = List.copyOf(falls);
        this.springs = List.copyOf(springs);
        this.dry = Set.copyOf(dry);
        for (Flow flow : flows) {
            flowsByChunk.computeIfAbsent(chunkOf(flow.x(), flow.z()), chunk -> new ArrayList<>()).add(flow);
            // Leaves take the place of water: a bush hung from the rim by the lip, or from a disc the drop passes, would cut it.
            keepClear(flow.x(), flow.z(), flow.bottom(), flow.top(), CLEAR_UNDER);
        }
        for (Spring spring : this.springs) {
            Place first = spring.tries().getFirst();
            springsByChunk.computeIfAbsent(chunkOf(first.x(), first.z()), chunk -> new ArrayList<>()).add(spring);
            keepClear(spring.x(), spring.z(), spring.level(), spring.level(), CLEAR_UNDER);
            for (Place place : spring.tries()) {
                long source = BlockPos.asLong(place.x(), place.y(), place.z());
                springRock.add(source);
                for (Direction side : Direction.values()) {
                    springRock.add(BlockPos.offset(source, side));
                }
            }
        }
        for (Column column : this.columns) {
            byChunk.computeIfAbsent(chunkOf(column.x(), column.z()), chunk -> new ArrayList<>()).add(column);
            keepClear(column.x(), column.z(), column.level(), column.level(), CLEAR);
        }
        for (Key key : under) {
            held.add(key);
            clear.computeIfAbsent(key.disc(), disc -> new ArrayList<>()).add(new DiscGround.Flat(key.x(), key.z(), CLEAR));
        }
    }

    private void keepClear(int x, int z, int bottom, int top, double radius) {
        int reach = (int) Math.ceil(radius);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (Math.hypot(dx, dz) <= radius) {
                    near.computeIfAbsent(columnOf(x + dx, z + dz), column -> new ArrayList<>()).add(new InclusiveRange<>(bottom, top));
                }
            }
        }
    }

    /**
     * The falls of a cell. A fall's water keeps out of {@code ruins}, the rounds of ground each disc's ruins stand on in the
     * layout's order, and out of the boxes of {@code buildings}.
     */
    static DiscFalls of(
            RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout, List<Optional<DiscTheme>> themes,
            List<DiscTraits> traits, List<List<DiscGround.Flat>> ruins, RootLayout roots, List<Optional<DiscTerraces.Plan>> terraces,
            List<BoundingBox> buildings) {
        if (settings.falls().isEmpty() || settings.cone().isEmpty()) {
            // Without falls, every disc whose theme needs one is dry.
            return new DiscFalls(List.of(), List.of(), List.of(), List.of(), Set.of(), dryAmong(themes, List.of()));
        }
        var grower = new Grower(settings, settings.cone().get(), settings.falls().get(), bounds, cell, layout, themes, traits, ruins, roots,
                terraces.stream().flatMap(Optional::stream).toList(), buildings);
        grower.grow();
        Set<Integer> dry = dryAmong(themes, grower.grown);
        // With a disc left dry the hole is found again with other themes, so what does not bear on that is left out.
        if (dry.isEmpty()) {
            grower.growShort();
            grower.spring();
        }
        return new DiscFalls(List.copyOf(grower.taken.values()), grower.grown, grower.sprung, grower.flows, grower.under(), dry);
    }

    // The discs whose theme needs a fall that have none of these starting from them.
    private static Set<Integer> dryAmong(List<Optional<DiscTheme>> themes, List<Fall> falls) {
        var dry = new TreeSet<Integer>();
        for (int i = 0; i < themes.size(); i++) {
            int disc = i;
            if (themes.get(i).filter(DiscTheme::needsFall).isPresent() && falls.stream().noneMatch(fall -> fall.from() == disc)) {
                dry.add(i);
            }
        }
        return dry;
    }

    /**
     * The discs whose theme needs a fall and that have none, by their places in the layout. Where there are any, the hole has no
     * short cascades and no springs yet.
     */
    Set<Integer> dry() {
        return dry;
    }

    List<Fall> falls() {
        return falls;
    }

    List<Column> columns() {
        return columns;
    }

    List<Spring> springs() {
        return springs;
    }

    /** Calls {@code sink} with each spring whose first place is in the chunk whose lowest corner is {@code (minX, minZ)}. */
    void forEachSpring(int minX, int minZ, Consumer<Spring> sink) {
        springsByChunk.getOrDefault(chunkOf(minX, minZ), List.of()).forEach(sink);
    }

    /**
     * Whether a block is one that a spring may take or that touches such a place. A spring only opens among the kinds of rock its
     * feature accepts, so what recolours the wall leaves these alone.
     */
    boolean isSpringRock(int x, int y, int z) {
        return springRock.contains(BlockPos.asLong(x, y, z));
    }

    /** Calls {@code sink} with each column of a fall's water in the chunk whose lowest corner is {@code (minX, minZ)}. */
    void forEachColumn(int minX, int minZ, Consumer<Column> sink) {
        byChunk.getOrDefault(chunkOf(minX, minZ), List.of()).forEach(sink);
    }

    /** Calls {@code sink} for each falling column in this chunk. */
    void forEachFlow(int minX, int minZ, Consumer<Flow> sink) {
        flowsByChunk.getOrDefault(chunkOf(minX, minZ), List.of()).forEach(sink);
    }

    /** Whether a column of a disc is a fall's water, which then takes the place of any the disc's own theme would put there. */
    boolean holds(int disc, int x, int z) {
        return held.contains(new Key(disc, x, z));
    }

    /**
     * Whether a block is in a fall's still water or by it, or near a drop from its head to its foot, where a disc grows nothing
     * that might stand in the water's way. Discs of one layer run into one another, so this goes by the place and not by the
     * disc.
     */
    boolean isNear(int x, int y, int z) {
        for (InclusiveRange<Integer> span : near.getOrDefault(columnOf(x, z), List.of())) {
            if (y >= span.minInclusive() - BESIDE_IN_HEIGHT && y <= span.maxInclusive() + BESIDE_IN_HEIGHT) {
                return true;
            }
        }
        return false;
    }

    /** The same of any block of an upright cylinder, between two heights. */
    boolean isNear(double centreX, double centreZ, double radius, int bottom, int top) {
        if (near.isEmpty()) {
            return false;
        }
        for (int x = (int) Math.floor(centreX - radius); x <= centreX + radius; x++) {
            for (int z = (int) Math.floor(centreZ - radius); z <= centreZ + radius; z++) {
                if (Math.hypot(x + 0.5 - centreX, z + 0.5 - centreZ) > radius) {
                    continue;
                }
                for (InclusiveRange<Integer> span : near.getOrDefault(columnOf(x, z), List.of())) {
                    if (top >= span.minInclusive() - BESIDE_IN_HEIGHT && bottom <= span.maxInclusive() + BESIDE_IN_HEIGHT) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** The rounds of a disc's top that a fall's water needs level: each of its columns and the ground by it. */
    List<DiscGround.Flat> clearOf(int disc) {
        return clear.getOrDefault(disc, List.of());
    }

    private static long chunkOf(int x, int z) {
        return columnOf(x >> CHUNK_BITS, z >> CHUNK_BITS);
    }

    private static long columnOf(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Finds a hole's falls. It is used once and thrown away; what it found is what is kept. */
    private static final class Grower {
        private final RavineSettings settings;
        private final ConeSettings cone;
        private final FallSettings falls;
        private final RavineBounds bounds;
        private final RavineCell cell;
        private final DiscLayout layout;
        private final List<Disc> discs;
        private final DiscShape shape;
        private final List<Optional<DiscTheme>> themes;
        private final List<DiscTraits> traits;
        private final List<List<DiscGround.Flat>> ruins;
        private final List<DiscTerraces.Plan> terraces;
        private final RootLayout roots;
        private final List<BoundingBox> buildings;
        // Every knot of every root, by the cube of ROOT_GRID blocks it lies in. No root is thicker than a cube is wide.
        private final Map<Long, List<Root.Knot>> knots = new HashMap<>();
        private final LinkedHashMap<Key, Column> taken = new LinkedHashMap<>();
        private final List<Fall> grown = new ArrayList<>();
        private final List<Spring> sprung = new ArrayList<>();
        private final List<Flow> flows = new ArrayList<>();
        private final int[] startedOn;
        private final Cascade ordinary;
        // The discs at each floor: those of one layer that may run into one another.
        private final Map<Double, List<Integer>> byFloor = new HashMap<>();

        /** A channel's first column and direction, with a source pool when it feeds a surface garden's inward stream. */
        private record Start(int id, int disc, int x, int z, double angle, boolean fed) {}

        /** What a fall comes down on: the top of a disc at a height. */
        private record Landing(int onto, int y) {}

        /**
         * The fewest and the most falls a cascade may have, how likely it is to go on, and which discs it is to keep off. One that
         * is {@code searching} is led on from a pool any way that can be made, and narrower if need be.
         */
        private record Cascade(int minSteps, int maxSteps, float chain, Set<Integer> off, boolean searching) {}

        Grower(
                RavineSettings settings, ConeSettings cone, FallSettings falls, RavineBounds bounds, RavineCell cell, DiscLayout layout,
                List<Optional<DiscTheme>> themes, List<DiscTraits> traits, List<List<DiscGround.Flat>> ruins, RootLayout roots,
                List<DiscTerraces.Plan> terraces, List<BoundingBox> buildings) {
            this.settings = settings;
            this.cone = cone;
            this.falls = falls;
            this.bounds = bounds;
            this.cell = cell;
            this.layout = layout;
            this.discs = layout.discs();
            this.shape = settings.discs();
            this.themes = themes;
            this.traits = traits;
            this.ruins = ruins;
            this.terraces = terraces;
            this.roots = roots;
            this.buildings = buildings;
            this.startedOn = new int[discs.size()];
            this.ordinary = new Cascade(1, falls.maxSteps(), falls.chain(), Set.of(), false);
            for (int i = 0; i < discs.size(); i++) {
                byFloor.computeIfAbsent(discs.get(i).floor(), floor -> new ArrayList<>()).add(i);
            }
            for (Root root : roots.roots()) {
                for (Root.Knot knot : root.knots()) {
                    knots.computeIfAbsent(cubeOf(Math.floorDiv((int) Math.floor(knot.x()), ROOT_GRID), Math.floorDiv((int) Math.floor(knot.y()), ROOT_GRID),
                            Math.floorDiv((int) Math.floor(knot.z()), ROOT_GRID)), cube -> new ArrayList<>()).add(knot);
                }
            }
        }

        private static long cubeOf(int x, int y, int z) {
            return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
        }

        void grow() {
            int wanted = RootRoutes.countFor(falls.count(), RavineCells.unit(cell.hash(), COUNT_DRAW));
            List<Start> starts = starts();
            startNeeded(starts);
            List<Start> surface = ordered(fedStarts(starts.size(), i -> layout.isSurface(discs.get(i)), this::surfaceAngles));
            // Keep room for the deeper hole's falls while giving the gardens deliberate streams of their own.
            int gardens = (wanted + 1) / 2;
            int started = start(surface, gardens);
            start(ordered(starts), wanted - started);
        }

        // A disc whose theme needs a fall has one looked for before any other, and it is not counted among the hole's: a lake is
        // not to take the place of a fall the hole would have had anyway.
        private void startNeeded(List<Start> starts) {
            for (int i = 0; i < discs.size(); i++) {
                if (themes.get(i).filter(DiscTheme::needsFall).isEmpty()) {
                    continue;
                }
                int disc = i;
                start(ordered(starts.stream().filter(start -> start.disc() == disc).toList()), 1);
            }
        }

        /** Adds the hole's short cascades, from the discs' own water first and then from pools made for them. */
        void growShort() {
            if (falls.shortCascades().isEmpty()) {
                return;
            }
            FallSettings.ShortCascades cascades = falls.shortCascades().get();
            int wanted = RootRoutes.countFor(cascades.count(), RavineCells.unit(cell.hash(), SHORT_COUNT_DRAW));
            if (wanted == 0) {
                return;
            }
            List<Start> own = starts();
            var order = new ArrayList<>(inOrder(own, start -> 1));
            order.addAll(inOrder(fedStarts(own.size(), this::isBetween, (disc, x, z) -> anglesAllRound(x, z)), start -> 1));
            int several = cascades.maxSteps() < 2 ? 0 : (int) IntStream.range(0, wanted)
                    .filter(i -> RavineCells.unit(cell.hash(), SHORT_CHAIN_DRAWS + i) < cascades.chain()).count();
            // Few starts have room for a second fall under them, so those are looked for first, while the discs are free. What
            // cannot be had that way is made up with single falls.
            int made = startShort(order, cascades, several, 2, cascades.maxSteps());
            startShort(order, cascades, wanted - made, 1, 1);
        }

        private int startShort(List<Start> order, FallSettings.ShortCascades cascades, int most, int minSteps, int maxSteps) {
            int started = 0;
            Set<Integer> off = wetDiscs();
            for (Start start : order) {
                if (started >= most) {
                    break;
                }
                if (!isBetween(start.disc()) || off.contains(start.disc())) {
                    continue;
                }
                int width = RootRoutes.countFor(cascades.width(), RavineCells.unit(cell.hash(), SHORT_WIDTH_DRAWS + start.id()));
                if (start(start, new Cascade(minSteps, maxSteps, 1, off, true), width, 1)) {
                    started++;
                    off = wetDiscs();
                }
            }
            return started;
        }

        // Under the bowl's surface discs and over the lowest layer.
        private boolean isBetween(int i) {
            return !layout.isSurface(discs.get(i)) && !isLowest(i);
        }

        // Every disc with a cascade's water on it. Discs of one floor run into one another, so all under the water count.
        private Set<Integer> wetDiscs() {
            var wet = new HashSet<Integer>();
            under().forEach(key -> wet.add(key.disc()));
            return wet;
        }

        private List<Start> inOrder(List<Start> starts, ToDoubleFunction<Start> weight) {
            return DiscRuinSites.inOrder(starts, weight, start -> RavineCells.unit(cell.hash(), ORDER_DRAWS + start.id()));
        }

        private List<Start> ordered(List<Start> starts) {
            return inOrder(starts.stream().filter(start -> weightOf(start) > 0).toList(), this::weightOf);
        }

        /** Finds the hole's springs, on discs taken in an order drawn for them. Falls come first, and a spring keeps out of their water. */
        void spring() {
            Optional<FallSettings.Springs> springs = falls.springs();
            if (springs.isEmpty()) {
                return;
            }
            int wanted = RootRoutes.countFor(springs.get().count(), RavineCells.unit(cell.hash(), SPRING_COUNT_DRAW));
            var order = new ArrayList<Integer>();
            for (int i = 0; i < discs.size(); i++) {
                order.add(i);
            }
            order.sort(Comparator.comparingDouble(i -> RavineCells.unit(cell.hash(), SPRING_DRAWS + DRAWS_A_SPRING * i)));
            for (int i : order) {
                if (sprung.size() >= wanted) {
                    break;
                }
                springOver(i, springs.get().height()).ifPresent(sprung::add);
            }
        }

        /**
         * A spring over one disc, or empty if the disc has no wall behind it there or no room for the pool. The dome over a disc
         * is cut into the wall on the side away from the hole's middle; the spring is a block just inside that cut, and its
         * water comes down the face of the wall on to the disc.
         */
        private Optional<Spring> springOver(int i, InclusiveRange<Integer> height) {
            Disc disc = discs.get(i);
            double away = Math.atan2(disc.z() - cell.centreZ(), disc.x() - cell.centreX())
                    + (2 * RavineCells.unit(cell.hash(), SPRING_DRAWS + DRAWS_A_SPRING * i + 1) - 1) * SPRING_ARC;
            int rim = disc.topBlockAt(disc.radius());
            int y = rim + 1 + RootRoutes.countFor(height, RavineCells.unit(cell.hash(), SPRING_DRAWS + DRAWS_A_SPRING * i + 2));
            // A dome leans in more and more as it rises. The spring is put no higher than its wall is still nearly upright,
            // and a disc whose wall leans from the foot has none.
            while (y > rim + 1 && wallAt(disc, y - 1) - wallAt(disc, y) > UPRIGHT) {
                y--;
            }
            if (y <= rim + 1) {
                return Optional.empty();
            }
            // The block just inside the rock at that height, and the open one in front of it.
            double wall = wallAt(disc, y);
            int x = (int) Math.round(disc.x() + (wall + 0.7) * Math.cos(away));
            int z = (int) Math.round(disc.z() + (wall + 0.7) * Math.sin(away));
            int frontX = (int) Math.round(disc.x() + (wall - 0.7) * Math.cos(away));
            int frontZ = (int) Math.round(disc.z() + (wall - 0.7) * Math.sin(away));
            // Rock by the hole's own shape, which is all that can be said here: a cave or a vein of ore is the feature's to find.
            if (air(x, y, z) >= 0 || air(x, y + 1, z) >= 0 || air(x, y - 1, z) >= 0 || air(frontX, y, frontZ) <= 0) {
                return Optional.empty();
            }
            Optional<List<Column>> pool = pool(i, frontX, frontZ, 1, true);
            if (pool.isEmpty()) {
                return Optional.empty();
            }
            keep(pool.get());
            // The wall is what the terrain left, so the place reckoned may not suit; the ones beside it are tried after it.
            var tries = new ArrayList<Place>();
            int alongX = (int) Math.round(-Math.sin(away));
            int alongZ = (int) Math.round(Math.cos(away));
            for (int[] step : new int[][] {{0, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 2, 0}, {alongX, 0, alongZ}, {-alongX, 0, -alongZ}, {alongX, 1, alongZ}, {-alongX, 1, -alongZ}}) {
                tries.add(new Place(x + step[0], y + step[1], z + step[2]));
            }
            return Optional.of(new Spring(i, tries, frontX, frontZ, pool.get().getFirst().level()));
        }

        // How far from a disc's axis its dome's wall is at a height: the platform's whole radius at the middle of its top, and
        // nothing at the dome's own height.
        private static double wallAt(Disc disc, int y) {
            double share = Math.clamp((y - disc.floor()) / disc.height(), 0, 1);
            return disc.radius() * Math.sqrt(1 - share * share);
        }

        // Starts falls at the first places in the order that can have one, up to so many, and says how many it started.
        private int start(List<Start> order, int most) {
            int started = 0;
            for (Start start : order) {
                if (started >= most) {
                    break;
                }
                if (startedOn[start.disc()] < falls.maxPerDisc() && start(start)) {
                    startedOn[start.disc()]++;
                    started++;
                }
            }
            return started;
        }

        private double weightOf(Start start) {
            return falls.byHeight().at(traits.get(start.disc()).height());
        }

        // Every place a fall might start: a column just inside a disc's bank that holds the disc's own water.
        private List<Start> starts() {
            var found = new ArrayList<Start>();
            for (int i = 0; i < discs.size(); i++) {
                // A fall is water. Lava led to a lip would run down on to whatever grows below.
                Optional<DiscWater> water = themes.get(i).filter(theme -> !theme.holdsLava()).flatMap(DiscTheme::water);
                if (water.isEmpty()) {
                    continue;
                }
                Disc disc = discs.get(i);
                boolean surface = layout.isSurface(disc);
                double ring = disc.radius() - water.get().bank() - 0.5;
                int around = Math.max(8, (int) (2 * Math.PI * ring / BETWEEN_STARTS));
                for (int step = 0; step < around; step++) {
                    double angle = 2 * Math.PI * step / around;
                    if (surface && Math.cos(angle) * (cell.centreX() - disc.x())
                            + Math.sin(angle) * (cell.centreZ() - disc.z()) <= 0) {
                        continue;
                    }
                    int x = (int) Math.round(disc.x() + ring * Math.cos(angle));
                    int z = (int) Math.round(disc.z() + ring * Math.sin(angle));
                    if (water.get().depthAt(disc, cell.hash(), i, x, z) > 0) {
                        found.add(new Start(found.size(), i, x, z, angle, false));
                    }
                }
            }
            return found;
        }

        private List<Start> fedStarts(int firstId, IntPredicate on, Ways ways) {
            var found = new ArrayList<Start>();
            for (int i = 0; i < discs.size(); i++) {
                Disc disc = discs.get(i);
                if (!on.test(i) || themes.get(i).filter(theme -> !theme.holdsLava()).isEmpty()) {
                    continue;
                }
                double inward = Math.atan2(cell.centreZ() - disc.z(), cell.centreX() - disc.x());
                // The back of an open shelf meets the bowl's slope. A source there needs a carved dome to expose it;
                // these alternatives keep the feeder on the open part and also avoid a cupped platform's high shoulder.
                for (double share : new double[] {0, 0.25, 0.5}) {
                    int x = (int) Math.round(disc.x() + share * disc.radius() * Math.cos(inward));
                    int z = (int) Math.round(disc.z() + share * disc.radius() * Math.sin(inward));
                    for (double angle : ways.from(i, x, z)) {
                        found.add(new Start(firstId + found.size(), i, x, z, angle, true));
                    }
                }
            }
            return found;
        }

        /** The directions to try leading water in from a point of a disc, the likeliest first. */
        private interface Ways {
            List<Double> from(int disc, double x, double z);
        }

        /** Directions into the safe interior of a receiving shelf, followed by the ordinary inward fan. */
        private List<Double> surfaceAngles(int from, double x, double z) {
            Disc disc = discs.get(from);
            var angles = new ArrayList<Double>();
            for (int i = 0; i < discs.size(); i++) {
                Disc lower = discs.get(i);
                if (!layout.isSurface(lower) || disc.floor() - lower.floor() <= falls.minDrop()
                        || themes.get(i).filter(theme -> !theme.holdsLava()).isEmpty()) {
                    continue;
                }
                double angle = Math.atan2(lower.z() - z, lower.x() - x);
                double ux = Math.cos(angle);
                double uz = Math.sin(angle);
                if (ux * (cell.centreX() - x) + uz * (cell.centreZ() - z) <= 0) {
                    continue;
                }
                double offsetX = x - disc.x();
                double offsetZ = z - disc.z();
                double along = offsetX * ux + offsetZ * uz;
                double toLip = -along + Math.sqrt(Math.max(0,
                        along * along + disc.radius() * disc.radius() - offsetX * offsetX - offsetZ * offsetZ));
                double room = themes.get(i).flatMap(DiscTheme::water).map(DiscWater::bank).orElse(BANK)
                        + falls.pool().radius() + 1;
                // Landing at an edge cannot hold a pool. Coarse fan angles often miss the usable centre of a receiver.
                if (Math.hypot(x + (toLip + 1) * ux - lower.x(), z + (toLip + 1) * uz - lower.z()) <= lower.radius() - room) {
                    angles.add(angle);
                }
            }
            angles.addAll(inwardAngles(x, z));
            return angles;
        }

        private List<Double> inwardAngles(double x, double z) {
            double inward = Math.atan2(cell.centreZ() - z, cell.centreX() - x);
            return Arrays.stream(TURNS).mapToObj(turn -> inward + turn).toList();
        }

        private List<Double> anglesAllRound(double x, double z) {
            var angles = new ArrayList<>(inwardAngles(x, z));
            double inward = Math.atan2(cell.centreZ() - z, cell.centreX() - x);
            Arrays.stream(TURNS_AWAY).forEach(turn -> angles.add(inward + turn));
            return angles;
        }

        // A wide channel needs more level ground and a wider landing, so where its width will not go a narrower one is tried:
        // an ordinary fall's, and last a single block.
        private boolean start(Start start) {
            return start(start, ordinary, widthFor(start, discs.get(start.disc())), falls.width(), 1);
        }

        private boolean start(Start start, Cascade cascade, int... widths) {
            int tried = Integer.MAX_VALUE;
            for (int width : widths) {
                if (width < tried && startAt(start, cascade, width)) {
                    return true;
                }
                tried = Math.min(tried, width);
            }
            return false;
        }

        // Makes a whole cascade from one start, or leaves everything as it was.
        private boolean startAt(Start start, Cascade cascade, int width) {
            int waterBefore = taken.size();
            int fallsBefore = grown.size();
            int flowsBefore = flows.size();
            Disc disc = discs.get(start.disc());
            int level = disc.topBlockAt(fromAxis(disc, start.x(), start.z()));
            if (start.fed()) {
                Optional<List<Column>> source = pool(start.disc(), start.x(), start.z(), width, false);
                if (source.isEmpty()) {
                    return false;
                }
                level = source.get().getFirst().level();
                // The channel must see the pool's water beside it rather than the theme water that pool replaces.
                keep(source.get());
            }
            if (run(start.disc(), start.x(), start.z(), start.angle(), level, width, cascade, 0) && grown.size() - fallsBefore >= cascade.minSteps()) {
                return true;
            }
            // Water is kept in the order it was found, and water found twice stays the earlier fall's.
            while (taken.size() > waterBefore) {
                taken.pollLastEntry();
            }
            grown.subList(fallsBefore, grown.size()).clear();
            flows.subList(flowsBefore, flows.size()).clear();
            return false;
        }

        private int widthFor(Start start, Disc disc) {
            return falls.curtain()
                    .filter(curtain -> disc.radius() >= curtain.minRadius() && RavineCells.unit(cell.hash(), CURTAIN_DRAWS + start.id()) < curtain.chance())
                    .map(curtain -> RootRoutes.countFor(curtain.width(), RavineCells.unit(cell.hash(), WIDTH_DRAWS + start.id())))
                    .orElse(falls.width());
        }

        /**
         * Makes one fall from still water at a point of a disc, led one way to the rim, with the pool it lands in and whatever
         * goes on from that. False if there is no making it, and then nothing of it is kept.
         *
         * <p>The fall's own column is the one beside its lip, or the middle one of those beside a wide lip.
         */
        private boolean run(int i, double fromX, double fromZ, double angle, int level, int width, Cascade cascade, int step) {
            Disc disc = discs.get(i);
            Optional<List<Column>> channel = channel(i, fromX, fromZ, Math.cos(angle), Math.sin(angle), level, width);
            if (channel.isEmpty() || channel.get().stream().anyMatch(column -> cascade.off().contains(column.disc()))) {
                return false;
            }
            // The game runs a lip's water into each open block beside it, and down from there. All of it has to come down on
            // the one thing, and the fall is reckoned from the column nearest the middle of them.
            List<int[]> drops = dropsFrom(i, channel.get());
            Optional<Landing> landing = Optional.empty();
            for (int[] drop : drops) {
                Optional<Landing> under = landing(i, drop[0], drop[1], level);
                if (under.isEmpty() || landing.isPresent() && landing.get().onto() != under.get().onto()
                        || cascade.off().contains(under.get().onto()) || comesDownToTheLowest(channel.get(), i, under.get().onto(), drop[0], drop[1])
                        || level - under.get().y() - 1 < falls.minDrop()
                        || hasTerraceGround(drop[0], drop[1], under.get().y() + 1, level)
                        || hasARootInItsWay(drop[0], drop[1], under.get().y(), level)
                        || isInABuilding(drop[0], drop[1], under.get().y(), level)) {
                    return false;
                }
                landing = landing.filter(lowest -> lowest.y() <= under.get().y()).or(() -> under);
            }
            if (landing.isEmpty()) {
                return false;
            }
            int[] middle = drops.get(drops.size() / 2);
            int x = middle[0];
            int z = middle[1];
            int onto = landing.get().onto();
            Optional<List<Column>> pool = pool(onto, x, z, width, false);
            if (pool.isEmpty() || !drops.stream().allMatch(drop -> pool.get().stream().anyMatch(column -> column.x() == drop[0] && column.z() == drop[1]))) {
                return false;
            }
            keep(channel.get());
            keep(pool.get());
            // Ground beside the landing may lie lower than under the drops, and the pool is as low as the lowest of its round.
            int poolLevel = pool.get().getFirst().level();
            for (int[] drop : drops) {
                flows.add(new Flow(drop[0], drop[1], level, poolLevel + 1));
            }
            grown.add(new Fall(i, x, z, level, width, level - landing.get().y() - 1, onto, step));
            if (step + 1 < cascade.maxSteps() && RavineCells.unit(cell.hash(), CHAIN_DRAWS + grown.size()) < cascade.chain()) {
                goOn(onto, x, z, poolLevel, width, cascade, step + 1);
            }
            return true;
        }

        // Whether water that left a disc above the lowest layer would come down on that layer. The channel may have crossed other
        // discs of its floor, and where the drop ends another disc may lie as high: any of them counts.
        private boolean comesDownToTheLowest(List<Column> channel, int from, int onto, int x, int z) {
            return layerAt(onto, x, z).stream().anyMatch(this::isLowest)
                    && (!isLowest(from) || channel.stream().anyMatch(column -> !isLowest(column.disc())));
        }

        private boolean isLowest(int i) {
            return layout.isLowest(discs.get(i));
        }

        // From a pool on to its disc's rim and over, by the first way that can be made. A disc's rim is in open air on the side
        // of the hole's middle and in the wall on the other, so that is the side to make for.
        private void goOn(int i, int poolX, int poolZ, int level, int width, Cascade cascade, int step) {
            List<Double> angles = cascade.searching() ? anglesAllRound(poolX, poolZ)
                    : layout.isSurface(discs.get(i)) ? surfaceAngles(i, poolX, poolZ) : inwardAngles(poolX, poolZ);
            for (int tried : cascade.searching() && width > 1 ? new int[] {width, 1} : new int[] {width}) {
                for (double angle : angles) {
                    if (run(i, poolX, poolZ, angle, level, tried, cascade, step)) {
                        return;
                    }
                }
            }
        }

        // The open columns beside a channel's lips, outside the platforms of its layer, in the order they lie round its disc.
        private List<int[]> dropsFrom(int i, List<Column> channel) {
            Disc disc = discs.get(i);
            var drops = new ArrayList<int[]>();
            for (Column column : channel) {
                for (int[] step : BESIDE) {
                    int x = column.x() + step[0];
                    int z = column.z() + step[1];
                    if (column.lip() && layerAt(i, x, z).isEmpty() && drops.stream().noneMatch(drop -> drop[0] == x && drop[1] == z)) {
                        drops.add(new int[] {x, z});
                    }
                }
            }
            drops.sort(Comparator.comparingDouble(drop -> Math.atan2(drop[1] - disc.z(), drop[0] - disc.x())));
            return drops;
        }

        private void keep(List<Column> more) {
            for (Column column : more) {
                taken.putIfAbsent(new Key(column.disc(), column.x(), column.z()), column);
            }
        }

        // The still water already found at a column of a disc's layer, on whichever of the layer's discs it was found.
        private Optional<Column> takenAt(int i, int x, int z) {
            for (int disc : layerAt(i, x, z)) {
                Column found = taken.get(new Key(disc, x, z));
                if (found != null) {
                    return Optional.of(found);
                }
            }
            return Optional.empty();
        }

        /** Each disc whose platform lies under a column of the falls' still water, the column's own among them. */
        Set<Key> under() {
            var under = new LinkedHashSet<Key>();
            for (Column column : taken.values()) {
                under.add(new Key(column.disc(), column.x(), column.z()));
                for (int disc : layerAt(column.disc(), column.x(), column.z())) {
                    under.add(new Key(disc, column.x(), column.z()));
                }
            }
            return under;
        }

        /**
         * The discs at one floor with disc {@code i} whose platforms cover a column, {@code i} itself among them if it does.
         * Discs of one layer run into one another, and where they do a fall's water sees one ground.
         */
        private List<Integer> layerAt(int i, double x, double z) {
            var covering = new ArrayList<Integer>();
            for (int j : byFloor.get(discs.get(i).floor())) {
                Disc other = discs.get(j);
                if (fromAxis(other, x, z) < other.radius()) {
                    covering.add(j);
                }
            }
            return covering;
        }

        /**
         * Which of the discs of {@code i}'s layer that cover a column has the top there, the highest, which is the ground a
         * fall's water is cut into; {@code i} where it is as high as any. Empty where none covers it, off the layer's edge.
         */
        private OptionalInt topDiscAt(int i, int x, int z) {
            OptionalInt top = OptionalInt.empty();
            int highest = Integer.MIN_VALUE;
            for (int j : layerAt(i, x, z)) {
                int ground = discs.get(j).topBlockAt(fromAxis(discs.get(j), x, z));
                if (ground > highest || ground == highest && j == i) {
                    top = OptionalInt.of(j);
                    highest = ground;
                }
            }
            return top;
        }

        /**
         * The water of a channel {@code width} wide, from a point of a disc straight on to the edge of its layer's ground at one
         * level; empty if any of it would not stay where it is put, or if it comes to no lip. Each column is the disc's whose top
         * it is cut into.
         */
        private Optional<List<Column>> channel(int i, double fromX, double fromZ, double ux, double uz, int level, int width) {
            var strip = new LinkedHashSet<Key>();
            for (double along = 0; !layerAt(i, fromX + ux * along, fromZ + uz * along).isEmpty(); along += 0.5) {
                for (int lane = 0; lane < width; lane++) {
                    double aside = lane - (width - 1) / 2.0;
                    int x = (int) Math.round(fromX + ux * along - uz * aside);
                    int z = (int) Math.round(fromZ + uz * along + ux * aside);
                    topDiscAt(i, x, z).ifPresent(top -> strip.add(new Key(top, x, z)));
                }
            }
            var columns = new ArrayList<Column>();
            boolean reachesTheRim = false;
            for (Key key : strip) {
                Optional<Column> already = takenAt(i, key.x(), key.z());
                if (already.isPresent() && already.get().level() == level) {
                    // The pool this channel leaves, or a channel it runs into: the same water.
                    continue;
                }
                Optional<Column> column = already.isEmpty() ? column(key, level, 1, strip, false) : Optional.empty();
                if (column.isEmpty()) {
                    return Optional.empty();
                }
                columns.add(column.get());
                reachesTheRim |= column.get().lip();
            }
            return reachesTheRim ? Optional.of(columns) : Optional.empty();
        }

        /**
         * A pool round the column a fall comes down on; empty where the disc has no room for one or nothing to hold it. A wide
         * fall has a wider pool. One {@code byTheWall} is a spring's: allowed in the bank and right up to the rim, which
         * there has the wall's rock outside it and not open air, and made only of ground the dome leaves open.
         */
        private Optional<List<Column>> pool(int i, int middleX, int middleZ, int width, boolean byTheWall) {
            Disc disc = discs.get(i);
            Optional<DiscTheme> theme = themes.get(i);
            FallSettings.Pool pool = falls.pool();
            // Left as the terrain's own rock, the ground round the water could be a cave, and the water would drain into it.
            // And a pool among ponds of lava would turn them to stone.
            if (theme.isEmpty() || theme.get().holdsLava() || !theme.get().palette().coversTop(pool.depth() + 1)) {
                return Optional.empty();
            }
            double radius = byTheWall ? SPRING_POOL : Math.max(pool.radius(), width / 2.0 + 2);
            if (!byTheWall && fromAxis(disc, middleX, middleZ) + radius > disc.radius() - theme.get().water().map(DiscWater::bank).orElse(BANK)) {
                return Optional.empty();
            }
            int reach = (int) Math.ceil(radius);
            var round = new LinkedHashSet<Key>();
            int lowest = Integer.MAX_VALUE;
            for (int x = middleX - reach; x <= middleX + reach; x++) {
                for (int z = middleZ - reach; z <= middleZ + reach; z++) {
                    boolean inTheOpen = !byTheWall
                            || fromAxis(disc, x, z) < disc.radius() && air(x, disc.topBlockAt(fromAxis(disc, x, z)) + 1, z) > 0;
                    if (Math.hypot(x - middleX, z - middleZ) <= radius && inTheOpen) {
                        round.add(new Key(i, x, z));
                        lowest = Math.min(lowest, disc.topBlockAt(fromAxis(disc, x, z)));
                    }
                }
            }
            // The pool's level is the lowest ground in its round. Where the bowl steps down just outside it, the column on the
            // step stays ground, as a dam.
            int level = lowest;
            var members = new LinkedHashSet<>(round);
            members.removeIf(key -> hasLowerGroundBeside(disc, key, level, round));
            // Water found before stays at its own level, and would run into a pool dug lower or take one dug higher.
            if (members.stream().anyMatch(key -> takenAt(i, key.x(), key.z()).filter(other -> other.level() != level).isPresent())) {
                return Optional.empty();
            }
            if (!members.contains(new Key(i, middleX, middleZ))) {
                return Optional.empty();
            }
            var columns = new ArrayList<Column>();
            // A fall's pool is its whole round or nothing. A spring's is whatever of its round will hold: a column that would
            // not is left as ground, and the rest are asked again with ground there beside them.
            for (boolean settled = false; !settled; ) {
                settled = true;
                columns.clear();
                for (Key key : List.copyOf(members)) {
                    boolean inTheMiddle = Math.hypot(key.x() - middleX, key.z() - middleZ) <= radius - 1.5;
                    Optional<Column> deep = inTheMiddle ? column(key, level, pool.depth(), members, byTheWall) : Optional.empty();
                    Optional<Column> made = deep.or(() -> column(key, level, 1, members, byTheWall));
                    if (made.isPresent()) {
                        columns.add(made.get());
                    } else if (byTheWall) {
                        members.remove(key);
                        settled = false;
                    } else {
                        return Optional.empty();
                    }
                }
            }
            return members.contains(new Key(i, middleX, middleZ)) ? Optional.of(columns) : Optional.empty();
        }

        private boolean hasLowerGroundBeside(Disc disc, Key key, int level, Set<Key> round) {
            for (int[] step : BESIDE) {
                int x = key.x() + step[0];
                int z = key.z() + step[1];
                if (!round.contains(new Key(key.disc(), x, z)) && disc.topBlockAt(fromAxis(disc, x, z)) < level) {
                    return true;
                }
            }
            return false;
        }

        /**
         * One column of still water with its top block at {@code level}, as one of {@code members}, cut into the top of the
         * key's disc; empty if water put there would not stay, or has no business there. Beside it may be ground of another
         * disc of its layer, and its open side is past them all. {@code walled} water is a spring's pool: where it comes to the
         * platform's edge it has to have the wall's rock beyond, and is no lip.
         */
        private Optional<Column> column(Key key, int level, int depth, Set<Key> members, boolean walled) {
            Disc disc = discs.get(key.disc());
            int x = key.x();
            int z = key.z();
            int ground = disc.topBlockAt(fromAxis(disc, x, z));
            int cut = ground - level;
            // A block of the platform is left under the water, however much ground is cut away over it. Where another disc
            // of the layer stands higher, its ground would be left over the water.
            if (cut < 0 || cut > (int) Math.floor(shape.floorThickness()) - 1 - depth || disc.platformDistance(shape, x, level - depth, z) >= 0
                    || topDiscAt(key.disc(), x, z).orElse(key.disc()) != key.disc()) {
                return Optional.empty();
            }
            if (air(x, ground + 1, z) <= 0 || hasTerraceGround(x, z, ground + 1, ground + 1) || isInABuilding(x, z, level - depth, ground + 1)
                    || layerAt(key.disc(), x, z).stream().anyMatch(each -> ruins.get(each).stream()
                    .anyMatch(ruin -> Math.hypot(x - ruin.x(), z - ruin.z()) <= ruin.radius()))) {
                return Optional.empty();
            }
            boolean lip = false;
            for (int[] step : BESIDE) {
                int besideX = x + step[0];
                int besideZ = z + step[1];
                List<Integer> besideDiscs = layerAt(key.disc(), besideX, besideZ);
                if (besideDiscs.stream().anyMatch(each -> members.contains(new Key(each, besideX, besideZ)))) {
                    continue;
                }
                OptionalInt besideTop = topDiscAt(key.disc(), besideX, besideZ);
                if (besideTop.isEmpty()) {
                    if (walled && air(besideX, level, besideZ) >= 0) {
                        return Optional.empty();
                    }
                    lip = !walled;
                    continue;
                }
                int top = besideTop.getAsInt();
                Disc under = discs.get(top);
                int besideGround = under.topBlockAt(fromAxis(under, besideX, besideZ));
                Optional<Column> other = takenAt(key.disc(), besideX, besideZ);
                // Water beside this at another level would run into it or out of it, whichever of the two is the higher.
                boolean otherWater = other.isPresent()
                        ? other.get().level() != level
                        : besideGround != level && themes.get(top).flatMap(DiscTheme::water)
                                .filter(water -> water.depthAt(under, cell.hash(), top, besideX, besideZ) > 0).isPresent();
                if (besideGround < level || otherWater) {
                    return Optional.empty();
                }
            }
            // Asked last, as every knot of every root has to be looked at.
            return isByARoot(x, level, z) ? Optional.empty() : Optional.of(new Column(key.disc(), x, z, level, depth, cut, lip));
        }

        private boolean hasTerraceGround(int x, int z, int bottom, int top) {
            for (DiscTerraces.Plan plan : terraces) {
                if (plan.raisesGroundBetween(x, z, bottom, top)) {
                    return true;
                }
            }
            return false;
        }

        // Whether a building takes up any of a column between two heights, both counted.
        private boolean isInABuilding(int x, int z, int bottom, int top) {
            for (BoundingBox building : buildings) {
                if (building.intersects(x, z, x, z) && building.minY() <= top && building.maxY() >= bottom) {
                    return true;
                }
            }
            return false;
        }

        /** What water let go at a height comes down on, straight under a column; empty if that is no place for a fall to end. */
        private Optional<Landing> landing(int from, int x, int z, int level) {
            // Most columns have no disc under them, and to follow them down to the floor through open air is slow.
            int lowest = Integer.MAX_VALUE;
            for (int i = 0; i < discs.size(); i++) {
                double fromAxis = fromAxis(discs.get(i), x, z);
                if (i != from && fromAxis < discs.get(i).radius()) {
                    lowest = Math.min(lowest, discs.get(i).topBlockAt(fromAxis));
                }
            }
            for (int y = level; y >= Math.max(lowest, bounds.floorY() + 1); y--) {
                if (air(x, y, z) > 0) {
                    continue;
                }
                for (int i = 0; i < discs.size(); i++) {
                    Disc disc = discs.get(i);
                    double fromAxis = fromAxis(disc, x, z);
                    if (i != from && fromAxis < disc.radius() && disc.topBlockAt(fromAxis) == y) {
                        return Optional.of(new Landing(i, y));
                    }
                }
                // A stem, the wall, or the side of a platform.
                return Optional.empty();
            }
            return Optional.empty();
        }

        // Whether a root crosses a column anywhere between two heights, which water let go at the upper one would come down on.
        private boolean hasARootInItsWay(int x, int z, int bottom, int top) {
            int cubeX = Math.floorDiv(x, ROOT_GRID);
            int cubeZ = Math.floorDiv(z, ROOT_GRID);
            for (int cubeY = Math.floorDiv(bottom, ROOT_GRID) - 1; cubeY <= Math.floorDiv(top, ROOT_GRID) + 1; cubeY++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (Root.Knot knot : knots.getOrDefault(cubeOf(cubeX + dx, cubeY, cubeZ + dz), List.of())) {
                            if (knot.y() > bottom - knot.radius() && knot.y() < top + knot.radius()
                                    && Math.hypot(knot.x() - x, knot.z() - z) < knot.radius() + FROM_A_ROOT) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        // A root is written over whatever is there, a fall's still water included.
        private boolean isByARoot(int x, int y, int z) {
            int cubeX = Math.floorDiv(x, ROOT_GRID);
            int cubeY = Math.floorDiv(y, ROOT_GRID);
            int cubeZ = Math.floorDiv(z, ROOT_GRID);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (Root.Knot knot : knots.getOrDefault(cubeOf(cubeX + dx, cubeY + dy, cubeZ + dz), List.of())) {
                            if (knot.distanceTo(x, y, z) < knot.radius() + FROM_A_ROOT) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        private double air(int x, int y, int z) {
            return ConeShape.airDistance(settings, cone, bounds, cell, layout, x, y, z);
        }

        private static double fromAxis(Disc disc, double x, double z) {
            return Math.hypot(x - disc.x(), z - disc.z());
        }
    }
}
