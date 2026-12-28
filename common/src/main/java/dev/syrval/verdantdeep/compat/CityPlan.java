package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.HoleBuildings;
import dev.syrval.verdantdeep.ravine.RavineCell;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Where a hole's city will stand, whether or not its chunk has been generated. A structure start follows from the seed, its
 * chunk and the level's registries alone, so running the city's own generation for the five starts gives the same pieces
 * {@link ChunkGenerator#createStructures} will. That holds because every city pool is rigid: a piece that followed the terrain
 * would read the noise, which waits for the very discs this is asked for. A level made without structures is answered as if it
 * had them.
 */
record CityPlan(
        RegistryAccess registries, ChunkGenerator generator, RandomState state, StructureTemplateManager templates, long seed,
        LevelHeightAccessor height) implements HoleBuildings {
    @Override
    public List<BoundingBox> in(RavineCell cell) {
        var centre = RavineCityStructure.centre(cell);
        return registries.registryOrThrow(Registries.STRUCTURE).stream()
                .filter(RavineCityStructure.class::isInstance)
                .flatMap(city -> starts(centre).map(chunk -> city.generate(
                        registries, generator, generator.getBiomeSource(), state, templates, seed, chunk, 0, height, city.biomes()::contains)))
                .flatMap(start -> start.getPieces().stream())
                .map(StructurePiece::getBoundingBox)
                .toList();
    }

    private static Stream<ChunkPos> starts(ChunkPos centre) {
        return Stream.concat(Stream.of(centre), Direction.Plane.HORIZONTAL.stream().map(side -> RavineCityStructure.arm(centre, side)));
    }
}
