package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Where a dense bank spills over its disc's edge. The spills stand side by side with uneven gaps, starting from the side that
 * faces the hole's axis, wherever there is a clear drop with no root in the way. Where discs of about one height run into each
 * other, the mist crosses to the edge of the platform they make together. A disc with few such places also spills at the next
 * most open ones, since what grows on an edge can hold a spill back. One set so deep in the wall that no side drops has nowhere
 * to spill.
 */
final class DiscSpills {
    private static final int HASH_BASE = 2_202_000;
    private static final int HASHES_PER_DISC = 64;
    // Blocks of edge between the places looked at.
    private static final double SCAN = 2;
    // Platforms whose tops are this close in height make one floor, and the mist crosses this much of a neighbour's.
    private static final double LEVEL = 4;
    private static final int CROSSING = 12;
    // The column a spill falls down stands this far out from the edge, and is open where the nearest rock is this far away.
    private static final double OUTSIDE = 1.5;
    private static final double CLEARANCE = 0.5;
    // Open air is looked for this far down, a sample every STRIDE blocks. A rider stands about this high over its host.
    private static final int GOOD_DROP = 8;
    private static final int LEAST_DROP = 4;
    private static final int STRIDE = 2;
    private static final double FROM_A_ROOT = 2;
    // With fewer good places than this, a disc also uses poorer ones.
    private static final int ENOUGH = 3;

    private static final Comparator<Edge> OPENEST_FIRST =
            Comparator.comparing(Edge::rooted).thenComparing(Edge::drop, Comparator.reverseOrder());

    private final GasSettings.Spill spill;
    private final RavineSettings settings;
    private final RavineBounds bounds;
    private final RavineCell cell;
    private final CellDiscs discs;

    /** The edge on one side of a disc: how far from the disc's axis it is, how high its lip, how deep the drop under it and whether a root crosses it. */
    private record Edge(double angle, double fromAxis, double lip, int drop, boolean rooted) {
        boolean isGood() {
            return drop == GOOD_DROP && !rooted;
        }
    }

    DiscSpills(GasSettings.Spill spill, RavineSettings settings, RavineBounds bounds, RavineCell cell, CellDiscs discs) {
        this.spill = spill;
        this.settings = settings;
        this.bounds = bounds;
        this.cell = cell;
        this.discs = discs;
    }

    /** Empty where no side of the disc has an edge that drops {@link #LEAST_DROP} blocks. */
    List<GasSpill> of(int index) {
        Disc disc = disc(index);
        int[] floor = floorOf(disc);
        double facing = Math.atan2(cell.centreZ() - disc.z(), cell.centreX() - disc.x());
        int places = Math.max(1, (int) (2 * Math.PI * disc.radius() / SCAN));
        double step = 2 * Math.PI / places;
        List<Edge> taken = new ArrayList<>();
        List<Edge> poorer = new ArrayList<>();
        for (int place = 0; place < places && taken.size() < spill.most(); place++) {
            // Outwards from the side that faces the axis, to one side and the other in turn.
            double angle = facing + step * (place % 2 == 0 ? place / 2 : -(place + 1) / 2);
            if (isClearOf(taken, angle, disc, index)) {
                edgeAt(disc, floor, angle).ifPresent(edge -> (edge.isGood() ? taken : poorer).add(edge));
            }
        }
        poorer.sort(OPENEST_FIRST);
        for (Edge edge : poorer) {
            if (taken.size() < Math.min(ENOUGH, spill.most()) && isClearOf(taken, edge.angle(), disc, index)) {
                taken.add(edge);
            }
        }
        return IntStream.range(0, taken.size()).mapToObj(which -> at(disc, index, floor, taken.get(which), which)).toList();
    }

    // The gaps are three quarters to five quarters of the spacing, so that no two are alike.
    private boolean isClearOf(List<Edge> taken, double angle, Disc disc, int index) {
        double gap = spill.spacing() * (0.75 + 0.5 * draw(index, 2 * taken.size())) / disc.radius();
        return taken.stream().allMatch(other -> Math.abs(Math.IEEEremainder(angle - other.angle(), 2 * Math.PI)) >= gap);
    }

    private Disc disc(int index) {
        return discs.layout().discs().get(index);
    }

    private double draw(int index, int which) {
        return RavineCells.unit(cell.hash(), HASH_BASE + HASHES_PER_DISC * index + which);
    }

