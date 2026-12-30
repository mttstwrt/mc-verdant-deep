package dev.syrval.verdantdeep.ravine;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;

/**
 * The blocks of one chunk that are root (see {@link RootSettings}), and the wood of each. A block is root if it is within
 * the root's radius of the line down the root's middle, whatever was there: air, the wall, a platform or the floor. Each
 * chunk finds its own blocks from the hole's roots alone, so the result is the same whatever order chunks generate in.
 *
 * <p>A stretch of root takes the wood of the disc nearest to it whose theme names one (see {@link DiscTheme#rootWood()}), or
 * the settings' own wood where none is within reach. Where two different woods are about as near, it is one or the other in
 * patches along the root, more of the nearer the nearer it is.
 *
 * <p>Also the places under those blocks where the roots grow something (see {@link RootSettings.Growth}).
 */
final class RootBlocks {
    private static final int CHUNK_SIZE = 16;
    private static final int WOOD_HASH_BASE = 1_200_000;
    private static final int GROWTH_HASH_BASE = 1_400_000;
    // Blocks along a root from one patch of a wood to the next, about, where two woods share it.
    private static final double PATCH = 10;
    // A root's underside is where a block lies at least this share of the root's radius under the line down its middle: the
    // lowest part of its round. From its flanks a light would shine onto its top.
    private static final double UNDER = 0.7;

    private RootBlocks() {}

    /** The two woods a place is between and how much of it is the first, which is never the lesser share. */
    record Mix(RootWood first, RootWood second, double share) {}

    /** The blocks of the chunk whose lowest corner is {@code (minX, minZ)}, between {@code minY} and {@code maxY} (exclusive). */
    static void forEach(RavineSettings settings, RavineCell cell, CellDiscs cellDiscs, int minX, int minZ, int minY, int maxY, DiscBlockSink sink) {
        RootLayout layout = cellDiscs.roots();
        List<RootLayout.Stretch> stretches = layout.near(minX, minZ);
        Optional<Slab> slab = slabOf(layout, stretches, minX, minZ, minY, maxY);
        if (slab.isEmpty()) {
            return;
        }
        // The wood of a stretch is the same for every block of it, so it is worked out once, and only for stretches that
        // turn out to hold a block of this chunk.
        RootWood[] woods = new RootWood[stretches.size()];
        slab.get().forEach((x, y, z, inside, stretch) -> {
            if (woods[stretch] == null) {
                woods[stretch] = woodOf(settings, cell, cellDiscs, layout, stretches.get(stretch));
            }
            sink.accept(x, y, z, woods[stretch].blockAt(inside));
        });
    }

    /**
     * The places under the roots of the chunk whose lowest corner is {@code (minX, minZ)} where something is grown (see
     * {@link RootSettings.Growth}), each with what is grown there. A place is the block under a root block that has no root
     * under it and lies on its root's underside, drawn for from the cell's hash and the block's own coordinates, so the
     * places are the same whatever order chunks generate in. Whether a place is open is for the caller to ask of the world:
     * a root runs into the wall, a platform and the floor alike.
     */
    static void forEachGrowth(RavineSettings settings, RavineCell cell, CellDiscs cellDiscs, int minX, int minZ, int minY, int maxY, DiscGrowthSink sink) {
        if (settings.roots().isEmpty() || settings.roots().get().growth().isEmpty()) {
            return;
        }
        RootLayout layout = cellDiscs.roots();
        List<RootLayout.Stretch> stretches = layout.near(minX, minZ);
        Optional<Slab> slab = slabOf(layout, stretches, minX, minZ, minY, maxY);
        if (slab.isEmpty()) {
            return;
        }
        List<RootSettings.Growth> growth = settings.roots().get().growth();
        // One growth at a time, in the order listed, as on a disc: what is listed later finds what was listed earlier there.
        for (int g = 0; g < growth.size(); g++) {
            RootSettings.Growth each = growth.get(g);
            int index = GROWTH_HASH_BASE + g;
            slab.get().forEachLowest((x, y, z, inside, stretch) -> {
                List<Root.Knot> knots = layout.roots().get(stretches.get(stretch).root()).knots();
                Root.Knot from = knots.get(stretches.get(stretch).knot());
                Root.Knot to = knots.get(stretches.get(stretch).knot() + 1);
                double along = alongOf(from, to, x, y, z);
                double radius = from.radius() + along * (to.radius() - from.radius());
                double under = from.y() + along * (to.y() - from.y()) - y;
                if (y > minY && radius >= each.minRadius() && under >= UNDER * radius
                        && RavineCells.unitAt(cell.hash(), index, x, y, z) * each.every() < 1) {
                    sink.accept(x, y - 1, z, each.feature(), DiscTheme.Surface.UNDERSIDE);
                }
            });
        }
    }

