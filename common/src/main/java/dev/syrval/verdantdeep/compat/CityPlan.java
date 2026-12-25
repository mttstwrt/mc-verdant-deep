package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.HoleBuildings;
import dev.syrval.verdantdeep.ravine.RavineCell;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Where a hole's city will stand, whether or not its chunk has been generated. A structure start follows from the seed, its
 * chunk and the level's registries alone, so running the city's own generation for the hole's centre gives the same pieces
 * {@link ChunkGenerator#createStructures} will. That holds because every city pool is rigid: a piece that followed the terrain
 * would read the noise, which waits for the very discs this is asked for. A level made without structures is answered as if it
 * had them.
 */
record CityPlan(
        RegistryAccess registries, ChunkGenerator generator, RandomState state, StructureTemplateManager templates, long seed,
        LevelHeightAccessor height) implements HoleBuildings {
    @Override
    public List<BoundingBox> in(RavineCell cell) {
        var chunk = new ChunkPos(
                SectionPos.blockToSectionCoord(Mth.floor(cell.centreX())), SectionPos.blockToSectionCoord(Mth.floor(cell.centreZ())));
        return registries.lookupOrThrow(Registries.STRUCTURE).listElements().map(Holder::value)
                .filter(RavineCityStructure.class::isInstance)
                .flatMap(city -> city.findValidGenerationPoint(new Structure.GenerationContext(
                        registries, generator, generator.getBiomeSource(),
                        //? if >=26.1
                        /*state.createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED),*/
                        state, templates, seed, chunk, height, city.biomes()::contains)).stream())
                .flatMap(point -> point.getPiecesBuilder().build().pieces().stream())
                .map(StructurePiece::getBoundingBox)
                .toList();
    }
}
