package dev.syrval.verdantdeep.ravine;

import dev.syrval.verdantdeep.VerdantDeep;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * The ruins built into some of the alcoves of a cone's wall, found once for a hole and then only read. Each is two pieces that
 * face the hole on one line: a <i>front</i> of arches and columns that closes the alcove off a few blocks behind its mouth, and
 * a <i>back</i> set against the rock at its end.
 *
 * <p>The front's template is wider and taller than any alcove, and {@link #holds} tells which of its blocks lie in its alcove.
 * So its masonry always ends against the rock, however the wall wavers there, and nothing of a ruin comes out past the wall's
 * face. An alcove already keeps its distance from the discs, roots, falls, buildings and the clear air round the axis (see
 * {@link WallShapeSettings#clearance}), and with that so does everything in it: a player walking on a root or along a wall
 * shelf has at least the three blocks over it that a link needs.
 *
 * <p>They are planned after the wall itself, so having them moves nothing else in it.
 */
final class WallRuins {
    static final WallRuins NONE = new WallRuins(List.of(), null);

    /** The size of the templates, which {@link #holds} knows a piece's own alcove by: both this wide, with a middle block. */
    static final int WIDTH = 41;
    static final int FRONT_DEPTH = 17;
    static final int BACK_DEPTH = 21;
    private static final int HALF_WIDTH = WIDTH / 2;
    // The columns either side of the middle arch, feet and all.
    private static final int MIDDLE_BAY = 5;
    // The next columns out, feet and all, without which a row of arches is only one arch.
    private static final int THREE_BAYS = 9;
    // The heights of the fronts' capitals, tallest first, and the blocks from there to the top of the arch over them.
    private static final int[] CAPITALS = {6, 4, 3};
    private static final int ARCH = 4;
    // Open blocks that show the lowest front up to the underside of its arch.
    private static final int LEAST_HEIGHT = 6;
    // From the front's columns to the back's middle layer at the least: the wall, a step, and the back's face and niche. The
    // rock may take the last block of the niche.
    private static final int LEAST_ROOM = 5;
    // From the last open block to the middle of the back's template, whose face is two blocks before that open block.
    private static final int BACK_MIDDLE = 7;
    private static final int DEEPEST = 40;
    // Turned this far off the blocks' own directions, a front would meet the two sides of its alcove at very different depths.
    private static final double MOST_ASKEW = Math.toRadians(33);
    // Blocks between a front and a disc that sees it from across the hole. Past the furthest the haze hides the wall.
    private static final double NEAREST_VIEW = 30;
    private static final double FURTHEST_VIEW = 95;
    private static final double EYES = 2.6;
    // Where a player stands on such a disc: near its edge, further in and at its middle, as shares of its radius.
    private static final double[] STANDS = {0.8, 0.4, 0};

    enum Kind {
        SHRINE, DOORWAY, COLLAPSED;

        // The tallest whose arch fits under a roof.
        private ResourceKey<StructureTemplatePool> front(int height) {
            int capital = CAPITALS[CAPITALS.length - 1];
            for (int i = CAPITALS.length - 1; i >= 0; i--) {
                capital = CAPITALS[i] + ARCH <= height ? CAPITALS[i] : capital;
            }
            return pool("front/" + label() + "_" + capital);
        }

        private ResourceKey<StructureTemplatePool> back() {
            return pool("back/" + label());
        }

        String label() {
            return name().toLowerCase(Locale.ROOT);
        }

        private static ResourceKey<StructureTemplatePool> pool(String name) {
            return ResourceKey.create(Registries.TEMPLATE_POOL, VerdantDeep.id("wall_ruins/" + name));
        }
    }

    /** A ruin in the alcove at {@code index} among the wall's shapes. */
    record WallRuin(int index, WallShape alcove, Kind kind, RuinSite front, RuinSite back, View view) {}

    /** The discs that see a place, and the nearest point on one of them that does. */
    record View(int discs, int x, int y, int z) {}

    private final List<WallRuin> ruins;
    private final Space space;
    // The alcove of each piece, by the corner its template is placed from.
    private final Map<BlockPos, WallShape> alcoves;

    private WallRuins(List<WallRuin> ruins, Space space) {
        this.ruins = List.copyOf(ruins);
        this.space = space;
        this.alcoves = new HashMap<>();
        for (WallRuin ruin : ruins) {
            alcoves.put(cornerOf(ruin.front(), FRONT_DEPTH), ruin.alcove());
            alcoves.put(cornerOf(ruin.back(), BACK_DEPTH), ruin.alcove());
        }
    }

    /** Where the template's first block lies once it is turned with its middle on the site. */
    static BlockPos cornerOf(RuinSite site, int depth) {
        Rotation turn = site.rotation().orElseThrow();
        return new BlockPos(site.x(), site.y(), site.z())
                .relative(turn.rotate(Direction.EAST), -HALF_WIDTH).relative(turn.rotate(Direction.SOUTH), -(depth / 2));
    }

    static WallRuins of(RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout, RootLayout roots, WallShapes walls) {
        Optional<WallRuinSettings> wanted = settings.dressing().wallRuins();
        if (wanted.isEmpty() || settings.cone().isEmpty()) {
            return NONE;
        }
        var space = new Space(settings, settings.cone().get(), bounds, cell, layout, roots, walls);
        return new WallRuins(plan(space, wanted.get()), space);
    }

    List<WallRuin> ruins() {
        return ruins;
    }

    Stream<RuinSite> sites() {
        return ruins.stream().flatMap(ruin -> Stream.of(ruin.front(), ruin.back()));
    }

    /** Whether something {@code reach} blocks across round {@code (x, z)}, from {@code bottom} to {@code top}, comes near one. */
    boolean isNear(int x, int z, int reach, int bottom, int top) {
        for (WallRuin ruin : ruins) {
            if (top >= ruin.alcove().lowest() - 2 && bottom <= ruin.alcove().highest() + 2
                    && Math.hypot(ruin.front().x() - x, ruin.front().z() - z) < ruin.alcove().halfTurn() * ruin.alcove().around() + reach) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a piece's block may stand here: in the open part of its own alcove, or in the floor under it. Its template may
     * reach into the alcoves over it and beside it, which can hold ruins too.
     *
     * @param corner where the piece's template was placed from
     */
    boolean holds(BlockPos corner, int x, int y, int z) {
        WallShape alcove = alcoves.get(corner);
        return alcove != null && y >= alcove.level() - 1 && y <= alcove.highest() && space.isIn(alcove, x, Math.max(y, alcove.level()), z);
    }

    List<WallRuinSummary> summaries(RavineCell cell) {
        return ruins.stream().map(ruin -> new WallRuinSummary(cell.centreX(), cell.centreZ(), ruin.index(), ruin.kind().label(),
                List.of(ruin.front(), ruin.back()), ruin.view().discs(), ruin.view().x(), ruin.view().y(), ruin.view().z())).toList();
    }

    /** Alcoves that the most discs see come first. */
    private static List<WallRuin> plan(Space space, WallRuinSettings wanted) {
        var alcoves = new ArrayList<Fit>();
        int count = 0;
        List<WallShape> shapes = space.walls().shapes();
        for (int i = 0; i < shapes.size(); i++) {
            if (shapes.get(i).kind() == WallShape.Kind.ALCOVE) {
                count++;
                fit(space, i, shapes.get(i)).ifPresent(alcoves::add);
            }
        }
        alcoves.sort(Comparator.comparingInt((Fit fit) -> -fit.view().discs()).thenComparingInt(Fit::index));
        int most = Math.min(wanted.countOf(count), alcoves.size());
        int base = DiscSites.WALL_RUINS.hashBase();
        int turn = (int) (RavineCells.unit(space.cell().hash(), base) * Kind.values().length);
        var found = new ArrayList<WallRuin>();
        for (Fit fit : alcoves.subList(0, most)) {
            // Each kind in turn, so that a hole shows all of them.
            Kind kind = Kind.values()[turn++ % Kind.values().length];
            if (kind == Kind.SHRINE && !fit.wide()) {
                kind = Kind.values()[turn++ % Kind.values().length];
            }
            long seed = RavineCells.bits(space.cell().hash(), base + 1 + fit.index());
            found.add(new WallRuin(fit.index(), shapes.get(fit.index()), kind, fit.site(fit.front(), kind.front(fit.height()), seed),
                    fit.site(fit.back(), kind.back(), seed), fit.view()));
        }
        return found;
    }

    /** The rotation that turns a template facing north to the side nearest to a direction. */
    static Rotation facing(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz)
                ? (dx > 0 ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90)
                : (dz > 0 ? Rotation.CLOCKWISE_180 : Rotation.NONE);
    }

    /** Where a ruin fits in an alcove: {@code front} and {@code back} are blocks into the rock from {@code (x, z)}. */
    private record Fit(int index, int x, int floor, int z, Rotation turn, int front, int back, boolean wide, int height, View view) {
        RuinSite site(int in, ResourceKey<StructureTemplatePool> pool, long seed) {
            Direction inwards = turn.rotate(Direction.SOUTH);
            return new RuinSite(x + in * inwards.getStepX(), floor - 1, z + in * inwards.getStepZ(), pool, 0, seed, Optional.empty(), Optional.of(turn));
        }
    }

    private static Optional<Fit> fit(Space space, int index, WallShape alcove) {
        double angle = 2 * Math.PI * alcove.turn();
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        // It faces the axis.
        double askew = Math.atan2(Math.min(Math.abs(cos), Math.abs(sin)), Math.max(Math.abs(cos), Math.abs(sin)));
        if (askew > MOST_ASKEW) {
            return Optional.empty();
        }
        int floor = alcove.level();
        double radius = space.face(alcove, space.cell().centreX() + cos, floor, space.cell().centreZ() + sin);
        Rotation turn = facing(-cos, -sin);
        var line = new Line(space, alcove, (int) Math.floor(space.cell().centreX() + radius * cos), floor,
                (int) Math.floor(space.cell().centreZ() + radius * sin), turn.rotate(Direction.SOUTH), turn.rotate(Direction.EAST));
        OptionalInt front = line.front();
        if (front.isEmpty()) {
            return Optional.empty();
        }
        int columns = front.getAsInt();
        int back = line.back(columns);
        int height = line.heightAt(columns);
        if (back - columns < LEAST_ROOM - 1 || height < LEAST_HEIGHT) {
            return Optional.empty();
        }
        return space.viewOf(line.x(0, columns) + 0.5, floor + 3.5, line.z(0, columns) + 0.5).map(view ->
                new Fit(index, line.x(0, 0), floor, line.z(0, 0), turn, columns,
                        Math.max(back, columns + LEAST_ROOM) + BACK_MIDDLE, line.isOpen(THREE_BAYS, floor + 2, columns)
                        && line.isOpen(-THREE_BAYS, floor + 2, columns), height, view));
    }

    /** An alcove by blocks into the rock and blocks to the side of a line through its middle. */
    private record Line(Space space, WallShape alcove, int x, int floor, int z, Direction in, Direction side) {
        int x(int aside, int into) {
            return x + aside * side.getStepX() + into * in.getStepX();
        }

        int z(int aside, int into) {
            return z + aside * side.getStepZ() + into * in.getStepZ();
        }

        boolean isOpen(int aside, int y, int into) {
            return space.isIn(alcove, x(aside, into), y, z(aside, into));
        }

        /** Where the columns can stand furthest out with rock at both ends of their row, and of the row before them, at every height. */
        OptionalInt front() {
            for (int into = 1; into < DEEPEST; into++) {
                if (isOpen(0, floor, into) && isOpen(-MIDDLE_BAY, floor + 1, into) && isOpen(MIDDLE_BAY, floor + 1, into)
                        && isClosed(into - 1) && isClosed(into)) {
                    return OptionalInt.of(into);
                }
            }
            return OptionalInt.empty();
        }

        private boolean isClosed(int into) {
            for (int y = floor; y <= alcove.highest(); y++) {
                for (int way = -1; way <= 1; way += 2) {
                    int aside = 0;
                    while (Math.abs(aside) <= HALF_WIDTH && isOpen(aside, y, into)) {
                        aside += way;
                    }
                    if (Math.abs(aside) > HALF_WIDTH || !space.isBehindFace(alcove, x(aside, into), y, z(aside, into))) {
                        return false;
                    }
                }
            }
            return true;
        }

        /** The last open block along the middle, three wide and as high as what stands there. */
        int back(int front) {
            int into = front;
            while (into < DEEPEST && isOpen(-1, floor + 3, into + 1) && isOpen(0, floor + 3, into + 1) && isOpen(1, floor + 3, into + 1)) {
                into++;
            }
            return into;
        }

        int heightAt(int into) {
            int height = 0;
            while (isOpen(0, floor + height, into)) {
                height++;
            }
            return height;
        }
    }

    /** The wall of a hole and all that stands in the hole. */
    private record Space(
            RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell, DiscLayout layout, RootLayout roots, WallShapes walls) {

        // Radius of the wall the alcove is set into, as the shapes beside it leave it.
        double face(WallShape alcove, double x, int y, double z) {
            return ConeShape.wallRadiusAt(settings, cone, bounds, cell, x, z, y) + Math.max(0, walls.offsetWithout(alcove, ConeShape.turnOf(cell, x, z), y));
        }

        // The wall leans in, so at the foot of an open block its face may be further back than beside the block.
        boolean isBehindFace(WallShape alcove, int x, int y, int z) {
            double radial = cell.distanceToCentre(x, z);
            return radial >= face(alcove, x, y, z) && radial >= face(alcove, x, alcove.level() - 1, z);
        }

        boolean isIn(WallShape alcove, int x, int y, int z) {
            double depth = alcove.offsetAt(alcove.asideOf(ConeShape.turnOf(cell, x, z)), y);
            return depth > 0 && isBehindFace(alcove, x, y, z)
                    && cell.distanceToCentre(x, z) < ConeShape.wallRadiusAt(settings, cone, bounds, cell, x, z, y) + depth;
        }

        /** The discs across the hole from which a player on their near half sees a point; empty if there is none. */
        Optional<View> viewOf(double x, double y, double z) {
            int discs = 0;
            double nearest = Double.MAX_VALUE;
            View view = null;
            for (Disc disc : layout.discs()) {
                double away = Math.hypot(x - disc.x(), z - disc.z());
                for (double share : STANDS) {
                    double out = Math.min(1, share * disc.radius() / away);
                    double eyeX = disc.x() + (x - disc.x()) * out;
                    double eyeZ = disc.z() + (z - disc.z()) * out;
                    double eyeY = disc.topBlockAt(out * away) + EYES;
                    double distance = Math.sqrt((x - eyeX) * (x - eyeX) + (y - eyeY) * (y - eyeY) + (z - eyeZ) * (z - eyeZ));
                    if (distance >= NEAREST_VIEW && distance <= FURTHEST_VIEW && isClear(eyeX, eyeY, eyeZ, x, y, z, distance)) {
                        discs++;
                        if (distance < nearest) {
                            nearest = distance;
                            view = new View(0, (int) Math.floor(eyeX), (int) Math.floor(eyeY - 1), (int) Math.floor(eyeZ));
                        }
                        break;
                    }
                }
            }
            return view == null ? Optional.empty() : Optional.of(new View(discs, view.x(), view.y(), view.z()));
        }

        private boolean isClear(double fromX, double fromY, double fromZ, double x, double y, double z, double distance) {
            for (double gone = 1; gone < distance - 1; gone++) {
                double share = gone / distance;
                double atX = fromX + (x - fromX) * share;
                double atY = fromY + (y - fromY) * share;
                double atZ = fromZ + (z - fromZ) * share;
                if (ConeShape.signedDistance(settings, cone, bounds, cell, layout, walls, atX, atY, atZ) >= 0
                        || Discs.rockDistance(layout, settings.discs(), atX, atY, atZ) <= 0 || roots.surfaceDistance(atX, atY, atZ, 1) <= 0) {
                    return false;
                }
            }
            return true;
        }
    }
}
