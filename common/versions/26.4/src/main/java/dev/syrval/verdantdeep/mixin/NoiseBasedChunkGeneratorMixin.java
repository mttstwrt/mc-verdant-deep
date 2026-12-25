package dev.syrval.verdantdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.syrval.verdantdeep.compat.DiscPainter;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What a ravine changes in how a chunk's terrain is made: its density, and the discs' materials once it is shaped. */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
    /**
     * The density with the ravines in it. The generator reads the function from its settings, which every level that uses them
     * shares, and has the level's own state sample it; the state carries what this level uses instead.
     */
    @ModifyExpressionValue(
            method = "createNoiseChunk",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;finalDensity()Lnet/minecraft/world/level/levelgen/densityfunction/DensityFunction;"))
    private DensityFunction verdantDeep$carveRavines(DensityFunction own, @Local(argsOnly = true) RandomState random) {
        DensityFunction carved = ((RavineFootprintHolder) (Object) random).verdantDeep$finalDensity();
        return carved != null ? carved : own;
    }

    /**
     * Disc materials. The terrain step touches only its own chunk and runs for every chunk whatever its biome. Every
     * neighbour's features wait for it, so painting here never covers something a feature placed, and the result does not
     * depend on the order chunks generate in. The surface and the carvers are part of this step, so neither undoes it.
     */
    @Inject(
            method = "buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;Lnet/minecraft/world/level/levelgen/NoiseSettings;)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("RETURN"))
    private void verdantDeep$paintDiscs(
            ChunkAccess chunk,
            Blender blender,
            RandomState random,
            StructureManager structureManager,
            WorldGenRegion region,
            Set<Holder<Biome>> possibleBiomes,
            NoiseSettings noiseSettings,
            CallbackInfoReturnable<ChunkAccess> cir) {
        DiscPainter.paint(region, random, chunk, random.seed());
    }
}
