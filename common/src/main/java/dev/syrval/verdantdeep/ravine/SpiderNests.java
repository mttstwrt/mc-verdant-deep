package dev.syrval.verdantdeep.ravine;

import dev.syrval.verdantdeep.VerdantDeep;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * Both templates face north, with a landing six blocks from the middle and a roof seven blocks over the floor.
 * Try the same sequence of places as the dial rises, keeping every nest already found. Nothing earlier in the
 * hole plan depends on these sites.
 */
final class SpiderNests {
    private static final ResourceKey<StructureTemplatePool> HANGING = pool("hanging");
    private static final ResourceKey<StructureTemplatePool> WALL = pool("wall");
    private static final int ROOF = 7;
    private static final int TRIES = 64;

    private static ResourceKey<StructureTemplatePool> pool(String name) {
        return ResourceKey.create(Registries.TEMPLATE_POOL, VerdantDeep.id("spider_nests/" + name));
    }

    private final RavineSettings settings;
    private final ConeSettings cone;
    private final RavineBounds bounds;
    private final RavineCell cell;
    private final DiscLayout layout;
    private final RootLayout roots;
    private final DiscFalls falls;
    private final WallShapes walls;
    private final WallRuins wallRuins;
    private final SurfaceProbe ground;
    private final List<DiscRuinSites.Placed> buildings;
    private final List<RuinSite> nests = new ArrayList<>();

    private SpiderNests(RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout,
                        RootLayout roots, DiscFalls falls, WallShapes walls, WallRuins wallRuins, DiscRuinSites.Stood stood, SurfaceProbe ground) {
        this.settings = settings;
        this.cone = settings.cone().orElseThrow();
        this.bounds = bounds;
        this.cell = cell;
        this.layout = layout;
        this.roots = roots;
        this.falls = falls;
        this.walls = walls;
        this.wallRuins = wallRuins;
        this.ground = ground;
        this.buildings = stood.all();
    }

    static List<RuinSite> plan(RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout,
                               RootLayout roots, DiscFalls falls, WallShapes walls, WallRuins wallRuins, DiscRuinSites.Stood stood, SurfaceProbe ground) {
        float count = settings.dressing().spiderNests();
        if (count == 0 || settings.cone().isEmpty()) {
            return List.of();
        }
        var hole = new SpiderNests(settings, bounds, cell, layout, roots, falls, walls, wallRuins, stood, ground);
        int base = DiscSites.SPIDER_NESTS.hashBase();
        for (int i = 0; i < count; i++) {
            for (int kind = 0; kind < 2; kind++) {
                long seed = RavineCells.bits(cell.hash(), base + 2 * i + kind);
                if (RavineCells.unit(seed, 0) < count - i) {
                    hole.find(seed, kind == 0);
                }
            }
        }
        return List.copyOf(hole.nests);
    }

