package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.CityGround;
import dev.syrval.verdantdeep.ravine.RavineCarve;
import dev.syrval.verdantdeep.ravine.RavineCell;
import dev.syrval.verdantdeep.ravine.RavineCells;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/**
 * A part of the city on a hole's floor, laid out as a whole and shared between five starts: one in the hole's middle and one
 * four chunks out on each side. A chunk looks only eight chunks away for starts, so a single start in the middle would lose
 * what lies at the cavern's wall.
 *
 * <p>The waterworks and the streets are two structures because terrain adapts to a whole structure or not at all: buildings
 * need level ground under them, and the aqueducts must not have the wall they run into cut away.
 */
public abstract sealed class CityStructure extends Structure permits CityStreetsStructure, RavineCityStructure {
    static final int ARM_CHUNKS = 4;

    final Holder<DensityFunction> ravine;

    CityStructure(StructureSettings settings, Holder<DensityFunction> ravine) {
        super(settings);
        this.ravine = ravine;
    }

    /** Where a city stands: {@code paving} is the top block of the cavern's floor in the middle of the hole. */
    record Site(RavineCell hole, BlockPos paving, CityGround ground) {}

    static ChunkPos start(RavineCell cell, Optional<Direction> arm) {
        var centre = new ChunkPos(BlockPos.containing(cell.centreX(), 0, cell.centreZ()));
        return arm.map(out -> new ChunkPos(centre.x + ARM_CHUNKS * out.getStepX(), centre.z + ARM_CHUNKS * out.getStepZ())).orElse(centre);
    }

    /** The middle and the four sides, each of which has a start of its own. */
    static Stream<Optional<Direction>> arms() {
        return Stream.concat(Stream.of(Optional.empty()), Direction.Plane.HORIZONTAL.stream().map(Optional::of));
    }

    /** The pieces that belong to the start on one side of the city, or in its middle. */
    abstract List<? extends StructurePiece> pieces(GenerationContext context, Site site, Optional<Direction> arm);

    @Override
    public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        return siteAt(context).flatMap(site -> arms().filter(arm -> start(site.hole(), arm).equals(context.chunkPos())).findFirst().map(arm -> {
            BlockPos middle = arm.map(out -> site.paving().relative(out, ARM_CHUNKS * 16)).orElse(site.paving());
            return new GenerationStub(middle, builder -> pieces(context, site, arm).forEach(builder::addPiece));
        }));
    }

    private Optional<Site> siteAt(GenerationContext context) {
        var settings = RavineCarve.settingsOf(ravine.value());
        var chunk = context.chunkPos();
        var footprint = ((RavineFootprintHolder) (Object) context.randomState()).verdantDeep$footprint();
        return RavineCells.containing(context.seed(), settings, chunk.getMinBlockX(), chunk.getMinBlockZ()).flatMap(hole ->
                settings.resolveBounds(new WorldGenerationContext(context.chunkGenerator(), context.heightAccessor())).flatMap(bounds -> {
                    var paving = BlockPos.containing(hole.centreX(), bounds.floorY() - 1, hole.centreZ());
                    return footprint.cityGroundAt(paving.getX(), paving.getZ()).map(ground -> new Site(hole, paving, ground));
                }));
    }
}
