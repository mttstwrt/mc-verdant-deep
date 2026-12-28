package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The large shapes in one hole's wall (see {@link WallShapeSettings}), with those in the slope of its {@code entrance}, found
 * once for its cell and then only read. They are found last, round the discs, roots and falls as those already stand and where
 * the terrain's rock is whole, so having them moves none of the rest. Where shapes share a place the rock of one stands before
 * what another opens, so the wall still has one face along any line from the axis.
 */
final class WallShapes {
    static final WallShapes NONE = new WallShapes(List.of(), 0, EntranceShapes.NONE);
    /**
     * Blocks of rock kept whole behind a shape's face, and round the rock that stands out. The terrain's caves and aquifers run
     * through the wall, and would leave a shelf cut in two or an alcove without a floor.
     */
    static final int LINING = 3;
    private static final int HASH_BASE = 2_400_000;
    // Hash indices kept apart for each shape, and for each kind.
    private static final int DRAWS_A_TRY = 5;
    private static final int TRIES = 2000;
    private static final int DRAWS_A_SHAPE = DRAWS_A_TRY * TRIES + 2;
    private static final int DRAWS_A_KIND = 64 * DRAWS_A_SHAPE;
    // Blocks between the places in the wall that are looked at for room, up the wall and out from the axis, and round it at the
    // floor.
    private static final int ROOM_STEP = 3;
    // Of the wall round a shape, and of the rock behind an alcove, looked at every other place, this share has to be there.
    private static final double SOUND_SHARE = 0.75;
    private static final int SOUND_STEP = 2;
    // Two shapes of a kind this close would look like one.
    private static final int APART_FROM_ITS_KIND = 20;
    // Blocks round the wall by which the sides of shapes of two kinds may run into one another.
    private static final int RUN_TOGETHER = 6;
    // Blocks of wall left between the lowest shape and the floor, and between the highest and the entrance.
    private static final int OVER_THE_FLOOR = 5;
    private static final int UNDER_THE_ENTRANCE = 5;
    // The wall's squares: this many round the hole, each this many blocks high.
    private static final int SECTORS = 128;
    private static final int BAND = 8;
    private static final int CHUNK_SIZE = 16;
    // The kinds that need the most plain wall, in the order they are placed.
    private static final List<WallShape.Kind> LARGE = List.of(WallShape.Kind.SHELF, WallShape.Kind.RIB, WallShape.Kind.OVERHANG);

    private final List<WallShape> shapes;
    private final double reach;
    private final EntranceShapes entrance;
    private final int lowest;
    private final int bands;
    // The shapes in each square of the wall, or null where there is none, which is most of them.
    private final WallShape[][] squares;

    private WallShapes(List<WallShape> shapes, double reach, EntranceShapes entrance) {
        this.shapes = List.copyOf(shapes);
        this.reach = reach;
        this.entrance = entrance;
        this.lowest = shapes.stream().mapToInt(WallShape::lowest).min().orElse(0);
        this.bands = shapes.isEmpty() ? 0 : (shapes.stream().mapToInt(WallShape::highest).max().getAsInt() - lowest) / BAND + 1;
        this.squares = new WallShape[bands * SECTORS][];
        for (WallShape shape : shapes) {
            int from = (int) Math.floor((shape.turn() - shape.halfTurn()) * SECTORS);
            int to = (int) Math.floor((shape.turn() + shape.halfTurn()) * SECTORS);
            for (int band = (shape.lowest() - lowest) / BAND; band <= (shape.highest() - lowest) / BAND; band++) {
                for (int sector = from; sector <= to; sector++) {
                    add(band * SECTORS + Math.floorMod(sector, SECTORS), shape);
                }
            }
        }
    }

    private void add(int square, WallShape shape) {
        WallShape[] held = squares[square];
        WallShape[] more = held == null ? new WallShape[1] : Arrays.copyOf(held, held.length + 1);
        more[more.length - 1] = shape;
        squares[square] = more;
    }

