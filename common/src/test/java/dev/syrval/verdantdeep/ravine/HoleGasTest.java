package dev.syrval.verdantdeep.ravine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import org.junit.jupiter.api.Test;

/** Where a hole gives off gas: on the surfaces its themes name, at its falls and springs, and over its cavern's floor. */
class HoleGasTest {
    static {
        MinecraftBootstrap.init();
    }

    private static final ResourceLocation MIST = ResourceLocation.fromNamespaceAndPath("verdant_deep", "mist");
    private static final ResourceLocation EMBER = ResourceLocation.fromNamespaceAndPath("verdant_deep", "ember");
    private static final ResourceLocation SPRAY = ResourceLocation.fromNamespaceAndPath("verdant_deep", "spray");

    private record Column(int x, int y, int z) {}

    /** The mod's own hole with one theme on every disc, which gives off the gas given and grows nothing; the hole itself has none. */
    private static RavineSettings gassing(DiscTheme.Gas... gas) throws Exception {
        RavineSettings base = DiscThemeTest.shipped();
        var theme = new DiscTheme(Optional.empty(), Optional.empty(), 1, DiscThemeTest.EVEN, DiscThemeTest.EVEN, DiscThemeTest.EVEN, DiscTheme.Limits.NONE,
                DiscPalette.UNPAINTED, Optional.empty(), List.of(), DiscTheme.Wildness.EVEN, DiscRelief.FLAT,
                new DiscTheme.Sites(Optional.empty(), Optional.empty(), Optional.empty()), Optional.empty(), List.of(gas), "");
        ConeDressing dressing = base.dressing();
        return new RavineSettings(base.salt(), base.cellSize(), 1F, base.sizeBias(), VerticalAnchor.absolute(-40), VerticalAnchor.absolute(80),
                base.cavernRadius(), base.cavernHeight(), base.edgeFalloff(), base.discs(), List.of(theme), base.environment(), base.wallNoise(), base.ravine(),
                base.cone(), new ConeDressing(dressing.roots(), dressing.falls(), dressing.curse(), Optional.empty(), dressing.sun(), dressing.wallBowls(), dressing.wallShapes(), dressing.rockBands(), dressing.spiderNests(), dressing.wallRuins(), dressing.entranceShapes(), dressing.hangingPlants(), dressing.regions()));
    }

    private static DiscTheme.Gas mist(DiscTheme.Surface on, int every, GasShape shape) {
        return new DiscTheme.Gas(MIST, every, on, Optional.empty(), Optional.empty(), shape, 0.5F, 0F);
    }

    private static HoleGas gasOf(RavineSettings settings, RavineBounds bounds, int cellZ) {
        RavineCell cell = RavineCells.at(11L, settings, 0, cellZ).orElseThrow();
        return HoleGas.of(settings, bounds, cell, CellDiscs.of(settings, bounds, cell));
    }

    @Test
    void aHoleGivesOffTheSameGasEveryTime() throws Exception {
        RavineSettings settings = DiscThemeTest.shipped();
        HoleGas first = gasOf(settings, DiscThemeTest.LEVEL, 0);
        assertTrue(first.sources().size() > 100, "a hole with " + first.sources().size() + " sources");
        assertEquals(first, gasOf(settings, DiscThemeTest.LEVEL, 0));
    }

    @Test
    void gasOnTopRestsOnTheGroundOfADisc() throws Exception {
        RavineSettings settings = gassing(mist(DiscTheme.Surface.TOP, 40, new GasShape.Cylinder(2, 1)));
        RavineCell cell = RavineCells.at(11L, settings, 0, 0).orElseThrow();
        CellDiscs discs = CellDiscs.of(settings, DiscThemeTest.VANILLA, cell);
        List<GasSource> sources = HoleGas.of(settings, DiscThemeTest.VANILLA, cell, discs).sources();
        assertTrue(sources.size() > 50, "only " + sources.size() + " sources on top");
        for (GasSource source : sources) {
            int x = (int) Math.floor(source.x());
            int z = (int) Math.floor(source.z());
            boolean onAGround = false;
            for (int i = 0; i < discs.layout().discs().size(); i++) {
                Disc disc = discs.layout().discs().get(i);
                onAGround |= Math.hypot(x - disc.x(), z - disc.z()) <= disc.radius() && source.y() == discs.grounds().get(i).topBlockAt(x, z) + 1;
            }
            assertTrue(onAGround, () -> "gas at " + source + " is on no disc's ground");
        }
    }

    @Test
    void gasUnderADiscHangsFromItsRock() throws Exception {
        RavineSettings settings = gassing(mist(DiscTheme.Surface.UNDERSIDE, 40, new GasShape.Cylinder(2, 3)));
        RavineCell cell = RavineCells.at(11L, settings, 0, 0).orElseThrow();
        CellDiscs discs = CellDiscs.of(settings, DiscThemeTest.VANILLA, cell);
        List<GasSource> sources = HoleGas.of(settings, DiscThemeTest.VANILLA, cell, discs).sources();
        assertTrue(sources.size() > 20, "only " + sources.size() + " sources under the discs");
        for (GasSource source : sources) {
            int x = (int) Math.floor(source.x());
            int z = (int) Math.floor(source.z());
            boolean hanging = false;
            for (Disc disc : discs.layout().discs()) {
                OptionalInt open = disc.hangBlockAt(settings.discs(), x, z);
                // The cylinder's top is the underside of the rock, the top of the open block under it.
                hanging |= open.isPresent() && source.y() + 3 == open.getAsInt() + 1;
            }
            assertTrue(hanging, () -> "gas at " + source + " hangs from no disc");
        }
    }

