package dev.syrval.verdantdeep.ravine;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;

/**
 * The discs of one cell, the theme of each, what stands on them (ruins, troves and beehives), the terraces some are stepped into, the roots that wind among them
 * and the large shapes in the wall round them, with the ruins in its alcoves.
 * All depend only on the settings, the heights the cell's hole lies between, the cell, the ground over it and the pieces the level has for ruins, so they are
 * built once for a cell and then only read, which makes them safe to share between worker threads.
 */
record CellDiscs(
        DiscLayout layout, List<DiscTraits> traits, List<Optional<DiscTheme>> themes, DiscRuinSites.Stood stood, List<DiscGround> grounds, RootLayout roots,
        DiscFalls falls, List<Optional<DiscTerraces.Plan>> terraces, WallShapes walls, WallRuins wallRuins, List<RuinSite> spiderNests, DiscLinks links) {
    private static final Logger LOGGER = LogUtils.getLogger();
    // Ruins and falls keep this far from the edge of a terrace, so that the ground they level does not cut into it.
    private static final double FROM_A_TERRACE = 3;

    /** Discs without terraces and with nothing standing on them, in a hole whose wall has no large shapes. */
    CellDiscs(
            DiscLayout layout, List<Optional<DiscTheme>> themes, List<DiscGround> grounds, RootLayout roots, DiscFalls falls) {
        this(layout, List.of(), themes, DiscRuinSites.Stood.NOTHING, grounds, roots, falls, themes.stream().map(theme -> Optional.<DiscTerraces.Plan>empty()).toList(), WallShapes.NONE, WallRuins.NONE, List.of(), DiscLinks.NONE);
    }

    /** The discs of a hole whose ground is nowhere lower than its top, in a level that has no pieces for ruins. */
    static CellDiscs of(RavineSettings settings, RavineBounds bounds, RavineCell cell) {
        return of(settings, bounds, cell, SurfaceProbe.SOLID, RuinPieces.NONE);
    }

    /** The discs of a hole without buildings, in a level whose natural biomes are not known, so that no theme is ruled out by them. */
    static CellDiscs of(RavineSettings settings, RavineBounds bounds, RavineCell cell, SurfaceProbe ground, RuinPieces pieces) {
        return of(settings, bounds, cell, ground, pieces, NaturalBiomes.UNKNOWN, HoleBuildings.NONE);
    }

    static CellDiscs of(
            RavineSettings settings, RavineBounds bounds, RavineCell cell, SurfaceProbe ground, RuinPieces pieces, NaturalBiomes biomes,
            HoleBuildings buildings) {
        return of(settings, bounds, cell, ground, pieces, biomes, buildings, DiscLayouts.of(settings, bounds, cell, ground));
    }

    static CellDiscs of(
            RavineSettings settings, RavineBounds bounds, RavineCell cell, SurfaceProbe ground, RuinPieces pieces, NaturalBiomes biomes,
            HoleBuildings buildings, DiscLayout layout) {
        List<DiscTraits> traits = DiscTraits.of(settings, cell, layout.discs());
        List<Optional<DiscTheme>> themes = DiscThemes.assign(settings, bounds, cell, traits, layout, biomes);
        RootLayout roots = RootLayout.of(settings, bounds, cell, layout, ground);
        boolean needsBuildings = settings.falls().isPresent() || settings.dressing().wallShapes().isPresent()
                || settings.dressing().regions().isPresent() || !roots.roots().isEmpty();
        List<BoundingBox> built = needsBuildings ? buildings.in(cell) : List.of();
        while (true) {
            List<Optional<DiscTerraces.Plan>> terraces = DiscTerraces.of(settings, bounds, cell, layout, themes);
            List<List<DiscGround.Flat>> kept = keptFor(terraces);
            DiscRuinSites.Stood stood = DiscRuinSites.onDiscs(settings, bounds, cell, layout, themes, traits, pieces, roots, kept);
            List<List<DiscGround.Flat>> rounds = DiscGround.roundsOf(layout.discs().size(), stood.all());
            // Falls keep clear of ruins, troves, roots, terraces and buildings, and the ground lies level round all but the terraces.
            DiscFalls falls = DiscFalls.of(settings, bounds, cell, layout, themes, traits, joined(rounds, kept), roots, terraces, built);
            // A disc whose theme needs a fall and found none is given another theme, and everything that depends on the
            // themes is found again. A theme that needs a fall is never given that way, so this ends.
            Set<Integer> dry = falls.dry();
            if (dry.isEmpty()) {
                WallShapes walls = WallShapes.of(settings, bounds, cell, layout, roots, falls, built, ground);
                WallRuins wallRuins = WallRuins.of(settings, bounds, cell, layout, roots, walls);
                // Live changes to hives or nests must not move the other half of an already generated bridge.
                var plan = new CellDiscs(layout, traits, themes, stood, DiscGround.of(cell, layout.discs(), themes, rounds, falls, terraces),
                        roots, falls, terraces, walls, wallRuins, List.of(), DiscLinks.NONE);
                DiscLinks links = LinkPlanner.plan(settings, bounds, cell, plan, built);
                return withLastSites(settings, bounds, cell, traits, pieces, layout, themes, stood, roots, falls, terraces, walls,
                        wallRuins, ground, links);
            }
            List<Optional<DiscTheme>> wet = themes;
            themes = DiscThemes.reassign(settings, bounds, cell, traits, layout, biomes, themes, dry);
            for (int i : dry) {
                Disc disc = layout.discs().get(i);
                LOGGER.debug("Disc {} at ({}, {}, {}) needs a fall and has none that ends in a pool on a disc clear of buildings, ruins and roots: {} becomes {}",
                        i, Math.round(disc.x()), Math.round(disc.floor()), Math.round(disc.z()), nameOf(wet.get(i)), nameOf(themes.get(i)));
            }
        }
    }

    // Beehives take what room the falls leave, so that no hive costs the hole a fall. Spider nests come after hives
    // and do not change the ground.
    private static CellDiscs withLastSites(
            RavineSettings settings, RavineBounds bounds, RavineCell cell, List<DiscTraits> traits, RuinPieces pieces, DiscLayout layout,
            List<Optional<DiscTheme>> themes, DiscRuinSites.Stood stood, RootLayout roots, DiscFalls falls, List<Optional<DiscTerraces.Plan>> terraces,
            WallShapes walls, WallRuins wallRuins, SurfaceProbe ground, DiscLinks links) {
        DiscRuinSites.Stood all = stood.withBeehives(
                DiscRuinSites.beehives(settings, bounds, cell, layout, themes, traits, pieces, roots, keptFor(terraces), stood, falls)
                        .stream().filter(hive -> !links.meets(hive.site(), hive.radius() + 1, hive.top())).toList());
        List<List<DiscGround.Flat>> rounds = DiscGround.roundsOf(layout.discs().size(), all.all());
        List<RuinSite> nests = SpiderNests.plan(settings, bounds, cell, layout, roots, falls, walls, wallRuins, all, ground)
                .stream().filter(nest -> !links.meets(nest, 10, nest.y() + 10)).toList();
        return new CellDiscs(layout, traits, themes, all, DiscGround.of(cell, layout.discs(), themes, rounds, falls, terraces), roots, falls, terraces, walls, wallRuins, nests, links);
    }

    /**
     * These discs with the hives and spider nests of the settings {@code now}, which differ from {@code was}, the settings they were made from,
     * in their hives and spider nests alone: what {@link #of} gives for {@code now}, without working the rest of the hole out again.
     */
    CellDiscs withLiveDials(RavineSettings was, RavineSettings now, RavineBounds bounds, RavineCell cell, RuinPieces pieces, SurfaceProbe ground) {
        List<Optional<DiscTheme>> turned = themes.stream()
                .map(theme -> theme.map(found -> now.discThemes().get(was.discThemes().indexOf(found)))).toList();
        return withLastSites(now, bounds, cell, traits, pieces, layout, turned,
                stood.withBeehives(List.of()), roots, falls, terraces, walls, wallRuins, ground, links);
    }

    /** The rounds of each disc's ground that its terraces stand on, with the margin that ruins and falls keep from them. */
    List<List<DiscGround.Flat>> kept() {
        return keptFor(terraces);
    }

    private static List<List<DiscGround.Flat>> keptFor(List<Optional<DiscTerraces.Plan>> terraces) {
        return terraces.stream().map(plan -> plan.map(found -> found.rounds(FROM_A_TERRACE)).orElse(List.of())).toList();
    }

    private static List<List<DiscGround.Flat>> joined(List<List<DiscGround.Flat>> first, List<List<DiscGround.Flat>> second) {
        var joined = new ArrayList<List<DiscGround.Flat>>(first.size());
        for (int i = 0; i < first.size(); i++) {
            var both = new ArrayList<>(first.get(i));
            both.addAll(second.get(i));
            joined.add(List.copyOf(both));
        }
        return List.copyOf(joined);
    }

    private static String nameOf(Optional<DiscTheme> theme) {
        return theme.flatMap(DiscTheme::biome).map(biome -> biome.location().toString()).orElse("no biome");
    }

    Stream<RuinSite> sitesOf(DiscSites which) {
        return switch (which) {
            case SPIDER_NESTS -> spiderNests.stream();
            case WALL_RUINS -> wallRuins.sites();
            case RUINS, TROVES, BEEHIVES -> stood.of(which).stream().map(DiscRuinSites.Placed::site);
        };
    }

    List<RuinSite> sites(DiscSites which) {
        return sitesOf(which).toList();
    }

    List<RuinSite> ruins() {
        return sites(DiscSites.RUINS);
    }

    List<RuinSite> troves() {
        return sites(DiscSites.TROVES);
    }

    /** Checks the supporting block against each nearby surface platform and its relief, even under another shelf. */
    boolean hasSurfaceGroundAt(DiscShape shape, int x, int y, int z) {
        for (Disc disc : layout.near(x, z)) {
            if (y <= disc.floor() - shape.floorThickness() || !layout.isSurface(disc)) {
                continue;
            }
            double fromAxis = Math.hypot(x - disc.x(), z - disc.z());
            if (fromAxis >= disc.radius() || y <= disc.undersideAt(shape, fromAxis)) {
                continue;
            }
            if (y <= disc.topBlockAt(fromAxis) || y <= grounds.get(layout.discs().indexOf(disc)).topBlockAt(x, z)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The disc a point belongs to, among those whose theme has a biome: the point is in the disc's dome or platform or within
     * {@code margin} of them. Where the spaces of several discs overlap, the highest disc has it, which is the one a rider
     * stands on rather than its host's.
     */
    OptionalInt ownerAt(DiscShape shape, double x, double y, double z, double margin) {
        List<Disc> discs = layout.discs();
        int owner = -1;
        for (int i = 0; i < discs.size(); i++) {
            Disc disc = discs.get(i);
            if ((owner < 0 || disc.floor() > discs.get(owner).floor())
                    && themes.get(i).flatMap(DiscTheme::biome).isPresent() && layout.biomeContains(disc, shape, x, y, z, margin)) {
                owner = i;
            }
        }
        return owner < 0 ? OptionalInt.empty() : OptionalInt.of(owner);
    }
}
