package dev.syrval.verdantdeep.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.syrval.verdantdeep.compat.FootprintBiomeResolver;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The biomes of the cavern and of themed discs. Biomes are assigned per chunk from a resolver; wrapping it at the single call
 * that fills them keeps the level's own biome source untouched, so structure and /locate biome checks still see the natural
 * biomes. Every generator goes through here; only one whose settings were carved has a footprint to answer with.
 */
@Mixin(ChunkGenerator.class)
abstract class ChunkBiomesMixin {
    @ModifyExpressionValue(
            method = "doCreateNoiseBiomes",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;decorateBiomeResolver(Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/biome/NoiseBiomeResolver;)Lnet/minecraft/world/level/biome/NoiseBiomeResolver;"))
    private NoiseBiomeResolver verdantDeep$ownBiomes(NoiseBiomeResolver resolver, @Local(argsOnly = true) RandomState random) {
        return FootprintBiomeResolver.wrap(resolver, ((RavineFootprintHolder) (Object) random).verdantDeep$footprint());
    }
}
