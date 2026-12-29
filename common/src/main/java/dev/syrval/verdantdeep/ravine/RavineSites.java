package dev.syrval.verdantdeep.ravine;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * What each cell holds in one level: whether it has a hole at all, between which heights, and the hole's discs. A cell has no
 * hole where one of its sample columns is ocean or river, or, for a cone whose top follows the ground (see
 * {@link RimSettings}), where the ground round its mouth is too near sea level. Both questions need things that only exist
 * once the level's noise is wired (its biome source and climate sampler, its terrain), so the answers to them are installed
 * afterwards by the density hook, before any chunk is generated. So are the pieces the level has for ruins, which are
 * measured from its templates, the natural biomes that some themes are kept to, and the buildings that falls keep out of.
 */
final class RavineSites {
    // Columns round a cone's mouth where the ground is read for its lip and its edge.
    static final int RIM_PROBES = 24;

    // Its own but for the hives and spider nests in it, which may be turned while the level runs (see Planned).
    private final RavineSettings settings;
    // Null only for the unbound carve the codec produces, which is never asked.
    private final RavineBounds level;
    // Cells are few and each answer costs biome lookups and columns of terrain; the maps are safe to share between worker threads.
    private final ConcurrentHashMap<RavineCell, Optional<RavineBounds>> bounds = new ConcurrentHashMap<>();
    // A city has to route its channels around stems before the disc falls can be planned around the city.
    private final ConcurrentHashMap<RavineCell, DiscLayout> layouts = new ConcurrentHashMap<>();
    private volatile Planned planned;
    // The gas of each cell's hole, worked out once from its discs when a player first comes near it.
    private final ConcurrentHashMap<RavineCell, HoleGas> gas = new ConcurrentHashMap<>();
    // The plants on each hole's wall, worked out once from the ground and biomes round its rim when its first chunk grows.
    private final ConcurrentHashMap<RavineCell, HangingPlants> hangingPlants = new ConcurrentHashMap<>();
    private volatile LandCheck land = LandCheck.EVERYWHERE;
    // Laid out once for whatever asks first: the hole's falls, or a structure near it. Laying a city out asks for the layout alone.
    private final ConcurrentHashMap<RavineCell, List<BoundingBox>> buildingBoxes = new ConcurrentHashMap<>();
    private volatile HoleBuildings buildings = HoleBuildings.NONE;
    private volatile Ground ground = new Ground(SurfaceProbe.SOLID, 0);
    private volatile NaturalBiomes biomes = NaturalBiomes.UNKNOWN;

    /** A level's terrain and the height of its sea, which are installed together. */
    private record Ground(SurfaceProbe probe, int seaLevel) {}

    /**
     * What the cells' discs are made from, and the discs of each cell made from it, built once, since each sample would
     * otherwise rebuild them from hashes. They are changed together: discs still being built from what was there before are kept
     * nowhere that is asked again.
     */
    private record Planned(RavineSettings settings, RuinPieces pieces, ConcurrentHashMap<RavineCell, CellDiscs> discs) {
        Planned(RavineSettings settings, RuinPieces pieces) {
            this(settings, pieces, new ConcurrentHashMap<>());
        }
    }

    RavineSites(RavineSettings settings, RavineBounds level) {
        this.settings = settings;
        this.level = level;
        this.planned = new Planned(settings, RuinPieces.NONE);
    }

    /** The settings with the hives and spider nests as they are turned now. */
    RavineSettings current() {
        return planned.settings();
    }

    /**
     * Gives the holes other hives and spider nests, from settings that differ from the current ones in nothing else. Holes already planned
     * keep all but their hives and spider nests, and what was made of them stays in the world. Their gas is left as it is too: it lies on
     * ground that is there. For one thread at a time, while others generate chunks.
     */
    void turnLiveDials(RavineSettings turned, RuinPieces pieces) {
        Planned was = planned;
        var next = new Planned(turned, pieces);
        was.discs().forEach((cell, discs) -> boundsOf(cell).ifPresent(
                own -> next.discs().put(cell, discs.withLiveDials(was.settings(), turned, own, cell, pieces, ground.probe()))));
        planned = next;
    }

    void restrictToLand(LandCheck land) {
        this.land = land;
        forget();
    }

    void followGround(SurfaceProbe probe, int seaLevel) {
        this.ground = new Ground(probe, seaLevel);
        forget();
    }

    void readBiomes(NaturalBiomes biomes) {
        this.biomes = biomes;
        forget();
    }

    void furnishRuins(RuinPieces pieces) {
        this.planned = new Planned(planned.settings(), pieces);
        forget();
    }

    void keepClearOf(HoleBuildings buildings) {
        this.buildings = buildings;
        forget();
    }

    private void forget() {
        bounds.clear();
        layouts.clear();
        buildingBoxes.clear();
        planned = new Planned(planned.settings(), planned.pieces());
        gas.clear();
        hangingPlants.clear();
    }

