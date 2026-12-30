package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * The roots of one hole (see {@link RootSettings}), and which of them come near each chunk. Like the hole's discs they
 * depend only on the settings, the heights the hole lies between, the cell and the ground over it, so they are grown once
 * for a cell and then only read, which makes them safe to share between worker threads.
 */
final class RootLayout {
    static final RootLayout NONE = new RootLayout(List.of());
    private static final int CHUNK_SIZE = 16;

    private final List<Root> roots;
    private final int firstX;
    private final int firstZ;
    private final int across;
    private final List<List<Stretch>> chunks;

    /** The part of a root from one knot to the next: {@code knot} is the first of the two. */
    record Stretch(int root, int knot) {}

    RootLayout(List<Root> roots) {
        this.roots = List.copyOf(roots);
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Root root : roots) {
            for (Root.Knot knot : root.knots()) {
                minX = Math.min(minX, chunkOf(knot.x() - knot.radius()));
                maxX = Math.max(maxX, chunkOf(knot.x() + knot.radius()));
                minZ = Math.min(minZ, chunkOf(knot.z() - knot.radius()));
                maxZ = Math.max(maxZ, chunkOf(knot.z() + knot.radius()));
            }
        }
        this.firstX = roots.isEmpty() ? 0 : minX;
        this.firstZ = roots.isEmpty() ? 0 : minZ;
        this.across = roots.isEmpty() ? 0 : maxX - minX + 1;
        int down = roots.isEmpty() ? 0 : maxZ - minZ + 1;
        var lists = new ArrayList<List<Stretch>>(across * down);
        for (int i = 0; i < across * down; i++) {
            lists.add(new ArrayList<>());
        }
        for (int r = 0; r < roots.size(); r++) {
            List<Root.Knot> knots = roots.get(r).knots();
            for (int k = 0; k + 1 < knots.size(); k++) {
                Root.Knot from = knots.get(k);
                Root.Knot to = knots.get(k + 1);
                double reach = Math.max(from.radius(), to.radius());
                for (int chunkX = chunkOf(Math.min(from.x(), to.x()) - reach); chunkX <= chunkOf(Math.max(from.x(), to.x()) + reach); chunkX++) {
                    for (int chunkZ = chunkOf(Math.min(from.z(), to.z()) - reach); chunkZ <= chunkOf(Math.max(from.z(), to.z()) + reach); chunkZ++) {
                        lists.get((chunkZ - firstZ) * across + chunkX - firstX).add(new Stretch(r, k));
                    }
                }
            }
        }
        this.chunks = lists.stream().map(List::copyOf).toList();
    }

    /** The roots of a hole whose discs are {@code layout}; none without a cone or without roots in the settings. */
    static RootLayout of(RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout, SurfaceProbe ground) {
        if (settings.roots().isEmpty() || settings.cone().isEmpty()) {
            return NONE;
        }
        // Bowl platforms may climb above the surveyed lip; their links need the actual wall and ground at those heights.
        int surveyTop = Math.max(bounds.topY(), (int) Math.ceil(layout.discs().stream()
                .mapToDouble(disc -> disc.floor() + disc.height()).max().orElse(bounds.topY())));
        var space = new RootSpace(settings, settings.cone().get(), bounds, cell, layout, new HoleGround(ground, surveyTop));
        return new RootLayout(RootRoutes.grow(space, settings.roots().get()));
    }

    private static int chunkOf(double coordinate) {
        return Math.floorDiv((int) Math.floor(coordinate), CHUNK_SIZE);
    }

    /** Just the occupied chunks of one root, in a fixed order. */
    void visit(BiConsumer<Integer, Integer> sink) {
        for (int i = 0; i < chunks.size(); i++) {
            if (!chunks.get(i).isEmpty()) {
                sink.accept((firstX + i % across) * CHUNK_SIZE, (firstZ + i / across) * CHUNK_SIZE);
            }
        }
    }

    /** Every root, in a fixed order. */
    List<Root> roots() {
        return roots;
    }

    /** Test a whole proposed column, rejecting distant stretches before doing any voxel tests. */
    boolean intersects(int x, int z, int bottom, int top) {
        for (Stretch stretch : near(x, z)) {
            List<Root.Knot> knots = roots.get(stretch.root()).knots();
            Root.Knot a = knots.get(stretch.knot());
            Root.Knot b = knots.get(stretch.knot() + 1);
            double r = Math.max(a.radius(), b.radius());
            if (top < Math.min(a.y(), b.y()) - r || bottom > Math.max(a.y(), b.y()) + r
                    || x < Math.min(a.x(), b.x()) - r || x > Math.max(a.x(), b.x()) + r
                    || z < Math.min(a.z(), b.z()) - r || z > Math.max(a.z(), b.z()) + r) {
                continue;
            }
            for (int y = bottom; y <= top; y++) {
                if (distanceTo(a, b, x, y, z) <= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * How far a point is from the wood of the nearest root, up to {@code cap}: 0 inside a root, {@code cap} where none is
     * nearer. Looks at the stretches indexed for the chunks the cap reaches into.
     */
    double surfaceDistance(double x, double y, double z, double cap) {
        double nearest = cap;
        int fromX = Math.floorDiv((int) Math.floor(x - cap), CHUNK_SIZE);
        int toX = Math.floorDiv((int) Math.floor(x + cap), CHUNK_SIZE);
        int fromZ = Math.floorDiv((int) Math.floor(z - cap), CHUNK_SIZE);
        int toZ = Math.floorDiv((int) Math.floor(z + cap), CHUNK_SIZE);
        for (int chunkX = fromX; chunkX <= toX; chunkX++) {
            for (int chunkZ = fromZ; chunkZ <= toZ; chunkZ++) {
                for (Stretch stretch : near(chunkX * CHUNK_SIZE, chunkZ * CHUNK_SIZE)) {
                    List<Root.Knot> knots = roots.get(stretch.root()).knots();
                    nearest = Math.min(nearest, distanceTo(knots.get(stretch.knot()), knots.get(stretch.knot() + 1), x, y, z));
                }
            }
        }
        return Math.max(nearest, 0);
    }

    // From a point to the surface of a stretch: the line between its knots, thickened by their radii in between.
    private static double distanceTo(Root.Knot from, Root.Knot to, double x, double y, double z) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        double dz = to.z() - from.z();
        double length = dx * dx + dy * dy + dz * dz;
        double t = length == 0 ? 0 : Math.clamp(((x - from.x()) * dx + (y - from.y()) * dy + (z - from.z()) * dz) / length, 0, 1);
        double ox = from.x() + dx * t - x;
        double oy = from.y() + dy * t - y;
        double oz = from.z() + dz * t - z;
        return Math.sqrt(ox * ox + oy * oy + oz * oz) - (from.radius() + (to.radius() - from.radius()) * t);
    }

    List<Stretch> near(int minX, int minZ) {
        int chunkX = Math.floorDiv(minX, CHUNK_SIZE) - firstX;
        int chunkZ = Math.floorDiv(minZ, CHUNK_SIZE) - firstZ;
        if (chunkX < 0 || chunkX >= across || chunkZ < 0 || chunkZ * across + chunkX >= chunks.size()) {
            return List.of();
        }
        return chunks.get(chunkZ * across + chunkX);
    }
}
