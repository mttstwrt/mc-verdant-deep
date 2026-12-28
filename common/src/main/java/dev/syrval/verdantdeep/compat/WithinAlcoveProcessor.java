package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;

/** Cuts a wall ruin's template to the alcove it stands in, so that its masonry ends against the rock on every side. */
public final class WithinAlcoveProcessor extends StructureProcessor {
    public static final MapCodec<WithinAlcoveProcessor> CODEC = MapCodec.unit(new WithinAlcoveProcessor());
    public static final StructureProcessorType<WithinAlcoveProcessor> TYPE = () -> CODEC;

    private WithinAlcoveProcessor() {}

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
        // Outside generation, as with /place template, the whole template is placed.
        if (!(level instanceof WorldGenRegion worldgen)) {
            return current;
        }
        // The blocks outside this chunk's placement bounds are not placed now, whatever is said of them.
        if (settings.getBoundingBox() != null && !settings.getBoundingBox().isInside(target)) {
            return null;
        }
        var random = worldgen.getLevel().getChunkSource().randomState();
        var footprint = ((RavineFootprintHolder) (Object) random).verdantDeep$footprint();
        return footprint.holdsWallRuinAt(offset, target.getX(), target.getY(), target.getZ()) ? current : null;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return TYPE;
    }
}
