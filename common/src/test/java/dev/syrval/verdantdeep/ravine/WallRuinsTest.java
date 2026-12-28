package dev.syrval.verdantdeep.ravine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class WallRuinsTest {
    static {
        MinecraftBootstrap.init();
    }

    private static final RavineBounds LEVEL = DiscThemeTest.LEVEL;
    private static final long SEED = 11L;

    /** A front's template is taller than its alcove, so one can reach the alcove over it. */
    @Test
    void piecesKeepToTheirOwnAlcove() throws Exception {
        WallRuins ruins = stacked();
        List<WallRuins.WallRuin> both = ruins.ruins();
        for (WallRuins.WallRuin own : both) {
            WallRuins.WallRuin other = both.get(1 - both.indexOf(own));
            for (BlockPos corner : cornersOf(own)) {
                assertTrue(blocksIn(ruins, corner, own.alcove()) > 50, "a piece has blocks in its own alcove");
                assertEquals(0, blocksIn(ruins, corner, other.alcove()), "a piece has no block in the other alcove");
            }
        }
        BlockPos nowhere = cornersOf(both.getFirst()).getFirst().above();
        assertFalse(both.stream().anyMatch(ruin -> blocksIn(ruins, nowhere, ruin.alcove()) > 0), "a template that is no ruin's has no alcove");
    }

    /** A piece's alcove is known by the corner of its template, which follows from these sizes. */
    @Test
    void templatesHaveTheSizesPlannedFor() throws Exception {
        for (WallRuins.Kind kind : WallRuins.Kind.values()) {
            for (int capital : new int[] {3, 4, 6}) {
                assertEquals(new Vec3i(WallRuins.WIDTH, 20, WallRuins.FRONT_DEPTH), sizeOf("front/" + kind.label() + "_" + capital));
            }
            assertEquals(new Vec3i(WallRuins.WIDTH, 20, WallRuins.BACK_DEPTH), sizeOf("back/" + kind.label()));
        }
    }

    private static Vec3i sizeOf(String template) throws Exception {
        try (var in = WallRuinsTest.class.getResourceAsStream("/data/verdant_deep/structure/wall_ruins/" + template + ".nbt")) {
            ListTag size = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()).getList("size", Tag.TAG_INT);
            return new Vec3i(size.getInt(0), size.getInt(1), size.getInt(2));
        }
    }

    private static List<BlockPos> cornersOf(WallRuins.WallRuin ruin) {
        return List.of(WallRuins.cornerOf(ruin.front(), WallRuins.FRONT_DEPTH), WallRuins.cornerOf(ruin.back(), WallRuins.BACK_DEPTH));
    }

    private static int blocksIn(WallRuins ruins, BlockPos corner, WallShape alcove) {
        BlockPos middle = cornersOf(ruins.ruins().getFirst()).getFirst();
        int blocks = 0;
        for (BlockPos pos : BlockPos.betweenClosed(
                middle.getX() - 60, alcove.level() - 1, middle.getZ() - 60, middle.getX() + 60, alcove.highest(), middle.getZ() + 60)) {
            blocks += ruins.holds(corner, pos.getX(), pos.getY(), pos.getZ()) ? 1 : 0;
        }
        return blocks;
    }

    // Two alcoves over one another in a real hole, at a place in its wall where both can hold a ruin.
    private static WallRuins stacked() throws Exception {
        RavineSettings settings = everyAlcove();
        for (int cz = 0; cz < 4; cz++) {
            RavineCell cell = RavineCells.at(SEED, settings, 0, cz).orElseThrow();
            DiscLayout layout = DiscLayouts.of(settings, LEVEL, cell, SurfaceProbe.SOLID);
            RootLayout roots = RootLayout.of(settings, LEVEL, cell, layout, SurfaceProbe.SOLID);
            // Facing west, north, east and south, as a ruin does.
            for (double turn : new double[] {0, 0.25, 0.5, 0.75}) {
                for (int level = LEVEL.floorY() + 20; level < 80; level += 4) {
                    var alcoves = new WallShapes(List.of(alcove(settings, cell, turn, level), alcove(settings, cell, turn, level + 14)),
                            30, EntranceShapes.NONE);
                    WallRuins ruins = WallRuins.of(settings, LEVEL, cell, layout, roots, alcoves);
                    if (ruins.ruins().size() == 2) {
                        return ruins;
                    }
                }
            }
        }
        throw new AssertionError("no place for two alcoves over one another");
    }

    private static WallShape alcove(RavineSettings settings, RavineCell cell, double turn, int level) {
        double angle = 2 * Math.PI * turn;
        double radius = ConeShape.wallRadiusAt(settings, settings.cone().orElseThrow(), LEVEL, cell,
                cell.centreX() + Math.cos(angle), cell.centreZ() + Math.sin(angle), level);
        return new WallShape(WallShape.Kind.ALCOVE, cell.hash(), level, turn, level, 2 * Math.PI * radius, 17, 8.5, 18, 0.3);
    }

    private static RavineSettings everyAlcove() throws Exception {
        return DiscThemeTest.shipped(json -> json.getAsJsonObject("wall_ruins").addProperty("share", 1));
    }
}