    // The disc and those that may continue its floor.
    private int[] floorOf(Disc disc) {
        double lip = disc.topAt(disc.radius());
        return IntStream.range(0, discs.layout().discs().size()).filter(i -> {
            Disc other = disc(i);
            return Math.hypot(other.x() - disc.x(), other.z() - disc.z()) < other.radius() + disc.radius() + CROSSING
                    && other.floor() < lip + LEVEL && other.topAt(other.radius()) > lip - LEVEL;
        }).toArray();
    }

    /** The first edge with a drop on that side, out from the disc's own edge as far as the floor goes on. */
    private Optional<Edge> edgeAt(Disc disc, int[] floor, double angle) {
        double lip = disc.topAt(disc.radius());
        for (int out = 0; out <= CROSSING; out += STRIDE) {
            double fromAxis = disc.radius() + out;
            double top = topAt(floor, lip, disc.x() + Math.cos(angle) * (fromAxis - 1), disc.z() + Math.sin(angle) * (fromAxis - 1));
            if (Double.isNaN(top)) {
                return Optional.empty();
            }
            double x = disc.x() + Math.cos(angle) * (fromAxis + OUTSIDE);
            double z = disc.z() + Math.sin(angle) * (fromAxis + OUTSIDE);
            int drop = dropAt(x, top, z);
            if (drop >= LEAST_DROP) {
                return Optional.of(new Edge(angle, fromAxis, top, drop, isRooted(x, top, z, drop)));
            }
        }
        return Optional.empty();
    }

    /** Height of the highest platform of the floor at a point, or NaN past its end. */
    private double topAt(int[] floor, double lip, double x, double z) {
        double top = Double.NaN;
        for (int i : floor) {
            Disc other = disc(i);
            double fromAxis = Math.hypot(x - other.x(), z - other.z());
            if (fromAxis <= other.radius() && Math.abs(other.topAt(fromAxis) - lip) <= LEVEL && !(other.topAt(fromAxis) <= top)) {
                top = other.topAt(fromAxis);
            }
        }
        return top;
    }

    /** How much open air there is down a column from just over the lip, up to {@link #GOOD_DROP}: 0 where a wall or a platform stands there. */
    private int dropAt(double x, double lip, double z) {
        for (int drop = -STRIDE; drop <= GOOD_DROP; drop += STRIDE) {
            if (!isOpen(x, lip - drop, z)) {
                return Math.max(0, drop - STRIDE);
            }
        }
        return GOOD_DROP;
    }

    private boolean isRooted(double x, double lip, double z, int drop) {
        for (int down = -STRIDE; down <= drop; down += STRIDE) {
            if (discs.roots().surfaceDistance(x, lip - down, z, FROM_A_ROOT) < FROM_A_ROOT) {
                return true;
            }
        }
        return false;
    }

    private boolean isOpen(double x, double y, double z) {
        return RavineShape.signedDistance(settings, bounds, cell, discs.layout(), discs.walls(), x, y, z) < -CLEARANCE
                && RavineShape.rockDistance(settings, bounds, cell, discs.layout(), discs.walls(), x, y, z) > CLEARANCE;
    }

    private GasSpill at(Disc disc, int index, int[] floor, Edge edge, int which) {
        double share = 0.7 + 0.6 * draw(index, 2 * which + 1);
        float radius = (float) (spill.radius() * share);
        // The whole source stands on the floor, so that what falls has crossed the edge.
        double fromAxis = Math.max(0, edge.fromAxis() - spill.inset() - radius);
        double x = disc.x() + Math.cos(edge.angle()) * fromAxis;
        double z = disc.z() + Math.sin(edge.angle()) * fromAxis;
        // A platform dishes towards its middle: level with the lip, the mist has no step to climb.
        int ground = (int) Math.ceil(edge.lip()) - 1;
        for (int i : floor) {
            Disc other = disc(i);
            double fromOther = Math.hypot(x - other.x(), z - other.z());
            if (fromOther <= other.radius() && Math.abs(other.topAt(fromOther) - edge.lip()) <= LEVEL) {
                ground = Math.max(ground, discs.grounds().get(i).topBlockAt((int) Math.floor(x), (int) Math.floor(z)));
            }
        }
        float rate = Math.min(GasSettings.MOST_RATE, (float) (spill.rate() * share));
        return new GasSpill(spill.medium(), x, ground + 1, z, radius, spill.height(), rate,
                (float) (Math.cos(edge.angle()) * spill.push()), (float) (Math.sin(edge.angle()) * spill.push()));
    }
}