    /**
     * The heights a cell's hole lies between: the level's, or for a cone whose top follows the ground the level's floor, the
     * cell's own lip and the edge of its mouth. Empty if the cell holds no hole.
     */
    Optional<RavineBounds> boundsOf(RavineCell cell) {
        return bounds.computeIfAbsent(cell, this::survey);
    }

    DiscLayout layoutOf(RavineCell cell, RavineBounds bounds) {
        return layouts.computeIfAbsent(cell, c -> DiscLayouts.of(settings, bounds, c, ground.probe()));
    }

    /** The discs of a cell that holds a hole between {@code bounds}, which is what {@link #boundsOf} gave for it. */
    CellDiscs discsOf(RavineCell cell, RavineBounds bounds) {
        Planned current = planned;
        return current.discs().computeIfAbsent(
                cell, c -> CellDiscs.of(current.settings(), bounds, c, ground.probe(), current.pieces(), biomes, this::buildingsOf, layoutOf(c, bounds)));
    }

    /** The boxes of the buildings that a cell's falls, and structures from outside the mod, keep out of. */
    List<BoundingBox> buildingsOf(RavineCell cell) {
        return buildingBoxes.computeIfAbsent(cell, buildings::in);
    }

    /** The gas of a cell's hole, which lies between {@code bounds} as {@link #boundsOf} gave for it. */
    HoleGas gasOf(RavineCell cell, RavineBounds bounds) {
        return gas.computeIfAbsent(cell, c -> HoleGas.of(settings, bounds, c, discsOf(c, bounds)));
    }

    /** The plants on the wall of a cone's hole, which lies between {@code bounds} as {@link #boundsOf} gave for it. */
    HangingPlants hangingPlantsOf(HangingPlantSettings plants, ConeSettings cone, RavineCell cell, RavineBounds bounds) {
        return hangingPlants.computeIfAbsent(cell,
                c -> HangingPlants.of(plants, settings, cone, bounds, c, ground.probe(), biomes));
    }

    private Optional<RavineBounds> survey(RavineCell cell) {
        LandCheck current = land;
        if (!cell.samplePoints().stream().allMatch(column -> current.isLand(column.x(), column.z()))) {
            return Optional.empty();
        }
        Optional<RimSettings> rim = settings.cone().flatMap(ConeSettings::rim);
        return rim.isEmpty() ? Optional.of(level) : mouthOf(settings.cone().get(), rim.get(), cell, ground);
    }

    /**
     * A cone's lip and the edge of its mouth, or empty where the ground round the mouth is too near sea level. The lip is
     * {@code dip} under the ground that the rim's {@code low_share} of the columns read lie below, and never above the level's
     * top. The edge is {@code dip} under the ground at each column, and nowhere under the lip.
     *
     * <p>Each column's ground is taken as the middle one of its own and its two neighbours', so that a single pothole or cave
     * mouth does not count.
     */
    private Optional<RavineBounds> mouthOf(ConeSettings cone, RimSettings rim, RavineCell cell, Ground current) {
        int least = current.seaLevel() + rim.minAboveSea();
        // Ground higher than this gives the same lip and edge, so it is not measured.
        int from = level.topY() + (int) Math.ceil(rim.dip());
        int[] heights = new int[RIM_PROBES];
        for (int i = 0; i < RIM_PROBES; i++) {
            double angle = 2 * Math.PI * i / RIM_PROBES;
            heights[i] = current.probe().heightAt(
                    (int) Math.floor(cell.centreX() + cone.topRadius() * Math.cos(angle)),
                    (int) Math.floor(cell.centreZ() + cone.topRadius() * Math.sin(angle)), from);
            // Two low columns this close make the one between them low as well, whatever the rest are, so most cells on low
            // ground are given up after two columns.
            if (heights[i] < least && (i > 0 && heights[i - 1] < least || i > 1 && heights[i - 2] < least)) {
                return Optional.empty();
            }
        }
        int[] ground = new int[RIM_PROBES];
        for (int i = 0; i < RIM_PROBES; i++) {
            ground[i] = middle(heights[(i + RIM_PROBES - 1) % RIM_PROBES], heights[i], heights[(i + 1) % RIM_PROBES]);
        }
        int[] sorted = ground.clone();
        Arrays.sort(sorted);
        if (sorted[0] < least) {
            return Optional.empty();
        }
        int low = sorted[Math.min((int) (rim.lowShare() * RIM_PROBES), RIM_PROBES - 1)];
        int lip = (int) Math.floor(Math.min(low - rim.dip(), level.topY()));
        List<Integer> edge = Arrays.stream(ground).map(height -> Math.max(lip, (int) Math.floor(height - rim.dip()))).boxed().toList();
        return RavineBounds.of(level.floorY(), lip, edge);
    }

    private static int middle(int a, int b, int c) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }
}
