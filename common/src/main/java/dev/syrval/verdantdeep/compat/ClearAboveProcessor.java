package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;

/**
 * Leaves out the blocks of a template that would stand up to {@code height} blocks over one of {@code blocks} already in the
 * world. Players walk down the hole's roots, so a tall piece a root runs through must leave the way along its top open. It
 * applies from the template's layer {@code from} up: the columns below that stand on the root instead of hanging over it.
 */
public final class ClearAboveProcessor extends StructureProcessor {
    public static final MapCodec<ClearAboveProcessor> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            TagKey.hashedCodec(Registries.BLOCK).fieldOf("blocks").forGetter(processor -> processor.blocks),
            Codec.intRange(1, 16).fieldOf("height").forGetter(processor -> processor.height),
            Codec.intRange(0, 256).fieldOf("from").forGetter(processor -> processor.from)
    ).apply(i, ClearAboveProcessor::new));
    public static final StructureProcessorType<ClearAboveProcessor> TYPE = () -> CODEC;

    private final TagKey<Block> blocks;
    private final int height;
    private final int from;

    private ClearAboveProcessor(TagKey<Block> blocks, int height, int from) {
        this.blocks = blocks;
        this.height = height;
        this.from = from;
    }

    @Nullable
    @Override
    public StructureBlockInfo processBlock(
            LevelReader level,
            BlockPos offset,
            BlockPos pos,
            StructureBlockInfo original,
            StructureBlockInfo current,
            StructurePlaceSettings settings) {
        BlockPos target = current.pos();
        // Processors also run on the blocks beyond this chunk's placement bounds, which are left to the chunk they are in.
        if (original.pos().getY() < from || settings.getBoundingBox() != null && !settings.getBoundingBox().isInside(target)) {
            return current;
        }
        var under = target.mutable();
        for (int down = 1; down <= height; down++) {
            if (level.getBlockState(under.setY(target.getY() - down)).is(blocks)) {
                return null;
            }
        }
        return current;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return TYPE;
    }
}
