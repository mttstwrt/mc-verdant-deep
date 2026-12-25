package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;

/** Keeps city templates, including their room air, from writing into standing disc stems. */
public final class KeepStemsProcessor /*? if <26.1 {*/ extends /*?} else {*/ /*implements *//*?}*/ StructureProcessor {
    public static final MapCodec<KeepStemsProcessor> CODEC = MapCodec.unit(new KeepStemsProcessor());
    //? if <26.1
    public static final StructureProcessorType<KeepStemsProcessor> TYPE = () -> CODEC;

    private KeepStemsProcessor() {}

    @Nullable
    @Override
    public StructureBlockInfo processBlock(
            LevelReader level,
            BlockPos offset,
            BlockPos pos,
            /*? if <26.1 {*/ StructureBlockInfo /*?} else {*/ /*BlockPos *//*?}*/ original,
            StructureBlockInfo current,
            StructurePlaceSettings settings) {
        BlockPos target = current.pos();
        // Template processors are also called on blocks outside this chunk's placement bounds.
        if (level instanceof WorldGenRegion worldgen
                && (settings.getBoundingBox() == null || settings.getBoundingBox().isInside(target))) {
            var random = worldgen.getLevel().getChunkSource().randomState();
            var footprint = ((RavineFootprintHolder) (Object) random).verdantDeep$footprint();
            if (footprint.standingStemAt(target.getX(), target.getY(), target.getZ())) {
                return null;
            }
        }
        return current;
    }

    @Override
    //? if <26.1 {
    protected StructureProcessorType<?> getType() {
        return TYPE;
    }
    //?} else {
    /*public MapCodec<KeepStemsProcessor> codec() {
        return CODEC;
    }
    *///?}
}