    /** The shapes of a hole; none in the wall without a cone or without shapes in the settings. */
    static WallShapes of(
            RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout, RootLayout roots, DiscFalls falls,
            List<BoundingBox> buildings, SurfaceProbe ground) {
        EntranceShapes entrance = EntranceShapes.of(settings, bounds, cell, layout, roots, falls, ground);
        if (settings.cone().isEmpty() || settings.dressing().wallShapes().isEmpty()) {
            return new WallShapes(List.of(), 0, entrance);
        }
        WallShapeSettings wanted = settings.dressing().wallShapes().get();
        var planner = new Planner(settings, settings.cone().get(), wanted, bounds, cell, layout, roots, falls, buildings, ground);
        return new WallShapes(planner.plan(), Math.max(wanted.furthestIn(), wanted.furthestOut()), entrance);
    }

    List<WallShape> shapes() {
        return shapes;
    }

    /** The shapes in the slope of the hole's entrance bowl. */
    EntranceShapes entrance() {
        return entrance;
    }

    /** The furthest any shape may move the wall, in blocks towards or away from the axis; 0 where there is none. */
    double reach() {
        return reach;
    }

    /** Whether any shape moves the wall at this height, which is quicker to ask than {@link #offset}. */
    boolean reachHeight(double y) {
        return y >= lowest && y < lowest + bands * BAND;
    }

    /** How far outwards the wall is moved, {@code turn} of the way round the axis (0 to 1) and at height {@code y}. */
    double offset(double turn, double y) {
        return offsetWithout(null, turn, y);
    }

    /** What {@link #offset} would be if one of the shapes were not there. */
    double offsetWithout(WallShape without, double turn, double y) {
        if (!reachHeight(y)) {
            return 0;
        }
        WallShape[] here = squares[(int) ((y - lowest) / BAND) * SECTORS + Math.min((int) (turn * SECTORS), SECTORS - 1)];
        if (here == null) {
            return 0;
        }
        double opened = 0;
        double stood = 0;
        for (WallShape shape : here) {
            if (shape == without) {
                continue;
            }
            double offset = shape.offsetAt(shape.asideOf(turn), y);
            opened = Math.max(opened, offset);
            stood = Math.min(stood, offset);
        }
        return stood < 0 ? stood : opened;
    }

    /** What {@code /abyss audit} lists of each shape, in the order they were found. */
    List<WallShapeSummary> summaries(RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell) {
        var summaries = new ArrayList<WallShapeSummary>(shapes.size());
        for (WallShape shape : shapes) {
            int half = (int) Math.ceil(shape.halfTurn() * shape.around());
            int[] acrossAt = new int[shape.highest() - shape.lowest() + 1];
            int height = 0;
            int bottom = Integer.MAX_VALUE;
            int top = Integer.MIN_VALUE;
            double depth = 0;
            for (int aside = -half; aside <= half; aside++) {
                int up = 0;
                for (int y = Math.max(shape.lowest(), bounds.floorY()); y <= shape.highest(); y++) {
                    double moved = shape.offsetAt(aside, y);
                    if (shape.kind() == WallShape.Kind.ALCOVE) {
                        // The wall round its opening may itself be set back, over a shelf.
                        double turn = shape.turn() + aside / shape.around();
                        moved -= Math.max(0, offsetWithout(shape, turn - Math.floor(turn), y));
                    } else {
                        moved = -moved;
                    }
                    if (moved >= 1) {
                        up++;
                        acrossAt[y - shape.lowest()]++;
                        bottom = Math.min(bottom, y);
                        top = Math.max(top, y);
                        depth = Math.max(depth, moved);
                    }
                }
                height = Math.max(height, up);
            }
            int width = Arrays.stream(acrossAt).max().orElse(0);
            int y = Math.floorDiv(bottom + top, 2);
            double cos = Math.cos(2 * Math.PI * shape.turn());
            double sin = Math.sin(2 * Math.PI * shape.turn());
            double radius = ConeShape.wallRadiusAt(settings, cone, bounds, cell, cell.centreX() + cos, cell.centreZ() + sin, y);
            summaries.add(new WallShapeSummary(
                    cell.centreX(), cell.centreZ(), summaries.size(), shape.kind().name().toLowerCase(Locale.ROOT),
                    (int) Math.floor(cell.centreX() + radius * cos), y, (int) Math.floor(cell.centreZ() + radius * sin),
                    width, height, Math.round(depth * 10) / 10.0, Math.max(shape.level(), bounds.floorY())));
        }
        return List.copyOf(summaries);
    }

