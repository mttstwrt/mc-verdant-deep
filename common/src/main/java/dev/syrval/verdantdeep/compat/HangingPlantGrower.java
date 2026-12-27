package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.HangingPlantSettings;
import dev.syrval.verdantdeep.ravine.HangingPlants;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Hangs plants from the wall of a hole below its rim (see {@link HangingPlantSettings}), after everything else in the chunk has
 * its place. A column's plant goes to the first open block down from the rim where the wall or the underside of a surface shelf
 * holds it, and again to the first under any rock further down. The hole's other discs, roots, trees and buildings carry none.
 * A plant is cut short to stay clear of whatever is below it, and left out where water or lava would reach it.
 *
 * <p>Other features hang vines and glow berries from the same rock, by the biome of the caves behind it or of a disc nearby.
 * Under cold or dry ground those that hang into the hole are taken down, except in the domes of discs.
 */
final class HangingPlantGrower implements HangingPlants.Sink {
    // From below, the only way a plant can hang is off the rock over it or beside it.
    private static final List<Direction> HOLDS = List.of(Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);
    // Lava sets fire to plants up to this far off.
    private static final int FIRE_CLEARANCE = 3;
    // As far as a vine tip grows on its own, so that glow berries stay as long as they were made.
    private static final int FULL_GROWN = GrowingPlantHeadBlock.MAX_AGE;
    private static final float BERRY_CHANCE = 0.25F;
    private static final float LICHEN_CHANCE = 0.7F;

    private final WorldGenLevel level;
    private final RavineFootprint footprint;
    private final ChunkPos chunk;
    private final RandomSource draws;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
    // Unknown until the first plant asks: most chunks hang none.
    private Boolean lava;

    private HangingPlantGrower(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunk, RandomSource draws) {
        this.level = level;
        this.footprint = footprint;
        this.chunk = chunk;
        this.draws = draws;
    }

