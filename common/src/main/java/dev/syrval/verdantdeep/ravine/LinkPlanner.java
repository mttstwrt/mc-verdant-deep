package dev.syrval.verdantdeep.ravine;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Reserve existing walks first. Spend the rest of each region's budget joining separate groups, shortest gaps first. */
final class LinkPlanner {
    private final RavineSettings settings;
    private final RavineBounds bounds;
    private final RavineCell cell;
    private final CellDiscs plan;
    private final List<BoundingBox> buildings;
    private final List<DiscRuinSites.Placed> sites;
    private final List<DiscLink> routes = new ArrayList<>();
    private final List<DiscLinks.Column> columns = new ArrayList<>();
    private final LongSet reserved = new LongOpenHashSet();

    private LinkPlanner(RavineSettings settings, RavineBounds bounds, RavineCell cell, CellDiscs plan, List<BoundingBox> buildings) {
        this.settings = settings;
        this.bounds = bounds;
        this.cell = cell;
        this.plan = plan;
        this.buildings = buildings;
        sites = plan.stood().all();
    }

    static DiscLinks plan(RavineSettings settings, RavineBounds bounds, RavineCell cell, CellDiscs plan, List<BoundingBox> buildings) {
        if (settings.cone().isEmpty() || plan.layout().discs().isEmpty()) {
            return DiscLinks.NONE;
        }
        return new LinkPlanner(settings, bounds, cell, plan, buildings).connect();
    }

    private record Pair(int from, int to, double cost) {}

    private DiscLinks connect() {
        var regions = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < plan.traits().size(); i++) {
            regions.computeIfAbsent(region(i), ignored -> new ArrayList<>()).add(i);
        }
        for (Root root : plan.roots().roots()) {
            if (root.kind() == Root.Kind.LINK) {
                RootPath.find(this, root);
            }
        }
        settings.dressing().regions().ifPresent(settings -> {
            for (int id = 1; id <= plan.traits().size(); id++) {
                List<Integer> discs = regions.get(id);
                if (discs != null) {
                    connect(discs, (int) Math.ceil(discs.size() * settings.linkShare()));
                }
            }
        });
        return DiscLinks.of(routes, columns, reserved);
    }

    private int region(int i) {
        return plan.traits().get(i).region().id();
    }

    private void connect(List<Integer> discs, int target) {
        if (target < 2) {
            return;
        }
        var groups = new HashMap<Integer, Set<Integer>>();
        var pairs = new ArrayList<Pair>();
        for (int i : discs) {
            groups.put(i, new HashSet<>(Set.of(i)));
            Disc a = disc(i);
            for (int j : discs) {
                Disc b = disc(j);
                if (i == j || a.floor() > b.floor() || a.floor() == b.floor() && i > j) {
                    continue;
                }
                double rise = b.floor() - a.floor();
                double gap = Math.hypot(a.x() - b.x(), a.z() - b.z()) - a.radius() - b.radius();
                // Overlapping level platforms already share ground.
                if (rise <= 24 && gap < 44 && (gap > -2 || rise >= 4)) {
                    pairs.add(new Pair(i, j, Math.abs(gap) + 2 * rise));
                }
            }
        }
        int joined = 0;
        for (DiscLink link : routes) {
            if (groups.containsKey(link.from()) && groups.containsKey(link.to())) {
                joined = Math.max(joined, join(groups, link.from(), link.to()));
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::cost));
        for (Pair pair : pairs) {
            if (joined >= target) {
                return;
            }
            if (groups.get(pair.from()) != groups.get(pair.to()) && RockPath.build(this, pair.from(), pair.to())) {
                joined = Math.max(joined, join(groups, pair.from(), pair.to()));
            }
        }
    }

    private static int join(HashMap<Integer, Set<Integer>> groups, int from, int to) {
        Set<Integer> group = groups.get(from);
        group.addAll(groups.get(to));
        for (int i : group) {
            groups.put(i, group);
        }
        return group.size();
    }

    void keep(DiscLink.Kind kind, int from, int to, List<BlockPos> path, int width, List<DiscLinks.Column> strip) {
        routes.add(new DiscLink(cell.centreX(), cell.centreZ(), kind, from, to, path, width, DiscLinks.HEADROOM));
        columns.addAll(strip);
        for (var column : strip) {
            for (int y = 1 - column.depth(); y <= DiscLinks.HEADROOM; y++) {
                reserved.add(column.floor().above(y).asLong());
            }
        }
    }

    Disc disc(int i) {
        return plan.layout().discs().get(i);
    }

    CellDiscs plan() {
        return plan;
    }

    double wall(BlockPos p) {
        return ConeShape.signedDistance(settings, settings.cone().orElseThrow(), bounds, cell, plan.layout(), plan.walls(),
                p.getX(), p.getY(), p.getZ());
    }

    boolean free(BlockPos floor, int depth) {
        int x = floor.getX();
        int z = floor.getZ();
        int bottom = floor.getY() - depth + 1;
        int top = floor.getY() + DiscLinks.HEADROOM;
        var box = new BoundingBox(x, bottom, z, x, top, z);
        if (ConeShape.reachesClearAir(settings.cone().orElseThrow(), bounds, cell, box)
                || plan.wallRuins().isNear(x, z, 2, bottom, top)) {
            return false;
        }
        for (BoundingBox building : buildings) {
            if (building.intersects(box)) {
                return false;
            }
        }
        for (var placed : sites) {
            RuinSite site = placed.site();
            if (bottom <= placed.top() + 1 && top >= site.y() - 1 && Math.hypot(x - site.x(), z - site.z()) <= placed.radius() + 1) {
                return false;
            }
        }
        for (int y = bottom; y <= top; y++) {
            if (plan.falls().isNear(x, y, z) || plan.falls().isSpringRock(x, y, z) || reserved.contains(BlockPos.asLong(x, y, z))) {
                return false;
            }
        }
        for (Disc disc : plan.layout().near(x, z)) {
            double distance = Math.hypot(x - disc.x(), z - disc.z());
            if (distance >= disc.radius()) {
                continue;
            }
            if (disc.supportDistance(settings.discs(), x, top, z) < 0 || disc.supportDistance(settings.discs(), x, floor.getY() + 1, z) < 0) {
                return false;
            }
            int surface = disc.topBlockAt(distance);
            if (surface < bottom - 2 || disc.undersideAt(settings.discs(), distance) > top) {
                continue;
            }
            DiscGround ground = plan.grounds().get(plan.layout().discs().indexOf(disc));
            if (ground.terraces().isPresent()) {
                var terrace = ground.terraces().get();
                if (terrace.waterAt(x, z).isPresent() || terrace.isNear(x, floor.getY(), z)) {
                    return false;
                }
            }
            if (ground.topBlockAt(x, z) > floor.getY() + 1 || ground.water().isPresent()
                    && ground.water().get().depthAt(disc, cell.hash(), ground.index(), x, z) > 0) {
                return false;
            }
        }
        return true;
    }
}
