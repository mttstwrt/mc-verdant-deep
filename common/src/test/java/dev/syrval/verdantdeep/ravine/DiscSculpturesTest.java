package dev.syrval.verdantdeep.ravine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** The tall rocks on a disc: that each is one piece standing on its ground, clear of all that was there before it. */
class DiscSculpturesTest {
    static {
        MinecraftBootstrap.init();
    }

    @Test
    void everySculptureStandsOnItsGroundInOnePieceAndClearOfTheRest() throws Exception {
        // Every disc of a hole gets the shipped theme that has sculptures, for more of them, and its ponds and falls with them.
        RavineSettings settings = DiscGroundTest.with(
                DiscThemeTest.shipped().discThemes().stream().filter(theme -> theme.ground().sculptures().isPresent()).findFirst().orElseThrow());
        int seen = 0;
        for (long seed = 1; seed <= 3; seed++) {
            RavineCell cell = RavineCells.at(seed, settings, 0, 0).orElseThrow();
            CellDiscs cellDiscs = CellDiscs.of(settings, DiscThemeTest.VANILLA, cell);
            for (DiscGround ground : cellDiscs.grounds()) {
                Optional<DiscSculptures> wanted = ground.relief().sculptures();
                assertTrue(wanted.isPresent() || ground.sculptures().isEmpty());
                var others = new HashSet<BlockPos>();
                for (DiscSculptures.Sculpture sculpture : ground.sculptures()) {
                    Set<BlockPos> rock = blocksOf(sculpture, ground.disc());
                    String what = "seed " + seed + ", disc " + ground.index() + ", near " + rock.iterator().next();
                    assertEquals(rock, joinedToTheGround(rock, ground), "loose rock at " + what);
                    int top = rock.stream().mapToInt(BlockPos::getY).max().orElseThrow();
                    int foot = rock.stream().mapToInt(BlockPos::getY).min().orElseThrow();
                    assertTrue(top - foot < wanted.get().height().maxInclusive() + 4, "too tall at " + what);
                    for (BlockPos pos : rock) {
                        int x = pos.getX();
                        int z = pos.getZ();
                        int floor = ground.topBlockAt(x, z);
                        assertTrue(pos.getY() > floor, "rock in the ground at " + what);
                        assertTrue(Math.hypot(x - ground.disc().x(), z - ground.disc().z()) < ground.disc().radius() - 2, "over the rim at " + what);
                        for (DiscGround.Flat flat : ground.flats()) {
                            assertTrue(Math.hypot(x - flat.x(), z - flat.z()) >= flat.radius(), "on a ruin, a trove or a fall at " + what);
                        }
                        if (pos.getY() == floor + 1 && ground.water().isPresent()) {
                            assertEquals(0, ground.water().get().depthAt(ground.disc(), cell.hash(), ground.index(), x, z), "in a pond at " + what);
                        }
                        if (pos.getY() > floor + 3) {
                            assertTrue(RavineShape.rockDistance(settings, DiscThemeTest.VANILLA, cell, cellDiscs.layout(), x, pos.getY(), z) > 0, "in a disc's rock at " + what);
                        }
                        assertFalse(others.contains(pos), "in another at " + what);
                    }
                    others.addAll(rock);
                    seen++;
                }
            }
        }
        assertTrue(seen > 60, "only " + seen + " sculptures in three holes");
    }

    // The blocks as chunks ask for them, each chunk its own part.
    private static Set<BlockPos> blocksOf(DiscSculptures.Sculpture sculpture, Disc disc) {
        var rock = new HashSet<BlockPos>();
        int reach = (int) disc.radius() + 1;
        for (int x = Math.floorDiv((int) disc.x() - reach, 16) * 16; x <= disc.x() + reach; x += 16) {
            for (int z = Math.floorDiv((int) disc.z() - reach, 16) * 16; z <= disc.z() + reach; z += 16) {
                sculpture.forEachBlock(x, z, -64, 320, DiscBlockTest.ALL,
                        (px, py, pz, block) -> assertTrue(rock.add(new BlockPos(px, py, pz)) && sculpture.holds(px, py, pz), "a block given twice"));
            }
        }
        return rock;
    }

    private static Set<BlockPos> joinedToTheGround(Set<BlockPos> rock, DiscGround ground) {
        var joined = new HashSet<BlockPos>();
        var next = new ArrayDeque<BlockPos>();
        rock.stream().filter(pos -> pos.getY() == ground.topBlockAt(pos.getX(), pos.getZ()) + 1).forEach(next::add);
        while (!next.isEmpty()) {
            BlockPos pos = next.pop();
            if (joined.add(pos)) {
                for (BlockPos beside : List.of(pos.above(), pos.below(), pos.north(), pos.south(), pos.east(), pos.west())) {
                    if (rock.contains(beside)) {
                        next.push(beside);
                    }
                }
            }
        }
        return joined;
    }
}