    /**
     * Calls {@code sink} with every block of the rock that is to be whole in and round the shapes of the chunk whose lowest
     * corner is {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive), with the plain rock of its depth. It is
     * for filling what the terrain and its carvers left open there.
     */
    static void forEachLiningBlock(
            RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell, CellDiscs cellDiscs,
            int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
        WallShapes walls = cellDiscs.walls();
        double noise = settings.wallNoise().maxDisplacement();
        for (WallShape shape : walls.shapes()) {
            int bottom = Math.max(Math.max(shape.lowest() - LINING, bounds.floorY()), minY);
            int top = Math.min(shape.highest() + LINING, maxY - 1);
            // The wall only comes in on the way up.
            double nearest = ConeShape.radiusAt(settings, cone, bounds, top) - noise - walls.reach();
            double furthest = ConeShape.radiusAt(settings, cone, bounds, bottom) + noise + walls.reach() + LINING;
            for (int x = minX; x < minX + CHUNK_SIZE; x++) {
                for (int z = minZ; z < minZ + CHUNK_SIZE; z++) {
                    double radial = cell.distanceToCentre(x, z);
                    if (radial < nearest || radial > furthest) {
                        continue;
                    }
                    double aside = shape.asideOf(ConeShape.turnOf(cell, x, z));
                    if (Math.abs(aside) > shape.halfTurn() * shape.around() + LINING) {
                        continue;
                    }
                    for (int y = bottom; y <= top; y++) {
                        double lining = shape.liningAt(aside, y);
                        // Asked in the order of their cost.
                        if (lining > 0 && radial - ConeShape.wallRadiusAt(settings, cone, bounds, cell, x, z, y) <= lining
                                && ConeShape.signedDistance(settings, cone, bounds, cell, cellDiscs.layout(), walls, x, y, z) >= 0) {
                            sink.accept(x, y, z, DiscBlocks.plainRockAt(y));
                        }
                    }
                }
            }
        }
    }

    /** Finds a hole's shapes. It is used once and thrown away. */
    private static final class Planner {
        private final RavineSettings settings;
        private final ConeSettings cone;
        private final WallShapeSettings wanted;
        private final RavineBounds bounds;
        private final RavineCell cell;
        private final DiscLayout layout;
        private final RootLayout roots;
        private final DiscFalls falls;
        private final List<BoundingBox> buildings;
        private final SurfaceProbe ground;
        private final List<WallShape> found = new ArrayList<>();
        // The places of the wall looked at so far, which tries that overlap share. A place is a column round the hole, a row up
        // the wall and a step out from the furthest a shape reaches in.
        private final int columns;
        private final int rows;
        private final int steps;
        private final double innermost;
        private final double[] wall;
        private final BitSet looked = new BitSet();
        private final BitSet free = new BitSet();
        private final BitSet sounded = new BitSet();
        private final BitSet sound = new BitSet();

        Planner(RavineSettings settings, ConeSettings cone, WallShapeSettings wanted, RavineBounds bounds, RavineCell cell, DiscLayout layout,
                RootLayout roots, DiscFalls falls, List<BoundingBox> buildings, SurfaceProbe ground) {
            this.settings = settings;
            this.cone = cone;
            this.wanted = wanted;
            this.bounds = bounds;
            this.cell = cell;
            this.layout = layout;
            this.roots = roots;
            this.falls = falls;
            this.buildings = buildings;
            this.ground = ground;
            this.columns = (int) Math.ceil(2 * Math.PI * ConeShape.radiusAt(settings, cone, bounds, bounds.floorY()) / ROOM_STEP);
            this.rows = (int) (ConeShape.entranceFloor(cone, bounds, cell) - bounds.floorY()) / ROOM_STEP + 1;
            this.innermost = -wanted.furthestIn() - wanted.clearance();
            this.steps = (int) Math.ceil((wanted.furthestOut() + Math.max(wanted.clearance(), LINING + ROOM_STEP) - innermost) / ROOM_STEP) + 1;
            this.wall = new double[columns * rows];
        }

