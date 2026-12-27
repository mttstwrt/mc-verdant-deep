package dev.syrval.verdantdeep.ravine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class EntranceSlopeTest {
    static {
        MinecraftBootstrap.init();
    }

    private static final DiscLayout EMPTY = List::of;
    private static final RavineBounds BOUNDS = new RavineBounds(-40, 160);

    private static ConeSettings shippedCone() throws IOException {
        try (var reader = new InputStreamReader(EntranceSlopeTest.class.getResourceAsStream(
                "/data/verdant_deep/worldgen/density_function/ravine/carve.json"), StandardCharsets.UTF_8)) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            return ConeSettings.CODEC.parse(JsonOps.INSTANCE, json.get("cone")).getOrThrow();
        }
    }

    private static double distance(RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell,
            double radius, double y, double angle) {
        return ConeShape.signedDistance(settings, cone, bounds, cell, EMPTY,
                cell.centreX() + radius * Math.cos(angle), y, cell.centreZ() + radius * Math.sin(angle));
    }

    @Test
    void theShippedEntranceVariesItsJoinAroundTheUpperPlatformsWithoutMovingThem() throws IOException {
        ConeSettings cone = shippedCone();
        RavineSettings settings = ConeShapeTest.withCone(cone, DiscTest.VARIED);
        RavineCell cell = RavineCells.at(7L, settings, 0, 0).orElseThrow();
        ConeDiscLayout layout = new ConeDiscLayout(settings, cone, BOUNDS, cell);
        double upperFloor = layout.nominalFloor(layout.layers() - 1);
        double bottom = ConeShape.entranceFloor(cone, BOUNDS, cell);
        assertTrue(bottom >= upperFloor - cone.layerSpacing() && bottom <= upperFloor + 12,
                "the slope ends near the upper platforms, with at most a short drop");
        double join = ConeShape.radiusAt(settings, cone, BOUNDS, bottom);
        for (int degrees = 0; degrees < 360; degrees += 10) {
            double angle = Math.toRadians(degrees);
            assertTrue(distance(settings, cone, BOUNDS, cell, join + 20, Math.max(upperFloor, bottom + 8), angle) < 0,
                    "terrain above the local join is opened by the approach");
            assertTrue(distance(settings, cone, BOUNDS, cell, join + 20, bottom - 1, angle) > 0,
                    "the lower chasm wall is retained");
        }
    }

    @Test
    void theApproachWidensGraduallyAndStaysInsideTheFootprint() throws IOException {
        ConeSettings cone = shippedCone();
        RavineSettings settings = ConeShapeTest.withCone(cone, DiscTest.VARIED);
        RavineCell cell = RavineCells.at(11L, settings, 0, 0).orElseThrow();
        double bottom = ConeShape.entranceFloor(cone, BOUNDS, cell);
        for (int degrees = 0; degrees < 360; degrees += 15) {
            double angle = Math.toRadians(degrees);
            double previous = 0;
            for (double y = bottom + 2; y <= BOUNDS.topY() + 12; y += 2) {
                double radius = 0;
                while (distance(settings, cone, BOUNDS, cell, radius, y, angle) < 0) {
                    radius++;
                }
                assertTrue(radius >= previous, "the approach widens towards the surface");
                assertTrue(previous == 0 || radius - previous <= 12, "no abrupt horizontal shelf");
                assertTrue(radius < cone.outerRadius(), "the approach meets rock before the footprint boundary");
                previous = radius;
            }
        }
    }

    @Test
    void rootAnchorsFollowTheLoweredWallAndColumnsUnderOpenSkyHaveNoCeiling() throws IOException {
        ConeSettings cone = shippedCone();
        RavineSettings settings = ConeShapeTest.withCone(cone, DiscTest.VARIED);
        RavineCell cell = RavineCells.at(13L, settings, 0, 0).orElseThrow();
        double y = BOUNDS.topY() - 20;
        double wall = ConeShape.wallRadiusAt(settings, cone, BOUNDS, cell, cell.centreX() + 1, cell.centreZ(), y);
        assertTrue(wall > cone.topRadius() + 30, "root attachment follows the broadened entrance");
        assertTrue(distance(settings, cone, BOUNDS, cell, wall - 1, y, 0) < 0);
        assertTrue(distance(settings, cone, BOUNDS, cell, wall + 1, y, 0) > 0);
        assertTrue(ConeShape.wallOver(settings, cone, BOUNDS, cell, cell.centreX() + 50, cell.centreZ()).isEmpty(),
                "a column opened into the entrance cannot hold a hanging root");
    }

    @Test
    void theShippedShapesBreakUpTheSlopeAndLeaveTheShelvesAndTheirSupportsAlone() throws Exception {
        RavineSettings settings = DiscThemeTest.shipped();
        ConeSettings cone = settings.cone().orElseThrow();
        for (long seed = 1; seed <= 4; seed++) {
            RavineCell cell = RavineCells.at(seed, settings, 0, 0).orElseThrow();
            CellDiscs discs = CellDiscs.of(settings, BOUNDS, cell);
            EntranceShapes shapes = discs.walls().entrance();
            Set<String> kinds = shapes.summaries(settings, cone, BOUNDS, cell).stream().map(EntranceShapeSummary::kind).collect(Collectors.toSet());
            assertEquals(Set.of("outcrop", "slump", "step"), kinds, "every kind has a place in the slope of seed " + seed);
            for (Disc disc : discs.layout().discs()) {
                if (!discs.layout().isSurface(disc)) {
                    continue;
                }
                DiscScatter.forEachColumn(disc, DiscTheme.Surface.TOP, (x, z, fromAxis) -> {
                    double top = disc.topAt(fromAxis);
                    if (ConeShape.signedDistance(settings, cone, BOUNDS, cell, EMPTY, x, top + 1, z) < 0) {
                        assertEquals(0, shapes.liftAt(x, z), "a shape at an open shelf's column " + x + ", " + z);
                    }
                });
            }
        }
    }

    @Test
    void aWideBowlKeepsHeightsOnlyWhereItsShapesAre() {
        double centreX = -3000.4;
        double centreZ = 1200.7;
        for (double turn : new double[] {0.1, 0.4, 0.6, 0.9}) {
            var shape = new EntranceShape(EntranceShape.Kind.OUTCROP, 5L, 40, turn, 2000, 30, 20, 8);
            var shapes = new EntranceShapes(List.of(shape), centreX, centreZ);
            assertTrue(shapes.keptChunks() >= 1 && shapes.keptChunks() <= 16, "chunks kept for one outcrop: " + shapes.keptChunks());
            int middleX = (int) Math.round(centreX + 2000 * Math.cos(2 * Math.PI * turn));
            int middleZ = (int) Math.round(centreZ + 2000 * Math.sin(2 * Math.PI * turn));
            double most = 0;
            for (int x = middleX - 60; x <= middleX + 60; x++) {
                for (int z = middleZ - 60; z <= middleZ + 60; z++) {
                    double lift = shape.liftAt(x, z, Math.atan2(z - centreZ, x - centreX) / (2 * Math.PI), Math.hypot(x - centreX, z - centreZ));
                    assertEquals(lift, shapes.liftAt(x, z), 1e-4, "column " + x + ", " + z);
                    most = Math.max(most, lift);
                }
            }
            assertTrue(most > 6, "the outcrop stands out of the slope");
        }
    }

    @Test
    void shapesNeedABowlThatReachesBelowTheLip() throws Exception {
        var json = RavineSettings.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, DiscThemeTest.shipped()).getOrThrow().getAsJsonObject();
        assertTrue(RavineSettings.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json).isSuccess());
        json.getAsJsonObject("cone").getAsJsonObject("rim").getAsJsonObject("collar").addProperty("depth", 0);
        assertTrue(RavineSettings.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json).isError());
    }

    @Test
    void omittingDepthKeepsExistingPacksAndRejectsNegativeDepth() throws IOException {
        var json = ConeSettings.CODEC.encodeStart(JsonOps.INSTANCE, shippedCone()).getOrThrow().getAsJsonObject();
        var collar = json.getAsJsonObject("rim").getAsJsonObject("collar");
        collar.remove("depth");
        assertEquals(0, ConeSettings.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().rim().orElseThrow().collar().depth());
        collar.addProperty("depth", -1);
        assertTrue(ConeSettings.CODEC.parse(JsonOps.INSTANCE, json).isError());
    }
}
