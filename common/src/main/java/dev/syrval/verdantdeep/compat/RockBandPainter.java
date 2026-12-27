package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.RockBand;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Recolours the wall after decoration, when ore and other features can be told from the surrounding stone. */
final class RockBandPainter implements RockBand.Sink {
    private static final Direction[] SIDES = Direction.values();

    private final WorldGenLevel level;
    private final StructureManager structures;
    private final ChunkPos chunk;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
    private List<BoundingBox> pieces;

    RockBandPainter(WorldGenLevel level, StructureManager structures, ChunkPos chunk) {
        this.level = level;
        this.structures = structures;
        this.chunk = chunk;
    }

    @Override
    public void accept(int x, int y, int z, BlockState stone) {
        pos.set(x, y, z);
        BlockState current = level.getBlockState(pos);
        if (!current.is(BlockTags.BASE_STONE_OVERWORLD) || current.hasBlockEntity() || !current.getFluidState().isEmpty() || inStructure()) {
            return;
        }
        // WallBowls samples the six neighbours of each leak to choose the material for its bowl or plug.
        for (Direction side : SIDES) {
            if (!level.getFluidState(neighbour.setWithOffset(pos, side)).isEmpty()) {
                return;
            }
        }
        level.setBlock(pos, stone, Block.UPDATE_CLIENTS);
    }

    private boolean inStructure() {
        // Only chunks containing a band need the piece boxes. A single city start can span most of the hole.
        if (pieces == null) {
            pieces = new ArrayList<>();
            for (var start : structures.startsForStructure(chunk, structure -> true)) {
                for (var piece : start.getPieces()) {
                    BoundingBox box = piece.getBoundingBox();
                    if (box.intersects(chunk.getMinBlockX(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), chunk.getMaxBlockZ())) {
                        pieces.add(box);
                    }
                }
            }
        }
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).isInside(pos)) {
                return true;
            }
        }
        return false;
    }
}
