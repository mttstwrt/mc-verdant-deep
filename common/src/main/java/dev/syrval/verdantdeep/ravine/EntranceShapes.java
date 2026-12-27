package dev.syrval.verdantdeep.ravine;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.ChunkPos;

/**
 * The shapes in the slope of one hole's entrance bowl (see {@link EntranceShapeSettings}), found once for its cell and then only
 * read. Like {@link WallShapes} they are found round the discs, roots and falls as those already stand, which are all laid out
 * on the plain slope, so having them moves none of the rest. They raise or lower the bowl's surface, which stays one surface
 * open to the sky: a raised slope is terrain the bowl leaves standing, so nothing is added over the natural ground.
 */
final class EntranceShapes {
    static final EntranceShapes NONE = new EntranceShapes(List.of(), 0, 0);
    private static final int HASH_BASE = 5_000_000;
    // Hash indices kept apart for each shape, and for each kind.
    private static final int DRAWS_A_TRY = 4;
    private static final int TRIES = 300;
    private static final int DRAWS_A_SHAPE = DRAWS_A_TRY * TRIES + 2;
    private static final int DRAWS_A_KIND = 64 * DRAWS_A_SHAPE;
    // Blocks between the columns of a shape that are looked at for room.
    private static final int ROOM_STEP = 3;
    // Of the columns a shape moves, this share must have the terrain's rock where the new slope lies.
    private static final double SOUND_SHARE = 0.85;
    // Blocks between the heights over and under the slope that are looked at.
    private static final int LOOK_STEP = 2;
    // Of the columns looked at, a shape's middle is tried in every other one each way.
    private static final int OPEN_STEP = 2;
    // Blocks of plain slope kept over the bowl's join with the cone, and inside the outer radius, past which nothing is opened.
    private static final int FROM_THE_ENDS = 4;
    private static final int CHUNK_SIZE = 16;
    // The kinds that need the most room go first in each round.
    private static final List<EntranceShape.Kind> ORDER = List.of(EntranceShape.Kind.SLUMP, EntranceShape.Kind.STEP, EntranceShape.Kind.OUTCROP);

    private final List<EntranceShape> shapes;
    // How far each column is raised, by chunk, for the chunks a shape reaches. The carve asks for every block of the bowl, and the
    // outlines are too costly to work out that often. A hole is kept for as long as its level, so this must not grow with the bowl.
    private final Long2ObjectOpenHashMap<float[]> lifts = new Long2ObjectOpenHashMap<>();