        /**
         * Every other shape of each kind goes first, all the way round, and then the rest, or the first kinds would leave no
         * wall for the others. Alcoves fit between them and go last.
         */
        List<WallShape> plan() {
            for (int first = 0; first < 2; first++) {
                for (WallShape.Kind kind : LARGE) {
                    for (int place = first; place < wanted.of(kind).count(); place += 2) {
                        find(kind, place);
                    }
                }
            }
            for (int place = 0; place < wanted.alcoves().count(); place++) {
                find(WallShape.Kind.ALCOVE, place);
            }
            return found;
        }

        private void find(WallShape.Kind kind, int place) {
            int draws = HASH_BASE + kind.ordinal() * DRAWS_A_KIND + place * DRAWS_A_SHAPE;
            for (int attempt = 0; attempt < TRIES; attempt++) {
                WallShape drawn = draw(kind, wanted.of(kind), place, attempt, draws);
                if (drawn != null && isClearOfShapes(drawn) && hasRoom(drawn) && isInSoundRock(drawn)) {
                    found.add(drawn);
                    return;
                }
            }
        }

        /**
         * One try at a shape near its own share of the way round the hole, or null if the wall is not that high. The first tries
         * go by turns to the upper and the lower half of the wall, since the discs leave the most room low down. Ribs that go
         * low stand on the floor.
         */
        private WallShape draw(WallShape.Kind kind, WallShapeSettings.Shape shape, int place, int attempt, int draws) {
            int index = draws + 2 + attempt * DRAWS_A_TRY;
            double tried = (double) attempt / TRIES;
            // Later tries are smaller, down to the least of each range, and look further to either side.
            double most = Math.min(1, 1.5 * (1 - tried));
            double across = sized(shape.across(), most * unit(index + 2));
            double height = sized(shape.height(), most * unit(index + 3));
            double depth = sized(shape.depth(), most * unit(index + 4));
            double turn = (place + 0.5 + (unit(index) - 0.5) * (1 + 4 * Math.max(0, tried - 0.5))) / shape.count();
            turn -= Math.floor(turn);
            if (kind == WallShape.Kind.ALCOVE && attempt < TRIES / 2) {
                for (WallShape other : found) {
                    if (other.kind() == WallShape.Kind.SHELF && Math.abs(other.asideOf(turn)) < other.halfTurn() * other.around() - across / 2) {
                        return shaped(kind, draws, turn, other.level(), across, height, depth);
                    }
                }
            }
            var measured = new WallShape(kind, cell.hash(), draws, 0, 0, 1, across, height, depth, 0);
            // The foot of a rib may lie under the floor, so that the rib stands on it.
            double lowest = bounds.floorY() - measured.lowest()
                    + (kind == WallShape.Kind.RIB ? -Math.ceil(WallShape.FOOT * height) : OVER_THE_FLOOR);
            double highest = ConeShape.entranceFloor(cone, bounds, cell) - UNDER_THE_ENTRANCE - measured.highest();
            if (highest <= lowest) {
                return null;
            }
            double up = unit(index + 1);
            boolean upper = (place + attempt) % 2 == 0;
            double share = attempt >= TRIES / 2 ? up : (up + (upper ? 1 : 0)) / 2;
            if (kind == WallShape.Kind.RIB && !upper) {
                share = 0;
            }
            return shaped(kind, draws, turn, (int) Math.floor(lowest + share * (highest - lowest)), across, height, depth);
        }

        private WallShape shaped(WallShape.Kind kind, int draws, double turn, int level, double across, double height, double depth) {
            double radius = ConeShape.radiusAt(settings, cone, bounds, level);
            double lean = (radius - ConeShape.radiusAt(settings, cone, bounds, level + 8)) / 8;
            return new WallShape(kind, cell.hash(), draws, turn, level, 2 * Math.PI * radius, across, height, depth, lean);
        }

