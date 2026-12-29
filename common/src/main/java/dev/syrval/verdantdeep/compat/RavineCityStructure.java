package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.syrval.verdantdeep.VerdantDeep;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;

/** The city's waterworks: the pool in the middle and an {@link Aqueduct} on each side. */
public final class RavineCityStructure extends CityStructure {
    static final int POOL_RADIUS = 14;
    private static final int POOL_DEPTH = 4;

    public static final MapCodec<RavineCityStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            DensityFunction.CODEC.fieldOf("ravine").forGetter(s -> s.ravine),
            StructureTemplatePool.CODEC.fieldOf("start_pool").forGetter(s -> s.startPool),
            StructureProcessorType.LIST_CODEC.fieldOf("masonry_processors").forGetter(s -> s.masonry),
            StructureProcessorType.LIST_CODEC.fieldOf("channel_processors").forGetter(s -> s.channel)
    ).apply(i, RavineCityStructure::new));
    public static final StructureType<RavineCityStructure> TYPE = () -> CODEC;

    private final Holder<StructureTemplatePool> startPool;
    private final Holder<StructureProcessorList> masonry;
    private final Holder<StructureProcessorList> channel;

    private RavineCityStructure(StructureSettings settings, Holder<DensityFunction> ravine, Holder<StructureTemplatePool> startPool,
            Holder<StructureProcessorList> masonry, Holder<StructureProcessorList> channel) {
        super(settings, ravine);
        this.startPool = startPool;
        this.masonry = masonry;
        this.channel = channel;
    }

    @Override
    List<PoolElementStructurePiece> pieces(GenerationContext context, Site site, Optional<Direction> arm) {
        return arm.map(out -> line(context, Aqueduct.of(site).get(out)))
                .orElseGet(() -> List.of(piece(context, startPool.value().getRandomTemplate(context.random()),
                        site.paving().offset(-POOL_RADIUS, -POOL_DEPTH, -POOL_RADIUS), Rotation.NONE)));
    }

    private List<PoolElementStructurePiece> line(GenerationContext context, Aqueduct line) {
        Rotation turn = Rotation.values()[Math.floorMod(line.out().get2DDataValue() - Direction.EAST.get2DDataValue(), 4)];
        return line.parts().stream().map(part -> {
            var element = StructurePoolElement.single(VerdantDeep.id("city/" + part.template()).toString(), part.masonry() ? masonry : channel)
                    .apply(StructureTemplatePool.Projection.RIGID);
            return piece(context, element, line.at(part.start(), part.height(), -Aqueduct.HALF_WIDTH), turn);
        }).toList();
    }

    private static PoolElementStructurePiece piece(GenerationContext context, StructurePoolElement element, BlockPos corner, Rotation turn) {
        var templates = context.structureTemplateManager();
        return new PoolElementStructurePiece(templates, element, corner, element.getGroundLevelDelta(), turn,
                element.getBoundingBox(templates, corner, turn), LiquidSettings.IGNORE_WATERLOGGING);
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
