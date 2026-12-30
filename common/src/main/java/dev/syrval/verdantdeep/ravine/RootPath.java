package dev.syrval.verdantdeep.ravine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** A slope along the knots alone doesn't guarantee a route on the voxel surface. Search the actual crown. */
final class RootPath {
    private RootPath() {}

    static void find(LinkPlanner planner, Root root) {
        Set<BlockPos> wood = new LinkedHashSet<>();
        RootBlocks.visit(root, wood::add);
        var tops = new LinkedHashSet<BlockPos>();
        for (BlockPos p : wood) {
            if (!wood.contains(p.above())) {
                tops.add(p);
            }
        }
        Set<BlockPos> starts = landing(planner, root.from(), root.first(), tops);
        Set<BlockPos> ends = landing(planner, root.to(), root.last(), tops);
        tops.addAll(starts);
        tops.addAll(ends);
        var previous = new HashMap<BlockPos, BlockPos>();
        var open = new ArrayDeque<BlockPos>();
        for (BlockPos p : starts) {
            previous.put(p, p);
            open.add(p);
        }
        while (!open.isEmpty()) {
            BlockPos p = open.remove();
            if (!planner.free(p, 1) || blocked(planner.plan().roots(), p)) {
                continue;
            }
            if (ends.contains(p)) {
                var path = new ArrayList<BlockPos>();
                while (!starts.contains(p)) {
                    path.add(p);
                    p = previous.get(p);
                }
                path.add(p);
                planner.keep(DiscLink.Kind.LINK_ROOT, root.from(), root.to(), path.reversed(), 1,
                        path.stream().map(at -> new DiscLinks.Column(at, 1, Optional.empty())).toList());
                return;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos next = p.relative(direction);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos step = next.above(dy);
                    if (tops.contains(step) && previous.putIfAbsent(step, p) == null) {
                        open.add(step);
                    }
                }
            }
        }
    }

    private static boolean blocked(RootLayout roots, BlockPos p) {
        return roots.intersects(p.getX(), p.getZ(), p.getY() + 1, p.getY() + DiscLinks.HEADROOM);
    }

    private static Set<BlockPos> landing(LinkPlanner planner, int index, Root.Knot end, Set<BlockPos> tops) {
        var landing = new LinkedHashSet<BlockPos>();
        Disc disc = planner.disc(index);
        for (BlockPos top : tops) {
            if (end.distanceTo(top.getX(), top.getY(), top.getZ()) > end.radius() + 5) {
                continue;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos p = top.relative(direction);
                if (Math.hypot(p.getX() - disc.x(), p.getZ() - disc.z()) < disc.radius()) {
                    int y = planner.plan().grounds().get(index).topBlockAt(p.getX(), p.getZ());
                    // A rounded crown can meet the vertical face just below the lip. Cut a single step
                    // into the disc there, never into the wood. The next step leads back onto level ground.
                    if (y == top.getY() + 2) {
                        y--;
                    }
                    if (Math.abs(y - top.getY()) <= 1 && !tops.contains(p.atY(y))) {
                        landing.add(p.atY(y));
                    }
                }
            }
        }
        return landing;
    }
}
