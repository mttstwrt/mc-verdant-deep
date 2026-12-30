package dev.syrval.verdantdeep.ravine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiscRegionTest {
    static {
        MinecraftBootstrap.init();
    }

    /** The rule that keeps a rare theme rare: gathering themes in regions changes where they are, not how many. */
    @Test
    void everyThemeIsAsCommonOverManyHolesAsItsWeight() {
        List<DiscTheme> themes = List.of(theme("a", 5, "plain"), theme("b", 3, "wet"), theme("c", 1.5F, "plain"), theme("d", 0.5F, "rare"));
        var discs = new ArrayList<Disc>();
        for (int i = 0; i < 60; i++) {
            discs.add(new Disc(Math.cos(i * 0.7) * (40 + i * 2), Math.sin(i * 0.7) * (40 + i * 2), i % 12 * 10, 10, 14));
        }
        var settings = Optional.of(new RegionSettings(15, 0.5F, 1, 0.3F));
        int holes = 10_000;
        var counts = new HashMap<DiscTheme, Integer>();
        for (int hole = 0; hole < holes; hole++) {
            long hash = RavineCells.bits(11, hole);
            List<DiscRegion> regions = DiscRegion.of(settings, hash, discs);
            for (int i = 0; i < regions.size(); i++) {
                var traits = new DiscTraits(0.5, 0.5, 0.5, regions.get(i));
                counts.merge(DiscThemes.pickInRegion(themes, traits, hash, RavineCells.unit(hash, i)).orElseThrow(), 1, Integer::sum);
            }
        }
        for (DiscTheme theme : themes) {
            assertEquals(theme.weight() / 10, counts.get(theme) / (double) (holes * discs.size()), 0.01, theme.family());
        }
    }

    private static DiscTheme theme(String biome, float weight, String family) {
        DiscTheme t = DiscThemeTest.theme(biome, weight, DiscThemeTest.EVEN, DiscThemeTest.EVEN, DiscThemeTest.EVEN);
        return new DiscTheme(t.biome(), t.inherits(), t.weight(), t.byHeight(), t.byDistance(), t.bySize(), t.only(), t.palette(), t.water(), t.growth(),
                t.wildness(), t.ground(), t.sites(), t.rootWood(), t.gas(), family);
    }

    @Test
    void strengthAndContrastLeaveADiscsRegionAlone() {
        List<Disc> discs = List.of(new Disc(0, 0, 0, 10, 14), new Disc(20, 0, 0, 10, 14), new Disc(200, 0, 0, 10, 14), new Disc(220, 0, 0, 10, 14));
        List<Integer> strong = ids(new RegionSettings(2, 1, 1, 0), discs);
        assertEquals(strong.get(0), strong.get(1));
        assertEquals(strong.get(2), strong.get(3));
        assertNotEquals(strong.get(0), strong.get(2));
        assertEquals(strong, ids(new RegionSettings(2, 1, 0, 1), discs));
    }

    private static List<Integer> ids(RegionSettings settings, List<Disc> discs) {
        return DiscRegion.of(Optional.of(settings), 42, discs).stream().map(DiscRegion::id).toList();
    }
}
