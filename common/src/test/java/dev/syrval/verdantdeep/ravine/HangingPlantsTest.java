package dev.syrval.verdantdeep.ravine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.Test;

/** The curtains of plants under a hole's rim: how much of it they leave bare, how far down they may hang, and what hangs under cold or dry ground. */
class HangingPlantsTest {
    static {
        MinecraftBootstrap.init();
    }

    private static final RavineBounds BOUNDS = new RavineBounds(-40, 117);

    private record Hung(int x, int z, int top, int bottom, HangingPlantSettings.Kind kind, int length) {}

    private static Holder<Biome> biome(ResourceKey<Biome> key) {
        return VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME).getOrThrow(key);
    }

    private static List<Hung> hangAll(RavineSettings settings, RavineCell cell, NaturalBiomes biomes) {
        HangingPlants plants = HangingPlants.of(settings.dressing().hangingPlants().orElseThrow(), settings, settings.cone().orElseThrow(), BOUNDS, cell,
                SurfaceProbe.SOLID, biomes);
        List<Hung> hung = new ArrayList<>();
        int cx = Math.floorDiv((int) cell.centreX(), 16);
        int cz = Math.floorDiv((int) cell.centreZ(), 16);
        for (int x = cx - 8; x <= cx + 8; x++) {
            for (int z = cz - 8; z <= cz + 8; z++) {
                plants.forEach(x * 16, z * 16, (bx, bz, top, bottom, headroom, kind, length) -> hung.add(new Hung(bx, bz, top, bottom, kind, length)));
            }
        }
        return hung;
    }

    @Test
    void curtainsLeaveHalfTheRimBareAndStayWithinReachOfIt() throws Exception {
        RavineSettings settings = DiscThemeTest.shipped();
        ConeSettings cone = settings.cone().orElseThrow();
        for (long seed = 0; seed < 12; seed++) {
            RavineCell cell = RavineCells.at(seed, settings, 0, 0).orElseThrow();
            double rim = ConeShape.entranceFloor(cone, BOUNDS, cell);
            int steps = (int) Math.round(2 * Math.PI * ConeShape.radiusAt(settings, cone, BOUNDS, rim));
            BitSet covered = new BitSet(steps);
            List<Hung> hung = hangAll(settings, cell, NaturalBiomes.UNKNOWN);
            for (Hung plant : hung) {
                covered.set((int) (ConeShape.turnOf(cell, plant.x() + 0.5, plant.z() + 0.5) * steps));
                assertTrue(plant.top() < rim && plant.top() >= rim - 1, "starts just under the rim");
                assertTrue(plant.bottom() >= rim - settings.dressing().hangingPlants().get().reach(), "ends within reach of the rim");
            }
            assertTrue(covered.cardinality() <= steps / 2, "seed " + seed + " covers " + covered.cardinality() + " of " + steps);
            // Every quarter of the rim has some.
            for (int quarter = 0; quarter < 4; quarter++) {
                assertFalse(covered.get(quarter * steps / 4, (quarter + 1) * steps / 4).isEmpty(), "seed " + seed + " quarter " + quarter);
            }
        }
    }

    @Test
    void onlyRootsAndLichenHangUnderColdOrDryGround() throws Exception {
        RavineSettings settings = DiscThemeTest.shipped();
        RavineCell cell = RavineCells.at(3, settings, 0, 0).orElseThrow();
        Set<HangingPlantSettings.Kind> hardy = Set.of(HangingPlantSettings.Kind.HANGING_ROOTS, HangingPlantSettings.Kind.LICHEN);
        for (ResourceKey<Biome> key : List.of(Biomes.SNOWY_SLOPES, Biomes.TAIGA, Biomes.DESERT, Biomes.SAVANNA)) {
            Holder<Biome> outside = biome(key);
            Set<HangingPlantSettings.Kind> kinds = new TreeSet<>();
            hangAll(settings, cell, (x, y, z) -> Optional.of(outside)).forEach(plant -> kinds.add(plant.kind()));
            assertEquals(hardy, kinds, key.location().toString());
        }
        // Half the ground snowy: nothing tender hangs on that side, nor right at the border.
        Holder<Biome> snow = biome(Biomes.SNOWY_SLOPES);
        Holder<Biome> plains = biome(Biomes.PLAINS);
        List<Hung> split = hangAll(settings, cell, (x, y, z) -> Optional.of(x < cell.centreX() ? snow : plains));
        assertTrue(split.stream().anyMatch(plant -> plant.kind() == HangingPlantSettings.Kind.VINE));
        assertTrue(split.stream().filter(plant -> plant.x() <= cell.centreX()).allMatch(plant -> hardy.contains(plant.kind())));
    }

    @Test
    void harshPaletteTakesNoVines() {
        String file = """
                {"reach": 24, "headroom": 4, "stretch": 24, "cover": 0.5,
                 "harsh": {"density": 0.5, "plants": [{"kind": "%s", "weight": 1}]},
                 "otherwise": {"density": 0.5, "plants": []}}""";
        assertTrue(HangingPlantSettings.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(file.formatted("lichen"))).isSuccess());
        assertTrue(HangingPlantSettings.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(file.formatted("vine"))).isError());
    }
}
