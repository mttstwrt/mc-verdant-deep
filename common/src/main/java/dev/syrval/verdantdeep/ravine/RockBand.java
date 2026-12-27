package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A seam in the outer wall, measured down from the join with the entrance bowl to the hole floor. */
public record RockBand(float depth, int halfHeight, BlockState stone) {
    private static final int HEIGHT_HASH = 2_600_000;
    // The furthest column from a chunk's centre is 7.5 blocks away on each axis.
    private static final double CHUNK_RADIUS = Math.hypot(7.5, 7.5);

    static final Codec<RockBand> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1).fieldOf("depth").forGetter(RockBand::depth),
            Codec.intRange(0, 16).fieldOf("half_height").forGetter(RockBand::halfHeight),
            BlockState.CODEC.validate(RockBand::solidStone).fieldOf("stone").forGetter(RockBand::stone)
    ).apply(i, RockBand::new));

    private static DataResult<BlockState> solidStone(BlockState state) {
        return state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) && state.getFluidState().isEmpty()
                && !state.hasBlockEntity() && !(state.getBlock() instanceof FallingBlock)
                ? DataResult.success(state) : DataResult.error(() -> "rock_bands need stable solid blocks");
    }

    @FunctionalInterface
    public interface Sink {
        void accept(int x, int y, int z, BlockState stone);
    }

    void forEach(RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell, CellDiscs discs,
                 int minX, int minZ, Sink sink) {
        double rim = ConeShape.entranceFloor(cone, bounds, cell);
        int middle = (int) Math.round(rim - depth * (rim - bounds.floorY()));
        int bottom = Math.max(bounds.floorY() + 1, middle - halfHeight - 1);
        int top = Math.min((int) Math.ceil(rim) - 1, middle + halfHeight + 1);
        double movement = settings.wallNoise().maxDisplacement() + discs.walls().reach();
        // Reject whole chunks outside the possible wall before sampling the noise and shapes.
        double centre = cell.distanceToCentre(minX + 7.5, minZ + 7.5);
        for (int y = bottom; y <= top; y++) {
            double even = ConeShape.evenWallRadius(settings, cone, bounds, y);
            if (Math.abs(centre - even) > CHUNK_RADIUS + movement + WallShapes.LINING) {
                continue;
            }
            for (int x = minX; x < minX + 16; x++) {
                for (int z = minZ; z < minZ + 16; z++) {
                    double radial = cell.distanceToCentre(x, z);
                    if (Math.abs(radial - even) > movement + WallShapes.LINING) {
                        continue;
                    }
                    double turn = ConeShape.turnOf(cell, x, z);
                    double wall = even + settings.wallNoise().offset(cell.hash(), ConeShape.around(cone), turn, y)
                            + discs.walls().offset(turn, y);
                    if (radial < wall || radial >= wall + WallShapes.LINING || radial <= ConeShape.clearAt(cone, bounds, y)) {
                        continue;
                    }
                    // Stop at a disc's dome, even where it cuts into the wall.
                    if (Math.abs(y - heightAt(cell, middle, x, z)) <= halfHeight
                            && Discs.domeDistance(discs.layout(), x, y, z) > 0
                            && Discs.rockDistance(discs.layout(), settings.discs(), x, y, z) > 1
                            && !discs.falls().isNear(x, y, z)) {
                        sink.accept(x, y, z, stone);
                    }
                }
            }
        }
    }

    // Ease the band up or down by one block over long stretches so it stays readable from across the hole.
    private static int heightAt(RavineCell cell, int middle, int x, int z) {
        double shift = RavineCells.smoothAt(cell.hash(), HEIGHT_HASH + middle, x / 22.0, z / 22.0);
        return middle + (int) (3 * shift) - 1;
    }
}
