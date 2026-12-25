package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
//? if <26.1
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Leaves every open block inside the carved ravine volume as air. Without this, the volume fills with aquifer water
 * and lava pockets, or with the global lava level when the floor is deep. Natural terrain next to the volume keeps
 * its vanilla fluids, so lava and water meet the ravine walls as they would any other cave.
 */
public record FootprintAquifer(Aquifer delegate, RavineFootprint footprint) implements Aquifer {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    public static Aquifer wrap(Aquifer aquifer, RavineFootprint footprint) {
        return footprint == RavineFootprint.NONE ? aquifer : new FootprintAquifer(aquifer, footprint);
    }

    @Override
    //? if <26.1 {
    public BlockState computeSubstance(DensityFunction.FunctionContext context, double density) {
        int x = context.blockX();
        int y = context.blockY();
        int z = context.blockZ();
    //?} else
    //public BlockState computeSubstance(int x, int y, int z, double density) {
        // Vanilla treats density > 0 as solid and leaves it to the default block; only open blocks are ours.
        if (density <= 0 && footprint.isOpen(x, y, z)) {
            return AIR;
        }
        return delegate.computeSubstance(/*? if <26.1 {*/ context /*?} else {*/ /*x, y, z *//*?}*/, density);
    }

    // May be stale after we answered AIR, which is harmless: the generator only schedules ticks for fluid blocks.
    @Override
    public boolean shouldScheduleFluidUpdate() {
        return delegate.shouldScheduleFluidUpdate();
    }
}