    static void grow(WorldGenLevel level, RavineFootprint footprint, ChunkPos chunkPos, RandomSource draws) {
        var grower = new HangingPlantGrower(level, footprint, chunkPos, draws);
        // Features reach into a chunk's neighbours, so whichever chunk hangs a vine in the cold also takes it down again.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                footprint.forEachHarshRimColumn((chunkPos.x + dx) << 4, (chunkPos.z + dz) << 4, grower::clearTender);
            }
        }
        footprint.forEachHangingPlant(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), grower);
    }

    private void clearTender(int x, int z, int top, int bottom) {
        for (int y = top; y >= bottom; y--) {
            if (!isTender(level.getBlockState(pos.set(x, y, z)))) {
                continue;
            }
            int first = y;
            // One that hangs from a shelf's rock above the rim comes down past it all the same.
            while (y == top && isTender(level.getBlockState(pos.set(x, first + 1, z)))) {
                first++;
            }
            int last = y;
            boolean inHole = footprint.isOpen(x, y, z);
            while (isTender(level.getBlockState(pos.set(x, last - 1, z)))) {
                last--;
                inHole |= last >= bottom && footprint.isOpen(x, last, z);
            }
            // A cave behind the wall keeps what hangs in it, whatever the ground over it is like.
            if (inHole && !footprint.isInDome(x, first, z) && hangsFromRim(level.getBlockState(pos.set(x, first, z)), x, first, z)) {
                // All that hangs from it goes with it, however far down that is.
                for (int down = first; down >= last; down--) {
                    level.setBlock(pos.set(x, down, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            y = last;
        }
    }

    private static boolean isTender(BlockState state) {
        return state.is(Blocks.VINE) || state.is(BlockTags.CAVE_VINES);
    }

    // A tree's vines are the tree's own, and may stay.
    private boolean hangsFromRim(BlockState plant, int x, int y, int z) {
        for (Direction side : HOLDS) {
            boolean holds = plant.is(Blocks.VINE) ? plant.getValue(VineBlock.getPropertyForFace(side)) : side == Direction.UP;
            if (holds && isRock(x, y, z, side)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void accept(int x, int z, int top, int bottom, int headroom, HangingPlantSettings.Kind kind, int length) {
        for (int y = top; y >= bottom; y--) {
            if (!level.getBlockState(pos.set(x, y, z)).isAir()) {
                continue;
            }
            if (isWet(x, y, z)) {
                // What runs out here falls down the rest of the column.
                return;
            }
            if (!isHeld(kind, x, y, z) || !footprint.isOpen(x, y, z)) {
                continue;
            }
            int room = roomBelow(x, y, z, Math.min(length, y - bottom + 1), headroom, top, bottom);
            if (room > 0) {
                hang(kind, x, y, z, room);
                y -= room;
                // Nothing further down this air, or the plants of one column would run on into each other.
                while (y >= bottom && level.getBlockState(pos.set(x, y, z)).isAir()) {
                    y--;
                }
            }
        }
    }

    // Vines need rock beside them, lichen any face of it, and the others rock over them.
    private boolean isHeld(HangingPlantSettings.Kind kind, int x, int y, int z) {
        return switch (kind) {
            case VINE -> HOLDS.stream().anyMatch(side -> side != Direction.UP && isRock(x, y, z, side));
            case LICHEN -> HOLDS.stream().anyMatch(side -> isRock(x, y, z, side));
            case GLOW_BERRIES, HANGING_ROOTS -> isRock(x, y, z, Direction.UP);
        };
    }

    private boolean isRock(int x, int y, int z, Direction side) {
        beside.set(x, y, z).move(side);
        // A neighbour's furthest columns touch chunks that are not there to be read yet.
        if (!WallBowlSupport.inRegion(level, chunk, beside)) {
            return false;
        }
        BlockState there = level.getBlockState(beside);
        return !there.isAir() && !(there.getBlock() instanceof FallingBlock) && there.isFaceSturdy(level, beside, side.getOpposite())
                && footprint.holdsPlantsAt(beside.getX(), beside.getY(), beside.getZ());
    }

    /** How many blocks a plant from {@code y} down may hang, up to {@code most}, and still leave the headroom under it. */
    private int roomBelow(int x, int y, int z, int most, int headroom, int top, int bottom) {
        int air = 0;
        while (air < most + headroom && level.getBlockState(pos.set(x, y - air, z)).isAir()) {
            air++;
        }
        int room = Math.min(most, air - headroom);
        for (int down = 0; down < room; down++) {
            if (isWet(x, y - down, z) || isNearLava(x, y - down, z, top, bottom)) {
                return down;
            }
        }
        return room;
    }

    private boolean isWet(int x, int y, int z) {
        for (Direction side : HOLDS) {
            if (!level.getFluidState(beside.set(x, y, z).move(side)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private boolean isNearLava(int x, int y, int z, int top, int bottom) {
        if (lava == null) {
            lava = holdsLava(top + FIRE_CLEARANCE, bottom - FIRE_CLEARANCE);
        }
        if (!lava) {
            return false;
        }
        for (BlockPos near : BlockPos.betweenClosed(x - FIRE_CLEARANCE, y - FIRE_CLEARANCE, z - FIRE_CLEARANCE,
                x + FIRE_CLEARANCE, y + FIRE_CLEARANCE, z + FIRE_CLEARANCE)) {
            if (level.getFluidState(near).is(FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }

    // Told from the palettes of the few sections round here, which spares nearly every plant the search above.
    private boolean holdsLava(int top, int bottom) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkAccess near = level.getChunk(chunk.x + dx, chunk.z + dz);
                for (int section = SectionPos.blockToSectionCoord(bottom); section <= SectionPos.blockToSectionCoord(top); section++) {
                    int index = near.getSectionIndexFromSectionY(section);
                    if (index >= 0 && index < near.getSectionsCount()
                            && near.getSection(index).maybeHas(state -> state.getFluidState().is(FluidTags.LAVA))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void hang(HangingPlantSettings.Kind kind, int x, int y, int z, int length) {
        switch (kind) {
            case VINE -> {
                BlockState vine = Blocks.VINE.defaultBlockState();
                for (Direction side : HOLDS) {
                    if (side != Direction.UP && isRock(x, y, z, side)) {
                        vine = vine.setValue(VineBlock.getPropertyForFace(side), true);
                    }
                }
                // Each vine under the first is held by the one over it, and so has the same sides.
                for (int down = 0; down < length; down++) {
                    place(x, y - down, z, vine);
                }
            }
            case GLOW_BERRIES -> {
                for (int down = 0; down < length; down++) {
                    BlockState vine = down < length - 1 ? Blocks.CAVE_VINES_PLANT.defaultBlockState()
                            : Blocks.CAVE_VINES.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, FULL_GROWN);
                    place(x, y - down, z, vine.setValue(CaveVines.BERRIES, draws.nextFloat() < BERRY_CHANCE));
                }
            }
            case HANGING_ROOTS -> place(x, y, z, Blocks.HANGING_ROOTS.defaultBlockState());
            case LICHEN -> {
                for (int down = 0; down < length; down++) {
                    BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState();
                    boolean held = false;
                    for (Direction side : HOLDS) {
                        if (isRock(x, y - down, z, side)) {
                            lichen = lichen.setValue(MultifaceBlock.getFaceProperty(side), true);
                            held = true;
                        }
                    }
                    if (held && (down == 0 || draws.nextFloat() < LICHEN_CHANCE)) {
                        place(x, y - down, z, lichen);
                    }
                }
            }
        }
    }

    private void place(int x, int y, int z, BlockState plant) {
        level.setBlock(pos.set(x, y, z), plant, Block.UPDATE_CLIENTS);
        // A neighbour that decorates later may still take the rock a plant hangs from. The game looks at these again when the
        // chunk comes alive, and drops the ones that nothing holds.
        level.getChunk(pos).markPosForPostprocessing(pos);
    }
}
