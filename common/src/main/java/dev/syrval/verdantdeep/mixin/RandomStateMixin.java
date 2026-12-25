package dev.syrval.verdantdeep.mixin;

import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.world.level.levelgen.RandomState;
//? if >=26.1 {
/*import net.minecraft.world.level.levelgen.DensityFunction;
import org.jspecify.annotations.Nullable;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Carries the level's ravine footprint from the density hook to the noise fill (see NoiseChunkMixin). */
@Mixin(RandomState.class)
abstract class RandomStateMixin implements RavineFootprintHolder {
    // Set once on the server thread before any chunk task runs; volatile keeps the hand-off to worker threads safe.
    @Unique
    private volatile RavineFootprint verdantDeep$footprint = RavineFootprint.NONE;
    //? if >=26.1 {
    /*@Unique
    private volatile @Nullable DensityFunction verdantDeep$finalDensity;
    *///?}

    @Override
    public RavineFootprint verdantDeep$footprint() {
        return verdantDeep$footprint;
    }

    @Override
    public void verdantDeep$setFootprint(RavineFootprint footprint) {
        verdantDeep$footprint = footprint;
    }

    //? if >=26.1 {
    /*@Override
    public @Nullable DensityFunction verdantDeep$finalDensity() {
        return verdantDeep$finalDensity;
    }

    @Override
    public void verdantDeep$setFinalDensity(DensityFunction finalDensity) {
        verdantDeep$finalDensity = finalDensity;
    }
    *///?}
}