    private void find(long seed, boolean hanging) {
        for (int i = 1; i <= TRIES; i++) {
            long attempt = RavineCells.bits(seed, i);
            double angle = RavineCells.unit(attempt, 0) * 2 * Math.PI;
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            double draw = RavineCells.unit(attempt, 1);
            int x;
            int y;
            int z;
            if (hanging) {
                if (layout.discs().isEmpty()) {
                    return;
                }
                Disc disc = layout.discs().get((int) (draw * layout.discs().size()));
                if (layout.isSurface(disc) || disc.radius() < 16) {
                    continue;
                }
                double out = disc.radius() - 8;
                x = (int) Math.round(disc.x() + out * dx);
                z = (int) Math.round(disc.z() + out * dz);
                var below = disc.hangBlockAt(settings.discs(), x, z);
                if (below.isEmpty()) {
                    continue;
                }
                y = below.getAsInt() + 1 - ROOF;
            } else {
                // Set the back into solid wall and leave the lip projecting into the hole.
                int low = bounds.floorY() + settings.cavernHeight();
                y = low + (int) (draw * (bounds.topY() - ROOF - 8 - low));
                if (y + ROOF >= ConeShape.entranceFloor(cone, bounds, cell)) {
                    continue;
                }
                double radius = ConeShape.wallRadiusAt(settings, cone, bounds, cell, cell.centreX() + dx, cell.centreZ() + dz, y + 2) + 2;
                x = (int) Math.round(cell.centreX() + radius * dx);
                z = (int) Math.round(cell.centreZ() + radius * dz);
                dx = -dx;
                dz = -dz;
                if (openDistance(x, y + 2, z) < 0 || openDistance(x - dx * 4, y + 2, z - dz * 4) < 3) {
                    continue;
                }
            }
            Rotation turn = WallRuins.facing(dx, dz);
            Direction front = turn.rotate(Direction.NORTH);
            if (fits(x, y, z, front, hanging) && (hanging || hasBacking(x, y, z, front))) {
                nests.add(new RuinSite(x, y, z, hanging ? HANGING : WALL, 0, seed, Optional.empty(), Optional.of(turn)));
                return;
            }
        }
    }

    private double openDistance(double x, double y, double z) {
        return ConeShape.signedDistance(settings, cone, bounds, cell, layout, walls, x, y, z);
    }

    // Positive carve distance alone can mean an open cave or a hillside below the rim. Check the level's
    // own rock just beyond the back wall, only for a site that has otherwise passed.
    private boolean hasBacking(int x, int y, int z, Direction front) {
        int backX = x - 7 * front.getStepX();
        int backZ = z - 7 * front.getStepZ();
        return openDistance(backX, y + 2, backZ) > 2 && ground.isRock(backX, y + 2, backZ)
                && ground.isRock(backX, y + ROOF, backZ) && ground.isRock(x, y + ROOF + 1, z);
    }

    private boolean fits(int x, int y, int z, Direction front, boolean hanging) {
        // Stay above the city and outside the clear shaft, even at the edge of the shell.
        if (y < bounds.floorY() + settings.cavernHeight() || y + ROOF >= bounds.topY()
                || cell.distanceToCentre(x, z) < cone.widestClearRadius() + 8) {
            return false;
        }
        for (RuinSite other : nests) {
            if (Math.hypot(other.x() - x, other.z() - z) < 22) {
                return false;
            }
        }
        if (wallRuins.isNear(x, z, 8, y, y + ROOF)) {
            return false;
        }
        // A roof can meet the underside, but never cut through a platform or stem.
        for (Disc disc : layout.near(x, z)) {
            double near = Math.max(0, Math.hypot(x - disc.x(), z - disc.z()) - 7);
            if (near >= disc.radius()) {
                continue;
            }
            if (disc.floor() + disc.bowl() >= y - 4 && disc.undersideAt(settings.discs(), near) < y + ROOF + (hanging ? -3 : 2)) {
                return false;
            }
            if (disc.support() instanceof Disc.Support.Standing stem && stem.bottom() < y + ROOF && disc.floor() > y
                    && near <= settings.discs().stemRadiusFor(disc.radius())) {
                return false;
            }
        }
        for (var placed : buildings) {
            RuinSite site = placed.site();
            if (placed.top() >= y - 1 && site.y() <= y + ROOF + 1 && Math.hypot(site.x() - x, site.z() - z) < placed.radius() + 8) {
                return false;
            }
        }
        for (int d = 6; d <= 10; d += 2) {
            int px = x + front.getStepX() * d;
            int pz = z + front.getStepZ() * d;
            if (openDistance(px, y + 2, pz) > -2 || Discs.rockDistance(layout, settings.discs(), px, y + 2, pz) < 2) {
                return false;
            }
        }
        return roots.surfaceDistance(x, y + 3, z, 8) >= 8 && !falls.isNear(x + 0.5, z + 0.5, 8, y, y + ROOF);
    }
}
