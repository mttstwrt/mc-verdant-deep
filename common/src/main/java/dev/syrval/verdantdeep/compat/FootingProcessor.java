package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * Carries the feet of a template down to the ground. A rigid piece keeps its height wherever the city puts it, and the floor
 * under it can fall away into a pool, a cave or a vanilla ancient city. Every {@code foot} block in the template's lowest layer
 * is a foot; the space under it is filled with {@code below} until something holds it. The blocks are as they are after the
 * processors listed before this one.
 */
public final class FootingProcessor extends StructureProcessor {
    public static final MapCodec<FootingProcessor> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BuiltInRegistries.BLOCK.byNameCodec().fieldOf("foot").forGetter(processor -> processor.foot),
            BlockState.CODEC.fieldOf("below").forGetter(processor -> processor.below)
    ).apply(i, FootingProcessor::new));
    public static final StructureProcessorType<FootingProcessor> TYPE = () -> CODEC;

    private final Block foot;
    private final BlockState below;

    private FootingProcessor(Block foot, BlockState below) {
        this.foot = foot;
        this.below = below;
    }

    @Override
    public List<StructureBlockInfo> finalizeProcessing(
            ServerLevelAccessor level,
            BlockPos offset,
            BlockPos pos,
            List<StructureBlockInfo> originals,
            List<StructureBlockInfo> processed,
            StructurePlaceSettings settings) {
        var filled = new ArrayList<>(processed);
        var box = settings.getBoundingBox();
        for (int i = 0; i < originals.size(); i++) {
            BlockPos foundation = processed.get(i).pos();
            // A piece is placed once for each chunk it reaches; the chunks beyond this one may not be read.
            if (originals.get(i).pos().getY() != 0
                    || !processed.get(i).state().is(foot)
                    || box != null && !box.isInside(foundation)) {
                continue;
            }
            for (BlockPos down = foundation.below();
                    down.getY() >= level.getMinBuildHeight() && !level.getBlockState(down).isFaceSturdy(level, down, Direction.UP);
                    down = down.below()) {
                filled.add(new StructureBlockInfo(down, below, null));
            }
        }
        return filled;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return TYPE;
    }
}
