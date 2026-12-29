package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

/** The reach of a mineshaft corridor's supports, as {@code MineShaftCorridor.fillPillarDownOrChainUp} has it. */
class OutsideStructuresTest {
    private static final int PLANK = -20;
    private static final int NOWHERE = 1000;

    @Test
    void aPostStandsOnGroundUpTo21BlocksUnderThePlanks() {
        assertEquals(column(PLANK - 19, PLANK), support(20, NOWHERE));
        assertEquals(column(PLANK - 20, PLANK), support(21, NOWHERE));
        assertEquals(Optional.empty(), support(22, NOWHERE));
    }

    @Test
    void aChainHangsFromARoofUpTo51BlocksOverThePlanks() {
        assertEquals(column(PLANK, PLANK + 49), support(NOWHERE, 50));
        assertEquals(column(PLANK, PLANK + 50), support(NOWHERE, 51));
        assertEquals(Optional.empty(), support(NOWHERE, 52));
    }

    private static Optional<BoundingBox> support(int ground, int roof) {
        return OutsideStructures.supportAt(new BlockPos(3, PLANK, 5), y -> y > PLANK - ground && y < PLANK + roof);
    }

    private static Optional<BoundingBox> column(int minY, int maxY) {
        return Optional.of(new BoundingBox(3, minY, 5, 3, maxY, 5));
    }
}
