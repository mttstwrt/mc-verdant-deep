package dev.syrval.verdantdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.syrval.verdantdeep.compat.FootprintAquifer;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fluid override. The aquifer decides every open block's fluid (global lava level, local aquifers), so wrapping it is the
 * narrowest point that covers both. The constructor itself asks it where each column's highest block is, so it is wrapped as
 * it is made.
 */
@Mixin(NoiseChunk.class)
abstract class NoiseChunkMixin {
    @ModifyExpressionValue(
            method = "<init>",
            at = {
                @At(
                        value = "INVOKE",
                        target = "Lnet/minecraft/world/level/levelgen/Aquifer$Config;create(Lnet/minecraft/world/level/levelgen/densityfunction/DensitySamplerSet;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"),
                @At(
                        value = "INVOKE",
                        target = "Lnet/minecraft/world/level/levelgen/Aquifer;createDisabled(Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;")
            },
            require = 2)
    private Aquifer verdantDeep$keepFluidsOutOfRavines(Aquifer aquifer, @Local(argsOnly = true) RandomState random) {
        return FootprintAquifer.wrap(aquifer, ((RavineFootprintHolder) (Object) random).verdantDeep$footprint());
    }
}