        private double unit(int index) {
            return RavineCells.unit(cell.hash(), index);
        }

        private static double sized(InclusiveRange<Integer> range, double unit) {
            return range.minInclusive() + unit * (range.maxInclusive() - range.minInclusive());
        }

        private boolean isClearOfShapes(WallShape drawn) {
            for (WallShape other : found) {
                // The way round is shorter higher up, so what is this far apart at one height is nearer at another.
                double apart = Math.abs(other.asideOf(drawn.turn())) - (other.halfTurn() + drawn.halfTurn()) * other.around();
                boolean near = drawn.lowest() - wanted.clearance() <= other.highest() && other.lowest() - wanted.clearance() <= drawn.highest();
                if (near && apart < leastApart(drawn.kind(), other.kind()) && !drawn.goesWith(other, wanted.clearance())) {
                    return false;
                }
            }
            return true;
        }

        private double leastApart(WallShape.Kind kind, WallShape.Kind other) {
            if (kind == other) {
                return APART_FROM_ITS_KIND;
            }
            // Rock that stands out may close off the end of a shelf, but not the side of an alcove.
            return kind == WallShape.Kind.ALCOVE || other == WallShape.Kind.ALCOVE ? 1.5 * wanted.clearance() : -RUN_TOGETHER;
        }

        /** Whether a shape and the clearance round it lie in plain wall, clear of all else and under the ground. */
        private boolean hasRoom(WallShape drawn) {
            int margin = wanted.clearance();
            double half = drawn.halfTurn() + margin / drawn.around();
            int firstRow = Math.max(0, Math.floorDiv(drawn.lowest() - margin - bounds.floorY(), ROOM_STEP));
            int lastRow = Math.min(rows - 1, Math.ceilDiv(drawn.highest() + margin - bounds.floorY(), ROOM_STEP));
            int firstColumn = (int) Math.floor((drawn.turn() - half) * columns);
            int lastColumn = (int) Math.ceil((drawn.turn() + half) * columns);
            for (int row = firstRow; row <= lastRow; row++) {
                for (int column = firstColumn; column <= lastColumn; column++) {
                    if (!isPlainWall(drawn, Math.floorMod(column, columns), row)) {
                        return false;
                    }
                }
            }
            return isUnderGround(drawn, half);
        }

        // From the clearance in front of the wall, plain or moved, to the clearance behind it.
        private boolean isPlainWall(WallShape drawn, int column, int row) {
            int y = bounds.floorY() + row * ROOM_STEP;
            double aside = drawn.asideOf((double) column / columns);
            double in = 0;
            double out = 0;
            // A shape can start at its full depth from one block to the next, as an overhang's lip does, so each place answers
            // for every height nearer to it than to the next place, and for its sides as far.
            for (int up = -(ROOM_STEP / 2); up <= ROOM_STEP / 2; up++) {
                for (int side = -1; side <= 1; side++) {
                    double offset = drawn.offsetAt(aside + side * ROOM_STEP / 2.0, y + up);
                    in = Math.min(in, offset);
                    out = Math.max(out, offset);
                }
            }
            int from = (int) ((in - wanted.clearance() - innermost) / ROOM_STEP);
            int to = (int) Math.ceil((out + wanted.clearance() - innermost) / ROOM_STEP);
            int first = (row * columns + column) * steps;
            for (int step = from; step <= to; step++) {
                if (!looked.get(first + step)) {
                    looked.set(first + step);
                    free.set(first + step, isFree(column, row, y, innermost + step * ROOM_STEP));
                }
                if (!free.get(first + step)) {
                    return false;
                }
            }
            return true;
        }

