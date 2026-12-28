package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.RavineCarve;
import dev.syrval.verdantdeep.ravine.RavineCell;
import dev.syrval.verdantdeep.ravine.RavineCells;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;

/**
 * One pool and four independent starts. A chunk looks only eight chunks away for starts. Starting each line
 * four chunks out puts both the pool and the far side of the wall within reach, even across a chunk boundary.
 */
public final class RavineCityStructure extends Structure {
    static final int ARM_CHUNKS = 4;
    static final int POOL_RADIUS = 14;
    static final int HALF_WIDTH = 4;
    static final int FALL = 115;
    static final int SPRING = 32;

    // Relative to the paving. A falling stream runs seven blocks horizontally before it needs another drop.
    static int bed(int distance) {
        return 26 - Math.max(0, FALL - distance) / 7;
    }

    // Distance from the centre to the first course of each template, measured along local +X.
    enum Section {
        SPOUT(10), INNER(35), CROSSING(67), INTAKE(99);

        final int start;

        Section(int start) {
            this.start = start;
        }

        String template(boolean wet) {
            return "aqueduct/" + name().toLowerCase(java.util.Locale.ROOT) + (wet ? "_wet" : "_dry");
        }
    }

    public static final MapCodec<RavineCityStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            DensityFunction.CODEC.fieldOf("ravine").forGetter(s -> s.ravine),
            StructureTemplatePool.CODEC.fieldOf("start_pool").forGetter(s -> s.startPool),
            StructureProcessorType.LIST_CODEC.fieldOf("aqueduct_processors").forGetter(s -> s.processors)
    ).apply(i, RavineCityStructure::new));
    public static final StructureType<RavineCityStructure> TYPE = () -> CODEC;

    private final Holder<DensityFunction> ravine;
    private final Holder<StructureTemplatePool> startPool;
    private final Holder<StructureProcessorList> processors;

    private RavineCityStructure(StructureSettings settings, Holder<DensityFunction> ravine,
            Holder<StructureTemplatePool> startPool, Holder<StructureProcessorList> processors) {
        super(settings);
        this.ravine = ravine;
        this.startPool = startPool;
        this.processors = processors;
    }

    static ChunkPos centre(RavineCell cell) {
        return new ChunkPos(BlockPos.containing(cell.centreX(), 0, cell.centreZ()));
    }

    static ChunkPos arm(ChunkPos centre, Direction direction) {
        return new ChunkPos(centre.x + ARM_CHUNKS * direction.getStepX(), centre.z + ARM_CHUNKS * direction.getStepZ());
    }

    @Override
    public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        var settings = RavineCarve.settingsOf(ravine.value());
        var chunk = context.chunkPos();
        var cell = RavineCells.containing(context.seed(), settings, chunk.getMinBlockX(), chunk.getMinBlockZ());
        if (cell.isEmpty()) {
            return Optional.empty();
        }
        var hole = cell.get();
        var footprint = ((RavineFootprintHolder) (Object) context.randomState()).verdantDeep$footprint();
        var bounds = settings.resolveBounds(new WorldGenerationContext(context.chunkGenerator(), context.heightAccessor()));
        if (bounds.isEmpty()) {
            return Optional.empty();
        }
        var paving = BlockPos.containing(hole.centreX(), bounds.get().floorY() - 1, hole.centreZ());
        if (!footprint.contains(paving.getX(), paving.getZ())) {
            return Optional.empty();
        }
        ChunkPos centre = centre(hole);
        if (chunk.equals(centre)) {
            var pool = startPool.value().getRandomTemplate(context.random());
            var corner = paving.offset(-POOL_RADIUS, -4, -POOL_RADIUS);
            return Optional.of(new GenerationStub(paving, builder -> builder.addPiece(piece(context, pool, corner, Rotation.NONE))));
        }
        for (Rotation turn : Rotation.values()) {
            Direction out = turn.rotate(Direction.EAST);
            if (chunk.equals(arm(centre, out))) {
                return Optional.of(line(context, hole, route(footprint, paving, out), turn, out));
            }
        }
        return Optional.empty();
    }

    // The lip must still be over the basin. Move the whole line together, including the wall intake.
    private static BlockPos route(RavineFootprint footprint, BlockPos paving, Direction out) {
        for (int offset = 0; offset <= 10; offset++) {
            int shift = (offset + 1) / 2 * (offset % 2 == 0 ? 1 : -1);
            BlockPos origin = paving.relative(out.getClockWise(), shift);
            if (clear(footprint, origin, out)) {
                return origin;
            }
        }
        return paving;
    }

    private static boolean clear(RavineFootprint footprint, BlockPos origin, Direction out) {
        Direction across = out.getClockWise();
        for (int d = FALL + 1; d >= Section.SPOUT.start; d--) {
            int bottom = origin.getY() + bed(d);
            int top = d >= FALL ? origin.getY() + SPRING : bottom + 2;
            for (int side = -2; side <= 2; side++) {
                int x = origin.getX() + d * out.getStepX() + side * across.getStepX();
                int z = origin.getZ() + d * out.getStepZ() + side * across.getStepZ();
                for (int y = top; y >= bottom; y--) {
                    if (footprint.standingStemAt(x, y, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private GenerationStub line(GenerationContext context, RavineCell hole, BlockPos paving, Rotation turn, Direction out) {
        // The low two bits choose one breach. Another bit sometimes takes out the opposite line too.
        int side = (turn.ordinal() - (int) hole.hash()) & 3;
        boolean wet = side != 0 && (side != 2 || (hole.hash() & 8) != 0);
        return new GenerationStub(paving.relative(out, ARM_CHUNKS * 16), builder -> {
            for (Section section : Section.values()) {
                var name = VerdantDeep.id("city/" + section.template(wet));
                var element = StructurePoolElement.single(name.toString(), processors).apply(StructureTemplatePool.Projection.RIGID);
                var corner = paving.relative(out, section.start).relative(out.getCounterClockWise(), HALF_WIDTH);
                builder.addPiece(piece(context, element, corner, turn));
            }
        });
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