    EntranceShapes(List<EntranceShape> shapes, double centreX, double centreZ) {
        this.shapes = List.copyOf(shapes);
        for (EntranceShape shape : shapes) {
            double angle = 2 * Math.PI * shape.turn();
            int middleX = (int) Math.round(centreX + shape.radius() * Math.cos(angle));
            int middleZ = (int) Math.round(centreZ + shape.radius() * Math.sin(angle));
            int wide = (int) Math.ceil(EntranceShape.FURTHEST * Math.hypot(shape.across(), shape.along()) / 2 + 1);
            for (int z = middleZ - wide; z <= middleZ + wide; z++) {
                for (int x = middleX - wide; x <= middleX + wide; x++) {
                    double dx = x - centreX;
                    double dz = z - centreZ;
                    float lift = (float) shape.liftAt(x, z, Math.atan2(dz, dx) / (2 * Math.PI), Math.hypot(dx, dz));
                    if (lift != 0) {
                        lifts.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), chunk -> new float[CHUNK_SIZE * CHUNK_SIZE])[columnIn(x, z)] += lift;
                    }
                }
            }
        }
        lifts.trim();
    }

    private static int columnIn(int x, int z) {
        return (z & 15) * CHUNK_SIZE + (x & 15);
    }

    /** The shapes of a hole's entrance; none without an entrance that reaches below the lip or without shapes in the settings. */
    static EntranceShapes of(
            RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout, RootLayout roots, DiscFalls falls, SurfaceProbe ground) {
        Optional<EntranceShapeSettings> wanted = settings.dressing().entranceShapes().filter(shapes -> ORDER.stream().anyMatch(kind -> shapes.of(kind).count() > 0));
        if (wanted.isEmpty() || settings.cone().filter(EntranceShapes::hasSlope).isEmpty()) {
            return NONE;
        }
        ConeSettings cone = settings.cone().get();
        List<EntranceShape> found = new Planner(settings, cone, wanted.get(), bounds, cell, layout, roots, falls, ground).plan();
        return found.isEmpty() ? NONE : new EntranceShapes(found, cell.centreX(), cell.centreZ());
    }

    /** Whether a cone's entrance has the slope that shapes are made in. */
    static boolean hasSlope(ConeSettings cone) {
        return cone.rim().isPresent() && cone.rim().get().collar().depth() > 0;
    }

    /** How far the bowl's surface is raised in a column, or lowered below 0. */
    double liftAt(double x, double z) {
        if (lifts.isEmpty()) {
            return 0;
        }
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        float[] chunk = lifts.get(ChunkPos.asLong(blockX >> 4, blockZ >> 4));
        return chunk == null ? 0 : chunk[columnIn(blockX, blockZ)];
    }

    /** The chunks that heights are kept for. */
    int keptChunks() {
        return lifts.size();
    }

    /** What {@code /abyss audit} lists of each shape, in the order they were found. */
    List<EntranceShapeSummary> summaries(RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell) {
        var summaries = new ArrayList<EntranceShapeSummary>(shapes.size());
        for (EntranceShape shape : shapes) {
            double angle = 2 * Math.PI * shape.turn();
            int x = (int) Math.round(cell.centreX() + shape.radius() * Math.cos(angle));
            int z = (int) Math.round(cell.centreZ() + shape.radius() * Math.sin(angle));
            summaries.add(new EntranceShapeSummary(cell.centreX(), cell.centreZ(), summaries.size(), shape.kind().name().toLowerCase(Locale.ROOT),
                    x, (int) Math.floor(ConeShape.unevenEntranceSurface(settings, cone, bounds, cell, x, z)), z,
                    (int) Math.round(shape.across()), (int) Math.round(shape.along()), Math.round(shape.height() * 10) / 10.0));
        }
        return List.copyOf(summaries);
    }

    /**
     * What there is round a column's slope for a shape to use, in blocks as far as any shape could want: how far the slope may be
     * raised and lowered before it comes near something else, and how much of the terrain's rock the bowl cut away over it.
     */
    private record Room(int up, int down, int rock) {
        static final Room TAKEN = new Room(0, 0, 0);

        boolean isTaken() {
            return this == TAKEN;
        }
    }

    /** Finds an entrance's shapes. It is used once and thrown away. */
    private static final class Planner {
        private final RavineSettings settings;
        private final ConeSettings cone;
        private final EntranceShapeSettings wanted;
        private final RavineBounds bounds;
        private final RavineCell cell;
        private final DiscLayout layout;
        private final RootLayout roots;
        private final DiscFalls falls;
        private final SurfaceProbe ground;
        // The furthest any shape moves the slope.
        private final int most;
        private final double innermost;
        private final double outermost;
        // The columns looked at so far, ROOM_STEP apart in a square round the axis, which tries that overlap share. The columns
        // of a shape that was found are taken.
        private final int across;
        private final Room[] rooms;

        Planner(RavineSettings settings, ConeSettings cone, EntranceShapeSettings wanted, RavineBounds bounds, RavineCell cell, DiscLayout layout,
                RootLayout roots, DiscFalls falls, SurfaceProbe ground) {
            this.settings = settings;
            this.cone = cone;
            this.wanted = wanted;
            this.bounds = bounds;
            this.cell = cell;
            this.layout = layout;
            this.roots = roots;
            this.falls = falls;
            this.ground = ground;
            this.most = ORDER.stream().mapToInt(kind -> wanted.of(kind).height().maxInclusive()).max().orElseThrow();
            this.innermost = ConeShape.radiusAt(settings, cone, bounds, ConeShape.entranceFloor(cone, bounds, cell))
                    + settings.wallNoise().maxDisplacement() + FROM_THE_ENDS;
            this.outermost = cone.outerRadius() - FROM_THE_ENDS;
            this.across = 2 * (int) Math.ceil(outermost / ROOM_STEP) + 1;
            this.rooms = new Room[across * across];
        }

        /** One shape of each kind in turn, so that the first kinds leave room for the others. */
        List<EntranceShape> plan() {
            var found = new ArrayList<EntranceShape>();
            int[] open = openPlaces();
            int rounds = ORDER.stream().mapToInt(kind -> wanted.of(kind).count()).max().orElseThrow();
            for (int place = 0; open.length > 0 && place < rounds; place++) {
                for (EntranceShape.Kind kind : ORDER) {
                    if (place < wanted.of(kind).count()) {
                        find(kind, place, open, found);
                    }
                }
            }
            return found;
        }

        // The bowl cuts into the ground on a part of its circle that differs from hole to hole, so shapes are tried only there.
        private int[] openPlaces() {
            return IntStream.range(0, rooms.length)
                    .filter(place -> place % across % OPEN_STEP == 0 && place / across % OPEN_STEP == 0)
                    .filter(place -> {
                        int x = blockOf(cell.centreX(), place % across);
                        int z = blockOf(cell.centreZ(), place / across);
                        return isInReach(x, z) && rockOver(x, slopeAt(x, z), z) > 0;
                    }).toArray();
        }

        private void find(EntranceShape.Kind kind, int place, int[] open, List<EntranceShape> found) {
            int draws = HASH_BASE + kind.ordinal() * DRAWS_A_KIND + place * DRAWS_A_SHAPE;
            EntranceShapeSettings.Shape shape = wanted.of(kind);
            for (int attempt = 0; attempt < TRIES; attempt++) {
                int index = draws + 2 + attempt * DRAWS_A_TRY;
                int middle = open[(int) (unit(index) * open.length)];
                if (roomAt(middle % across, middle / across).isTaken()) {
                    continue;
                }
                // Later tries are smaller, down to the least of each range.
                double largest = Math.min(1, 1.5 * (1 - (double) attempt / TRIES));
                int x = blockOf(cell.centreX(), middle % across);
                int z = blockOf(cell.centreZ(), middle / across);
                var drawn = new EntranceShape(kind, cell.hash(), draws, ConeShape.turnOf(cell, x, z), cell.distanceToCentre(x, z),
                        sized(shape.across(), largest * unit(index + 1)), sized(shape.along(), largest * unit(index + 2)),
                        sized(shape.height(), largest * unit(index + 3)));
                if (takeRoom(drawn)) {
                    found.add(drawn);
                    return;
                }
            }
        }

        private double unit(int index) {
            return RavineCells.unit(cell.hash(), index);
        }

        private static double sized(InclusiveRange<Integer> range, double unit) {
            return range.minInclusive() + unit * (range.maxInclusive() - range.minInclusive());
        }

        /**
         * Takes the columns a shape moves, if it can have them all. Each must be clear of everything else up or down to the new
         * slope, and nearly all of them rock that the bowl cut into: outside the bowl, on ground lower than the slope or over a
         * cave there would be nothing to see of it.
         */
        private boolean takeRoom(EntranceShape drawn) {
            double angle = 2 * Math.PI * drawn.turn();
            int middleX = (int) Math.round(drawn.radius() * Math.cos(angle) / ROOM_STEP) + across / 2;
            int middleZ = (int) Math.round(drawn.radius() * Math.sin(angle) / ROOM_STEP) + across / 2;
            int wide = (int) Math.ceil(EntranceShape.FURTHEST * Math.hypot(drawn.across(), drawn.along()) / 2 / ROOM_STEP);
            int moved = 0;
            int sound = 0;
            var places = new ArrayList<Integer>();
            for (int placeZ = Math.max(0, middleZ - wide); placeZ <= Math.min(across - 1, middleZ + wide); placeZ++) {
                for (int placeX = Math.max(0, middleX - wide); placeX <= Math.min(across - 1, middleX + wide); placeX++) {
                    int x = blockOf(cell.centreX(), placeX);
                    int z = blockOf(cell.centreZ(), placeZ);
                    double lift = drawn.liftAt(x, z, ConeShape.turnOf(cell, x, z), cell.distanceToCentre(x, z));
                    if (lift == 0) {
                        continue;
                    }
                    Room room = roomAt(placeX, placeZ);
                    if (room.isTaken() || lift > room.up() || -lift > room.down()) {
                        return false;
                    }
                    places.add(placeZ * across + placeX);
                    if (Math.abs(lift) >= 1) {
                        moved++;
                        sound += room.rock() > Math.max(0, lift) ? 1 : 0;
                    }
                }
            }
            if (moved == 0 || sound < SOUND_SHARE * moved) {
                return false;
            }
            places.forEach(place -> rooms[place] = Room.TAKEN);
            return true;
        }

        private int blockOf(double axis, int place) {
            return (int) Math.floor(axis) + (place - across / 2) * ROOM_STEP;
        }

        private Room roomAt(int placeX, int placeZ) {
            int place = placeZ * across + placeX;
            if (rooms[place] == null) {
                rooms[place] = measure(blockOf(cell.centreX(), placeX), blockOf(cell.centreZ(), placeZ));
            }
            return rooms[place];
        }

        private Room measure(int x, int z) {
            if (!isInReach(x, z)) {
                return Room.TAKEN;
            }
            int y = slopeAt(x, z);
            for (Disc disc : layout.discs()) {
                // A shelf's bracket rests on the slope under it, and where the slope runs over its back the open part is near.
                if (layout.isSurface(disc) && disc.floor() + disc.bowl() > y - 2 * wanted.clearance()
                        && Math.hypot(x - disc.x(), z - disc.z()) < disc.radius() + wanted.clearance()) {
                    return Room.TAKEN;
                }
            }
            if (!isClear(x, y, z) || falls.isNear(x, z, wanted.clearance(), y - most, y + most)) {
                return Room.TAKEN;
            }
            return new Room(clearTowards(x, y, z, 1), clearTowards(x, y, z, -1), rockOver(x, y, z));
        }

        private boolean isInReach(int x, int z) {
            double radial = cell.distanceToCentre(x, z);
            return radial >= innermost && radial <= outermost;
        }

        private int slopeAt(int x, int z) {
            return (int) Math.floor(ConeShape.unevenEntranceSurface(settings, cone, bounds, cell, x, z));
        }

        private int rockOver(int x, int y, int z) {
            int rock = 0;
            if (ground.isRock(x, y - LOOK_STEP, z)) {
                while (rock <= most && ground.isRock(x, y + rock + 1, z)) {
                    rock += LOOK_STEP;
                }
            }
            return rock;
        }

        private int clearTowards(int x, int y, int z, int way) {
            int clear = 0;
            while (clear < most && isClear(x, y + way * (clear + LOOK_STEP), z)) {
                clear += LOOK_STEP;
            }
            return clear;
        }

        private boolean isClear(int x, int y, int z) {
            double clear = wanted.clearance();
            return Discs.domeDistance(layout, x, y, z) >= clear && Discs.rockDistance(layout, settings.discs(), x, y, z) >= clear
                    && roots.surfaceDistance(x, y, z, clear) >= clear;
        }
    }
}