    @Test
    void gasOnTheRimIsJustOutsideThePlatform() throws Exception {
        RavineSettings settings = gassing(mist(DiscTheme.Surface.RIM, 4, new GasShape.Sphere(1)));
        RavineCell cell = RavineCells.at(11L, settings, 0, 0).orElseThrow();
        CellDiscs discs = CellDiscs.of(settings, DiscThemeTest.VANILLA, cell);
        List<GasSource> sources = HoleGas.of(settings, DiscThemeTest.VANILLA, cell, discs).sources();
        assertTrue(sources.size() > 20, "only " + sources.size() + " sources on the rims");
        for (GasSource source : sources) {
            int x = (int) Math.floor(source.x());
            int z = (int) Math.floor(source.z());
            boolean atARim = false;
            for (Disc disc : discs.layout().discs()) {
                double fromAxis = Math.hypot(x - disc.x(), z - disc.z());
                atARim |= fromAxis >= disc.radius() && fromAxis <= disc.radius() + 1.5;
            }
            assertTrue(atARim, () -> "gas at " + source + " is at no disc's rim");
        }
    }


    @Test
    void aHoleSendsNoMoreThanItsCap() throws Exception {
        HoleGas gas = gasOf(gassing(mist(DiscTheme.Surface.TOP, 1, new GasShape.Cylinder(1, 1))), DiscThemeTest.VANILLA, 0);
        assertEquals(HoleGas.MAX_SOURCES, gas.sources().size());
        assertTrue(gas.dropped() > 0, "nothing dropped");
    }

    @Test
    void evenDiscsBeyondTheNaturalBankLimitHavePlayerSites() throws Exception {
        RavineSettings settings = DiscThemeTest.shipped();
        RavineCell cell = RavineCells.at(11L, settings, 0, 0).orElseThrow();
        List<Disc> all = IntStream.range(0, HoleGas.MAX_FOGS)
                .mapToObj(i -> new Disc((i % 17) * 24, (i / 17) * 24, 30, 8, 8)).toList();
        List<DiscGround> ground = IntStream.range(0, all.size())
                .mapToObj(i -> new DiscGround(all.get(i), cell.hash(), i, DiscRelief.FLAT, Optional.empty(), List.of())).toList();
        CellDiscs discs = new CellDiscs(() -> all, Collections.nCopies(all.size(), Optional.empty()), ground, RootLayout.NONE, DiscFalls.NONE);
        HoleGas gas = HoleGas.of(settings, DiscThemeTest.VANILLA, cell, discs);
        assertEquals(all.size(), gas.banks().size());
        assertEquals(HoleGas.MAX_FOGS - 1, gas.banks().stream().filter(DiscBank::natural).count());
        var hole = new RavineFootprint.HoleGasAt(cell.centreX(), cell.centreZ(), gas, discs);
        DiscBank last = gas.banks().getLast();
        int x = (int) all.getLast().x();
        int z = (int) all.getLast().z();
        assertEquals(0, hole.outletDistance(last, x, 29, z));
        assertEquals(2, hole.outletDistance(last, x + 7, 31, z));
        assertEquals(Integer.MAX_VALUE, hole.outletDistance(last, x + 8, 29, z));
        assertEquals(Integer.MAX_VALUE, hole.outletDistance(last, x, 50, z));
        assertEquals(Integer.MAX_VALUE, hole.outletDistance(last, x, 23, z));
    }

    /** The owner's rule: every dense bank rolls over its disc's edge, and no other mist does. */
    @Test
    void everyDenseBankSpillsAndNoOther() throws Exception {
        int spilling = 0;
        for (int cellZ = 0; cellZ < 3; cellZ++) {
            for (DiscBank bank : gasOf(DiscThemeTest.shipped(), DiscThemeTest.VANILLA, cellZ).banks()) {
                assertEquals(!bank.fog().medium().equals(MIST), !bank.spills().isEmpty(), () -> "the bank " + bank);
                spilling += bank.spills().isEmpty() ? 0 : 1;
            }
        }
        assertTrue(spilling > 0, "no bank spills");
    }

    // The fingers of a bank differ in rate, and the library refuses a source above its limit, which would cost the hole all its gas.
    @Test
    void aSpillAtTheHighestRateStaysWithinTheLibrarysLimit() throws Exception {
        var json = RavineSettings.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, DiscThemeTest.shipped()).getOrThrow().getAsJsonObject();
        json.getAsJsonObject("gas").getAsJsonObject("disc_fog").getAsJsonObject("spill").addProperty("rate", GasSettings.MOST_RATE);
        RavineSettings settings = RavineSettings.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json).getOrThrow();
        List<GasSpill> spills = gasOf(settings, DiscThemeTest.VANILLA, 0).banks().stream().flatMap(bank -> bank.spills().stream()).toList();
        assertTrue(spills.stream().anyMatch(spill -> spill.rate() == GasSettings.MOST_RATE), "no spill reaches the limit");
        assertTrue(spills.stream().allMatch(spill -> spill.rate() <= GasSettings.MOST_RATE), () -> "over the limit: " + spills);
    }
}
