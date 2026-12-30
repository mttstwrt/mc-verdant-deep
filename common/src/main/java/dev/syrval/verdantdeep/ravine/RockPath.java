package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

/** Try chords between the rims. Oblique approaches give a climb room to rise, or skirt a root in the way. */
final class RockPath {
    private static final int SAMPLES = 32;
    private static final int MAX_LENGTH = 62;
    private static final int ATTEMPTS = 64;
    private static final int WIDTH = 5;

    private RockPath() {}

    private record Span(BlockPos a, BlockPos b, double length) {
        double along(int x, int z) {
            return ((x - a.getX()) * (b.getX() - a.getX()) + (z - a.getZ()) * (b.getZ() - a.getZ())) / length;
        }

        BlockPos floor(int x, int z) {
            double t = Math.clamp((along(x, z) - 2) / (length - 7), 0, 1);
            return new BlockPos(x, a.getY() + (int) Math.round(t * (b.getY() - a.getY())), z);
        }

        // Walk across voxel faces, including the intermediate column at every diagonal.
        List<BlockPos> route() {
            int x = a.getX();
            int z = a.getZ();
            int dx = b.getX() - x;
            int dz = b.getZ() - z;
            var path = new ArrayList<BlockPos>();
            path.add(a);
            while (x != b.getX() || z != b.getZ()) {
                int crossX = (2 * Math.abs(x - a.getX()) + 1) * Math.abs(dz);
                int crossZ = (2 * Math.abs(z - a.getZ()) + 1) * Math.abs(dx);
                if (crossX < crossZ) {
                    x += Integer.signum(dx);
                } else {
                    z += Integer.signum(dz);
                }
                path.add(floor(x, z));
            }
            return path;
        }
    }

    static boolean build(LinkPlanner planner, int from, int to) {
        Optional<BlockStateProvider> first = stone(planner, from);
        Optional<BlockStateProvider> last = stone(planner, to);
        if (first.isEmpty() || last.isEmpty()) {
            return false;
        }
        var spans = new ArrayList<Span>();
        List<BlockPos> ends = rim(planner, to);
        for (BlockPos a : rim(planner, from)) {
            for (BlockPos b : ends) {
                double length = Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ());
                if (length >= Math.max(10, Math.abs(b.getY() - a.getY()) * 2 + 7) && length <= MAX_LENGTH) {
                    spans.add(new Span(a, b, length));
                }
            }
        }
        spans.sort(Comparator.comparingDouble(Span::length));
        for (int i = 0; i < Math.min(ATTEMPTS, spans.size()); i++) {
            Span span = spans.get(i);
            List<BlockPos> route = span.route();
            if (fits(planner, from, to, span, route, first, last)) {
                return true;
            }
        }
        return false;
    }

    private static Optional<BlockStateProvider> stone(LinkPlanner planner, int index) {
        return planner.plan().themes().get(index).flatMap(theme -> theme.palette().body());
    }

    private static List<BlockPos> rim(LinkPlanner planner, int index) {
        Disc disc = planner.disc(index);
        var points = new ArrayList<BlockPos>();
        for (int i = 0; i < SAMPLES; i++) {
            double angle = 2 * Math.PI * i / SAMPLES;
            int x = (int) Math.round(disc.x() + (disc.radius() - 2) * Math.cos(angle));
            int z = (int) Math.round(disc.z() + (disc.radius() - 2) * Math.sin(angle));
            points.add(new BlockPos(x, planner.plan().grounds().get(index).topBlockAt(x, z), z));
        }
        return points;
    }

    private static boolean fits(LinkPlanner planner, int from, int to, Span span, List<BlockPos> route,
                                Optional<BlockStateProvider> first, Optional<BlockStateProvider> last) {
        int open = 0;
        int wall = 0;
        int run = 0;
        // A ledge must sit on or against the shaped rock along the span, away from the two landings.
        int sideX = (int) Math.round(2 * (span.b.getZ() - span.a.getZ()) / span.length);
        int sideZ = (int) Math.round(2 * (span.a.getX() - span.b.getX()) / span.length);
        for (BlockPos p : route) {
            if (!clear(planner, p, 3) || planner.wall(p.above(2)) > 3) {
                return false;
            }
            if (overGap(planner, p)) {
                open++;
                if (planner.wall(p.offset(sideX, -1, sideZ)) >= 0 || planner.wall(p.offset(-sideX, -1, -sideZ)) >= 0) {
                    wall = Math.max(wall, ++run);
                    continue;
                }
            }
            run = 0;
        }
        if (open < 3) {
            return false;
        }
        var strip = new ArrayList<DiscLinks.Column>();
        // Scan along the longer axis. A circular end cap leaves a landing inside each platform.
        boolean across = Math.abs(span.a.getX() - span.b.getX()) >= Math.abs(span.a.getZ() - span.b.getZ());
        int a = across ? span.a.getX() : span.a.getZ();
        int b = across ? span.b.getX() : span.b.getZ();
        for (int u = Math.min(a, b) - 3; u <= Math.max(a, b) + 3; u++) {
            double t = Math.clamp((double) (u - a) / (b - a), 0, 1);
            int centre = (int) Math.round(across ? span.a.getZ() * (1 - t) + span.b.getZ() * t : span.a.getX() * (1 - t) + span.b.getX() * t);
            for (int v = centre - 5; v <= centre + 5; v++) {
                int x = across ? u : v;
                int z = across ? v : u;
                double progress = Math.clamp(span.along(x, z) / span.length, 0, 1);
                double dx = x - (span.a.getX() * (1 - progress) + span.b.getX() * progress);
                double dz = z - (span.a.getZ() * (1 - progress) + span.b.getZ() * progress);
                double side = Math.hypot(dx, dz);
                double noise = RavineCells.unitAt(planner.plan().grounds().get(from).hash(), 1_650_000, x, z);
                if (side > WIDTH * 0.5 + noise) {
                    continue;
                }
                BlockPos p = span.floor(x, z);
                int depth = Math.max(1, (int) (3.7 - side * 0.9 + noise));
                if (!clear(planner, p, depth)) {
                    return false;
                }
                strip.add(new DiscLinks.Column(p, depth, progress < 0.5 ? first : last));
            }
        }
        DiscLink.Kind kind = wall >= 4 ? DiscLink.Kind.WALL_LEDGE : DiscLink.Kind.ROCK_BRIDGE;
        planner.keep(kind, from, to, route, WIDTH, strip);
        return true;
    }

    // A rider can be entirely above its host. Count open space under the span there, but never
    // count repainting a strip along a continuous chain of overlapping platforms as a bridge.
    private static boolean overGap(LinkPlanner planner, BlockPos p) {
        for (Disc disc : planner.plan().layout().near(p.getX(), p.getZ())) {
            double r = Math.hypot(p.getX() - disc.x(), p.getZ() - disc.z());
            if (r < disc.radius() && Math.abs(disc.topBlockAt(r) - p.getY()) < 5) {
                return false;
            }
        }
        return true;
    }

    private static boolean clear(LinkPlanner planner, BlockPos p, int depth) {
        if (!planner.free(p, depth)) {
            return false;
        }
        return !planner.plan().roots().intersects(p.getX(), p.getZ(), p.getY() - depth + 1, p.getY() + DiscLinks.HEADROOM);
    }
}