    /** Rasterize one link with the same inclusion test as the painter, before chunks exist. */
    static void visit(Root root, Consumer<BlockPos> sink) {
        RootLayout layout = new RootLayout(List.of(root));
        layout.visit((x, z) -> slabOf(layout, layout.near(x, z), x, z, Integer.MIN_VALUE, Integer.MAX_VALUE)
                .ifPresent(slab -> slab.forEach((px, y, pz, inside, stretch) -> sink.accept(new BlockPos(px, y, pz)))));
    }

    // The part of the chunk its roots reach, with every block of them taken; empty where no root comes near.
    private static Optional<Slab> slabOf(
            RootLayout layout, List<RootLayout.Stretch> stretches, int minX, int minZ, int minY, int maxY) {
        if (stretches.isEmpty()) {
            return Optional.empty();
        }
        double lowest = Double.POSITIVE_INFINITY;
        double highest = Double.NEGATIVE_INFINITY;
        for (RootLayout.Stretch stretch : stretches) {
            for (Root.Knot knot : endsOf(layout, stretch)) {
                lowest = Math.min(lowest, knot.y() - knot.radius());
                highest = Math.max(highest, knot.y() + knot.radius());
            }
        }
        int bottom = Math.max(minY, (int) Math.ceil(lowest));
        int top = Math.min(maxY - 1, (int) Math.floor(highest));
        if (top < bottom) {
            return Optional.empty();
        }
        var slab = new Slab(minX, minZ, bottom, top);
        for (int i = 0; i < stretches.size(); i++) {
            slab.take(endsOf(layout, stretches.get(i)), i);
        }
        return Optional.of(slab);
    }

    // How far along the line from one knot to the next the point of it nearest to a block is: 0 at the first, 1 at the second.
    private static double alongOf(Root.Knot from, Root.Knot to, int x, int y, int z) {
        double alongX = to.x() - from.x();
        double alongY = to.y() - from.y();
        double alongZ = to.z() - from.z();
        double length = alongX * alongX + alongY * alongY + alongZ * alongZ;
        return length < 1e-12 ? 0 : Math.clamp(((x - from.x()) * alongX + (y - from.y()) * alongY + (z - from.z()) * alongZ) / length, 0, 1);
    }

    private static List<Root.Knot> endsOf(RootLayout layout, RootLayout.Stretch stretch) {
        List<Root.Knot> knots = layout.roots().get(stretch.root()).knots();
        return List.of(knots.get(stretch.knot()), knots.get(stretch.knot() + 1));
    }

    // The wood of one stretch: of the two its place is between, the first where the patch it lies in says so.
    private static RootWood woodOf(RavineSettings settings, RavineCell cell, CellDiscs cellDiscs, RootLayout layout, RootLayout.Stretch stretch) {
        Root.Knot knot = layout.roots().get(stretch.root()).knots().get(stretch.knot());
        Mix mix = mixAt(settings, cellDiscs, knot.x(), knot.y(), knot.z());
        // Whole rows of the smooth values are a root each, so no root's patches line up with another's.
        double patch = RavineCells.shareBelow(RavineCells.smoothAt(cell.hash(), WOOD_HASH_BASE, stretch.knot() / PATCH, stretch.root()));
        return patch < mix.share() ? mix.first() : mix.second();
    }

    /**
     * The woods a place is between. Each disc whose theme names a wood offers it from as far away as the place is from the
     * disc's platform and dome, and the settings' own wood is offered from {@code wood_reach} away everywhere. The nearest
     * offer is the first wood and the nearest of a different wood the second, and the first has all of the place where the
     * second is {@code wood_blend} further off or more, down to half where they are as near as each other.
     */
    static Mix mixAt(RavineSettings settings, CellDiscs cellDiscs, double x, double y, double z) {
        RootSettings roots = settings.roots().orElseThrow();
        RootWood first = roots.wood();
        double nearest = roots.woodReach();
        RootWood second = roots.wood();
        double next = Double.POSITIVE_INFINITY;
        List<Disc> discs = cellDiscs.layout().discs();
        for (int i = 0; i < discs.size(); i++) {
            Optional<RootWood> wood = cellDiscs.themes().get(i).flatMap(DiscTheme::rootWood);
            if (wood.isEmpty()) {
                continue;
            }
            double away = awayFrom(discs.get(i), settings.discs(), x, y, z);
            if (away < nearest) {
                // What was nearest is now the nearest of another wood, unless it was this same wood.
                if (!first.equals(wood.get())) {
                    second = first;
                    next = nearest;
                }
                first = wood.get();
                nearest = away;
            } else if (away < next && !first.equals(wood.get())) {
                second = wood.get();
                next = away;
            }
        }
        return new Mix(first, second, 0.5 + 0.5 * Math.clamp((next - nearest) / roots.woodBlend(), 0, 1));
    }

