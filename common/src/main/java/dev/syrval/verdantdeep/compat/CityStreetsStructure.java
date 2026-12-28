package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * The city's side streets and buildings, which {@link CityStreets} lays out. Every start lays the whole city out and keeps the
 * pieces nearest to it, so no piece is built twice and none lies too far from its start.
 */
public final class CityStreetsStructure extends CityStructure {
    public static final MapCodec<CityStreetsStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            DensityFunction.CODEC.fieldOf("ravine").forGetter(s -> s.ravine),
            StructureTemplatePool.CODEC.fieldOf("streets").forGetter(s -> s.streets),
            StructureTemplatePool.CODEC.fieldOf("buildings").forGetter(s -> s.buildings)
    ).apply(i, CityStreetsStructure::new));
    public static final StructureType<CityStreetsStructure> TYPE = () -> CODEC;

    private final Holder<StructureTemplatePool> streets;
    private final Holder<StructureTemplatePool> buildings;

    private CityStreetsStructure(StructureSettings settings, Holder<DensityFunction> ravine, Holder<StructureTemplatePool> streets,
            Holder<StructureTemplatePool> buildings) {
        super(settings, ravine);
        this.streets = streets;
        this.buildings = buildings;
    }

    @Override
    List<PoolElementStructurePiece> pieces(GenerationContext context, Site site, Optional<Direction> arm) {
        return CityStreets.of(site, context.structureTemplateManager(), streets.value(), buildings.value()).stream()
                .filter(piece -> nearestArm(site, piece).equals(arm)).toList();
    }

    private static Optional<Direction> nearestArm(Site site, PoolElementStructurePiece piece) {
        var middle = piece.getBoundingBox().getCenter();
        int dx = middle.getX() - site.paving().getX();
        int dz = middle.getZ() - site.paving().getZ();
        return Math.max(Math.abs(dx), Math.abs(dz)) <= ARM_CHUNKS * 8 ? Optional.empty() : Optional.of(Direction.getNearest(dx, 0, dz));
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
