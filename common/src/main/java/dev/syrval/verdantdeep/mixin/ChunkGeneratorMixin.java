package dev.syrval.verdantdeep.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.syrval.verdantdeep.compat.DiscGrower;
import dev.syrval.verdantdeep.compat.OutsideStructures;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Disc growth, and what may generate of a structure from outside the mod near a hole.
 *
 * <p>Decoration is the one step that may place features, with their reach into neighbouring chunks, and this is
 * its single entry point for every chunk whatever its biomes. Vanilla has finished its own features by the tail, so what a
 * disc grows is not built over.
 *
 * <p>Structures are drawn up in one place, whichever mod they are from. Turning one down there, before the chunk stores its
 * start, keeps its blocks and its changes to the terrain out alike, and {@code /locate} does not name it. A structure placed
 * by command does not come this way, and neither does the mod's own look ahead at its city.
 */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("TAIL"))
    private void verdantDeep$growOnDiscs(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
        DiscGrower.grow(level, chunk, (ChunkGenerator) (Object) this, structureManager);
    }

    @WrapOperation(
            method = "tryGenerateStructure",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/structure/Structure;generate(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"))
    private StructureStart verdantDeep$keepOutOfShaftAndCity(
            Structure structure, RegistryAccess registries, ChunkGenerator generator, BiomeSource biomeSource, RandomState randomState,
            StructureTemplateManager templates, long seed, ChunkPos chunk, int references, LevelHeightAccessor heights,
            Predicate<Holder<Biome>> validBiome, Operation<StructureStart> original) {
        StructureStart start = original.call(
                structure, registries, generator, biomeSource, randomState, templates, seed, chunk, references, heights, validBiome);
        return OutsideStructures.fit(start, ((RavineFootprintHolder) (Object) randomState).verdantDeep$footprint(), registries);
    }
}