        // The clearance is already in where a shape asks, so this only has to cover the gap from one place to the next.
        private boolean isFree(int column, int row, int y, double out) {
            double angle = 2 * Math.PI * column / columns;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double radius = wallAt(column, row) + out;
            double x = cell.centreX() + radius * cos;
            double z = cell.centreZ() + radius * sin;
            int blockX = (int) Math.floor(x);
            int blockZ = (int) Math.floor(z);
            for (BoundingBox building : buildings) {
                if (building.isInside(blockX, y, blockZ)) {
                    return false;
                }
            }
            return radius > ConeShape.clearAt(cone, bounds, y)
                    && Discs.domeDistance(layout, x, y, z) > 0 && Discs.rockDistance(layout, settings.discs(), x, y, z) > 0
                    && !falls.isNear(blockX, y, blockZ) && roots.surfaceDistance(x, y, z, ROOM_STEP) >= ROOM_STEP / 2.0;
        }

        private double wallAt(int column, int row) {
            int place = row * columns + column;
            if (wall[place] == 0) {
                double angle = 2 * Math.PI * column / columns;
                wall[place] = ConeShape.wallRadiusAt(
                        settings, cone, bounds, cell, cell.centreX() + Math.cos(angle), cell.centreZ() + Math.sin(angle), bounds.floorY() + row * ROOM_STEP);
            }
            return wall[place];
        }

        /**
         * Whether the terrain has rock there. Where one of its large caves has already broken the wall open, the lining of a
         * shape would be a thin shell standing in the cave. A cave behind rock that stands out does no harm, as that is solid.
         */
        private boolean isInSoundRock(WallShape drawn) {
            int margin = wanted.clearance();
            double half = drawn.halfTurn() + margin / drawn.around();
            int firstColumn = (int) Math.floor((drawn.turn() - half) * columns);
            int lastColumn = (int) Math.ceil((drawn.turn() + half) * columns);
            int firstRow = Math.max(0, Math.floorDiv(drawn.lowest() - margin - bounds.floorY(), ROOM_STEP));
            int lastRow = Math.min(rows - 1, Math.ceilDiv(drawn.highest() + margin - bounds.floorY(), ROOM_STEP));
            int asked = 0;
            int round = 0;
            int behind = 0;
            for (int row = firstRow; row <= lastRow; row += SOUND_STEP) {
                for (int column = firstColumn; column <= lastColumn; column += SOUND_STEP) {
                    int place = Math.floorMod(column, columns);
                    asked++;
                    round += isRock(place, row, ROOM_STEP) ? 1 : 0;
                    if (drawn.kind() == WallShape.Kind.ALCOVE) {
                        double offset = drawn.offsetAt(drawn.asideOf((double) place / columns), bounds.floorY() + row * ROOM_STEP);
                        behind += isRock(place, row, offset + LINING + ROOM_STEP) ? 1 : 0;
                    }
                }
            }
            return round >= SOUND_SHARE * asked && (drawn.kind() != WallShape.Kind.ALCOVE || behind >= SOUND_SHARE * asked);
        }

        // Whether the terrain is rock this far behind the wall.
        private boolean isRock(int column, int row, double behind) {
            int step = (int) Math.round((behind - innermost) / ROOM_STEP);
            int place = (row * columns + column) * steps + step;
            if (!sounded.get(place)) {
                sounded.set(place);
                double angle = 2 * Math.PI * column / columns;
                double radius = wallAt(column, row) + innermost + step * ROOM_STEP;
                int x = (int) Math.floor(cell.centreX() + radius * Math.cos(angle));
                int z = (int) Math.floor(cell.centreZ() + radius * Math.sin(angle));
                int y = bounds.floorY() + row * ROOM_STEP;
                sound.set(place, ground.isRock(x, y, z));
            }
            return sound.get(place);
        }

        // The ground outside the mouth may fall away below the entrance on its downhill side.
        private boolean isUnderGround(WallShape drawn, double half) {
            int need = drawn.highest() + wanted.clearance();
            double radius = drawn.around() / (2 * Math.PI) + wanted.furthestOut() + settings.wallNoise().maxDisplacement();
            for (int side = -1; side <= 1; side++) {
                double angle = 2 * Math.PI * (drawn.turn() + side * half);
                int x = (int) Math.floor(cell.centreX() + radius * Math.cos(angle));
                int z = (int) Math.floor(cell.centreZ() + radius * Math.sin(angle));
                if (ground.heightAt(x, z, bounds.topY()) < need) {
                    return false;
                }
            }
            return true;
        }
    }
}
