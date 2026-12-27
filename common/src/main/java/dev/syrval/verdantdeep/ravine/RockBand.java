package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A seam in the wall of the cone and of the disc domes that cut into it, measured down from the join with the entrance bowl to
 * the hole floor.
 */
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
        if (bottom > top) {
            return;
        }
        double movement = settings.wallNoise().maxDisplacement() + discs.walls().reach();
        double[] even = new double[top - bottom + 1];
        double narrowest = Double.POSITIVE_INFINITY;
        double widest = 0;
        for (int y = bottom; y <= top; y++) {
            even[y - bottom] = ConeShape.evenWallRadius(settings, cone, bounds, y);
            narrowest = Math.min(narrowest, even[y - bottom]);
            widest = Math.max(widest, even[y - bottom]);
        }
        // Reject whole chunks inside the hole or past its last disc before sampling the noise and shapes.
        double furthest = Math.max(widest + movement, cone.outerRadius() + ConeDiscLayout.PLACING_SLACK) + WallShapes.LINING;
        double centre = cell.distanceToCentre(minX + 7.5, minZ + 7.5);
        if (centre < narrowest - movement - CHUNK_RADIUS || centre > furthest + CHUNK_RADIUS) {
            return;
        }
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                double radial = cell.distanceToCentre(x, z);
                if (radial < narrowest - movement || radial > furthest) {
                    continue;
                }
                double turn = ConeShape.turnOf(cell, x, z);
                int here = heightAt(cell, middle, x, z);
                for (int y = Math.max(bottom, here - halfHeight); y <= Math.min(top, here + halfHeight); y++) {
                    if (radial > ConeShape.clearAt(cone, bounds, y)
                            && isLining(settings, cone, cell, discs, turn, radial - even[y - bottom], movement, x, y, z)
                            && Discs.rockDistance(discs.layout(), settings.discs(), x, y, z) > 1
                            && !discs.falls().isNear(x, y, z)
                            && !discs.falls().isSpringRock(x, y, z)) {
                        sink.accept(x, y, z, stone);
                    }
                }
            }
        }
    }

    // Whether a block is among the first few behind the face. Where a disc's dome cuts into the wall, its side is the face.
    private static boolean isLining(RavineSettings settings, ConeSettings cone, RavineCell cell, CellDiscs discs, double turn,
                                    double beyondEven, double movement, int x, int y, int z) {
        if (beyondEven < -movement) {
            return false;
        }
        double behind = beyondEven;
        if (beyondEven < movement + WallShapes.LINING) {
            behind -= settings.wallNoise().offset(cell.hash(), ConeShape.around(cone), turn, y) + discs.walls().offset(turn, y);
            if (behind < 0) {
                return false;
            }
        }
        double dome = Discs.domeDistance(discs.layout(), x, y, z);
        if (dome < 0) {
            return false;
        }
        // A dome's roof flattens towards its top, so its rows step in by more than the lining is deep.
        return Math.min(behind, dome) < WallShapes.LINING || Discs.domeDistance(discs.layout(), x, y - 1, z) < 0;
    }

    // Ease the band up or down by one block over long stretches so it stays readable from across the hole.
    private static int heightAt(RavineCell cell, int middle, int x, int z) {
        double shift = RavineCells.smoothAt(cell.hash(), HEIGHT_HASH + middle, x / 22.0, z / 22.0);
        return middle + (int) (3 * shift) - 1;
    }
}