    // How far a point is from a disc's platform and the dome over it: 0 inside them.
    private static double awayFrom(Disc disc, DiscShape shape, double x, double y, double z) {
        double beside = Math.max(0, Math.hypot(x - disc.x(), z - disc.z()) - disc.radius());
        double under = disc.floor() - shape.floorThickness() - y;
        double over = y - (disc.floor() + disc.height());
        return Math.hypot(beside, Math.max(0, Math.max(under, over)));
    }

    @FunctionalInterface
    private interface SlabSink {
        void accept(int x, int y, int z, double inside, int stretch);
    }

    /**
     * The part of a chunk between two heights, and for each of its blocks how far inside a root its centre is and which
     * stretch that root is: the one the block is deepest in, where roots run into one another.
     */
    private static final class Slab {
        private final int minX;
        private final int minZ;
        private final int bottom;
        private final int top;
        private final float[] inside;
        private final int[] stretch;

        Slab(int minX, int minZ, int bottom, int top) {
            this.minX = minX;
            this.minZ = minZ;
            this.bottom = bottom;
            this.top = top;
            this.inside = new float[CHUNK_SIZE * CHUNK_SIZE * (top - bottom + 1)];
            this.stretch = new int[inside.length];
            Arrays.fill(inside, -1);
        }

        // Every block of the slab within the root's radius of the line from one knot to the next.
        void take(List<Root.Knot> ends, int index) {
            Root.Knot from = ends.get(0);
            Root.Knot to = ends.get(1);
            double reach = Math.max(from.radius(), to.radius());
            double alongX = to.x() - from.x();
            double alongY = to.y() - from.y();
            double alongZ = to.z() - from.z();
            double length = alongX * alongX + alongY * alongY + alongZ * alongZ;
            for (int y = Math.max(bottom, (int) Math.ceil(Math.min(from.y(), to.y()) - reach)); y <= Math.min(top, (int) Math.floor(Math.max(from.y(), to.y()) + reach)); y++) {
                for (int z = Math.max(minZ, (int) Math.ceil(Math.min(from.z(), to.z()) - reach)); z <= Math.min(minZ + CHUNK_SIZE - 1, (int) Math.floor(Math.max(from.z(), to.z()) + reach)); z++) {
                    for (int x = Math.max(minX, (int) Math.ceil(Math.min(from.x(), to.x()) - reach)); x <= Math.min(minX + CHUNK_SIZE - 1, (int) Math.floor(Math.max(from.x(), to.x()) + reach)); x++) {
                        double along = length < 1e-12 ? 0 : Math.clamp(((x - from.x()) * alongX + (y - from.y()) * alongY + (z - from.z()) * alongZ) / length, 0, 1);
                        double dx = x - from.x() - along * alongX;
                        double dy = y - from.y() - along * alongY;
                        double dz = z - from.z() - along * alongZ;
                        double in = from.radius() + along * (to.radius() - from.radius()) - Math.sqrt(dx * dx + dy * dy + dz * dz);
                        int at = ((y - bottom) * CHUNK_SIZE + z - minZ) * CHUNK_SIZE + x - minX;
                        if (in >= 0 && in > inside[at]) {
                            inside[at] = (float) in;
                            stretch[at] = index;
                        }
                    }
                }
            }
        }

        // From the lowest level up, and each level a row at a time: the same order every time.
        void forEach(SlabSink sink) {
            for (int at = 0; at < inside.length; at++) {
                if (inside[at] >= 0) {
                    sink.accept(minX + at % CHUNK_SIZE, bottom + at / (CHUNK_SIZE * CHUNK_SIZE), minZ + at / CHUNK_SIZE % CHUNK_SIZE, inside[at], stretch[at]);
                }
            }
        }

        // The same, of the blocks with no root under them.
        void forEachLowest(SlabSink sink) {
            int level = CHUNK_SIZE * CHUNK_SIZE;
            for (int at = 0; at < inside.length; at++) {
                if (inside[at] >= 0 && (at < level || inside[at - level] < 0)) {
                    sink.accept(minX + at % CHUNK_SIZE, bottom + at / level, minZ + at / CHUNK_SIZE % CHUNK_SIZE, inside[at], stretch[at]);
                }
            }
        }
    }
}
