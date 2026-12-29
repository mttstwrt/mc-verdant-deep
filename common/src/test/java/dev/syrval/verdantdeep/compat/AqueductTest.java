package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.syrval.verdantdeep.ravine.CityGround;
import dev.syrval.verdantdeep.ravine.RavineCell;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class AqueductTest {
    private static final BlockPos PAVING = new BlockPos(0, -41, 0);

    /** A round cavern whose wall leans in, with a wide disc before the wall on some sides. */
    private record Cavern(Collection<Direction> discs, int discBottom) implements CityGround {
        @Override
        public boolean isOpen(int x, int y, int z) {
            return y > PAVING.getY() && Math.hypot(x, z) < 136 - 0.7 * (y - PAVING.getY());
        }

        @Override
        public boolean isStem(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean isDisc(int x, int y, int z, int margin) {
            return y > discBottom - margin && y < discBottom + 6 + margin
                    && discs.stream().anyMatch(side -> x * side.getStepX() + z * side.getStepZ() > 80 - margin);
        }
    }

    private static Collection<Aqueduct> lines(long hash, Cavern cavern) {
        var hole = new RavineCell(0, 0, 1, 0, 0, 100, RavineCell.Bend.NONE, RavineCell.Lean.NONE, hash);
        return Aqueduct.of(new CityStructure.Site(hole, PAVING, cavern)).values();
    }

    private static boolean waterfallMeetsDisc(Aqueduct line, Cavern cavern) {
        Aqueduct.Waterfall waterfall = line.waterfall().orElseThrow();
        for (int height = 2; height <= waterfall.drop(); height++) {
            BlockPos water = line.at(waterfall.landing(), Aqueduct.bed(waterfall.landing()) + 1 + height, 0);
            if (cavern.isDisc(water.getX(), water.getY(), water.getZ(), 0)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void aSideBehindADiscIsBroken() {
        for (int hash = 0; hash < 16; hash++) {
            var cavern = new Cavern(List.of(Direction.EAST), -10);
            var lines = lines(hash, cavern);
            assertEquals((hash & 8) != 0 ? 3 : 2, lines.stream().filter(Aqueduct::isWet).count());
            assertFalse(lines.stream().anyMatch(line -> line.out() == Direction.EAST && line.isWet()));
        }
    }

    @Test
    void waterComesFromUnderTheDiscsWhereTheyCoverTheWall() {
        for (int hash = 0; hash < 16; hash++) {
            var cavern = new Cavern(Direction.Plane.HORIZONTAL.stream().toList(), -4);
            var wet = lines(hash, cavern).stream().filter(Aqueduct::isWet).toList();
            assertEquals(2, wet.size());
            assertTrue(wet.stream().noneMatch(line -> waterfallMeetsDisc(line, cavern)));
        }
    }

    @Test
    void aSpurCarriesTheSpoutOutWhereLowDiscsShutOffThreeSides() {
        for (int hash = 0; hash < 16; hash++) {
            for (Direction free : Direction.Plane.HORIZONTAL) {
                // So low that nothing falls six blocks at any of the usual landings.
                var cavern = new Cavern(Direction.Plane.HORIZONTAL.stream().filter(side -> side != free).toList(), -10);
                var wet = lines(hash, cavern).stream().filter(Aqueduct::isWet).toList();
                assertEquals(2, wet.size());
                Aqueduct spur = wet.stream().filter(line -> line.out() != free).findFirst().orElseThrow();
                Aqueduct.Waterfall waterfall = spur.waterfall().orElseThrow();
                assertTrue(waterfall.drop() >= Aqueduct.LOW_DROP);
                assertFalse(waterfallMeetsDisc(spur, cavern));
                // Rock all the way from the wall to the water.
                int rock = Aqueduct.SPOUT_LENGTH * (1 + (int) spur.parts().stream()
                        .filter(part -> part.template().equals(Aqueduct.spurTemplate(waterfall.drop()))).count());
                assertTrue(rock - 2 >= waterfall.gap() && waterfall.gap() > Aqueduct.SPOUT_LENGTH);
            }
        }
    }
}
