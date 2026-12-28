package dev.syrval.verdantdeep.compat;

import static dev.syrval.verdantdeep.ravine.HoleGas.Haze.COLUMN_HEIGHT;
import static dev.syrval.verdantdeep.ravine.HoleGas.Haze.STRIDE;

import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.verdantdeep.ravine.HoleGas;
import dev.syrval.volumetrics.api.field.PlacedField;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Four quadrants in each of two height bands. Build the expected wall off-thread alongside the disc layout. */
final class HazePlan {
    static final int REGIONS = 8;
    private static final int STEPS = 16;
    // Shares of the rock a quarter had when first seen, so uneven natural walls all start at full haze.
    private static final double MIN_COVER = 0.20;
    private static final double FULL_COVER = 0.60;
    // Below this share of the planned wall a quarter is naturally open, and too few columns to judge alone.
    private static final double OPEN = 0.05;
    // How much of the cone's reach towards a quarter goes with all its rock.
    private static final double RETREAT = 0.78;
    private static final int INTACT = 0x01010101 * STEPS;
    private final GasFog fog;
    private final PlacedField intact;
    private final int floor;
    private final double middle;
    private final double[] innerSquared;
    private final double[] outerSquared;
    final String key;
    final Long2ObjectOpenHashMap<int[]> expected = new Long2ObjectOpenHashMap<>();
    private final int[] full = new int[REGIONS];

    HazePlan(HoleGas.Haze haze) {
        fog = haze.fog();
        intact = HoleGasInputs.fieldOf(fog);
        floor = haze.floor();
        middle = (floor + haze.ceiling()) * 0.5;
        key = BlockPos.asLong((int) Math.floor(fog.x()), floor, (int) Math.floor(fog.z())) + "_" + haze.wallRadii().hashCode();
        innerSquared = new double[haze.wallRadii().size()];
        outerSquared = new double[innerSquared.length];
        double reach = 0;
        for (int i = 0; i < innerSquared.length; i++) {
            double wall = haze.wallRadii().get(i);
            // Look through the roughness, without relying on distant terrain beyond the cone.
            double outer = wall + 20;
            innerSquared[i] = wall * wall;
            outerSquared[i] = outer * outer;
            reach = Math.max(reach, outer);
        }
        // Cells span whole chunks. HoleGasRule brings a hole only those of its own cell, so rock expected in another
        // cell would never be read and would shelter the hole for good.
        int cellChunks = haze.cellSize() >> 4;
        int cellX = Math.floorDiv((int) Math.floor(fog.x()) >> 4, cellChunks) * cellChunks;
        int cellZ = Math.floorDiv((int) Math.floor(fog.z()) >> 4, cellChunks) * cellChunks;
        int lastX = Math.min(cellX + cellChunks - 1, (int) Math.floor(fog.x() + reach) >> 4);
        int lastZ = Math.min(cellZ + cellChunks - 1, (int) Math.floor(fog.z() + reach) >> 4);
        for (int x = Math.max(cellX, (int) Math.floor(fog.x() - reach) >> 4); x <= lastX; x++) {
            for (int z = Math.max(cellZ, (int) Math.floor(fog.z() - reach) >> 4); z <= lastZ; z++) {
                int[] wall = new int[REGIONS];
                if (sample(new ChunkPos(x, z), null, wall) > 0) {
                    expected.put(ChunkPos.asLong(x, z), wall);
                    for (int i = 0; i < REGIONS; i++) {
                        full[i] += wall[i];
                    }
                }
            }
        }
    }

    // Keep the field alive even if the last wall chunk unloads while part of the drawn cone is in view.
    boolean inView(ChunkPos pos) {
        double radius = Math.max(fog.bottomRadius(), fog.topRadius()) + 16;
        return Math.abs(pos.getMiddleBlockX() - fog.x()) <= radius && Math.abs(pos.getMiddleBlockZ() - fog.z()) <= radius;
    }

    interface Blocks {
        BlockState at(int x, int y, int z);
    }

    // A null reader estimates only the nominal wall in chunks never seen. Once observed, substantial
    // columns anywhere inside that reach count, including shelter rebuilt closer to the shaft.
    int sample(ChunkPos pos, Blocks blocks, int[] counts) {
        int sites = 0;
        for (int x = pos.getMinBlockX() + 2; x <= pos.getMaxBlockX(); x += STRIDE) {
            for (int z = pos.getMinBlockZ() + 2; z <= pos.getMaxBlockZ(); z += STRIDE) {
                double dx = x + 0.5 - fog.x();
                double dz = z + 0.5 - fog.z();
                double distance = dx * dx + dz * dz;
                int quadrant = (dx < 0 ? 0 : 1) + (dz < 0 ? 0 : 2);
                for (int i = 0; i < innerSquared.length; i++) {
                    if (distance > outerSquared[i]) {
                        continue;
                    }
                    sites++;
                    int y = floor + 1 + STRIDE * i;
                    if (blocks == null ? distance >= innerSquared[i] : column(blocks, x, y, z)) {
                        counts[quadrant + (y + COLUMN_HEIGHT / 2 < middle ? 0 : 4)]++;
                    }
                }
            }
        }
        return sites;
    }

    // Require rock at several heights so a roof or most disc platforms cannot sustain a quadrant.
    private static boolean column(Blocks blocks, int x, int y, int z) {
        for (int dy = 0; dy <= COLUMN_HEIGHT; dy += 3) {
            if (!blocks.at(x, y + dy, z).canOcclude()) {
                return false;
            }
        }
        return true;
    }

    // Pack the eight quantised densities so a tunnel generally needs no field update or packet.
    long densities(int[] counts, int[] natural, float shelter) {
        double whole = share(IntStream.of(counts).sum(), IntStream.of(natural).sum());
        long result = 0;
        for (int i = 0; i < REGIONS; i++) {
            double share = shelter * (natural[i] <= OPEN * full[i] ? whole : share(counts[i], natural[i]));
            int steps = (int) Math.round(STEPS * Math.clamp((share - MIN_COVER) / (FULL_COVER - MIN_COVER), 0, 1));
            result |= (long) steps << (i * 8);
        }
        return result;
    }

    private static double share(int count, int natural) {
        return count / (double) Math.max(1, natural);
    }

    // The pinned renderer crashes on general field programs. Use its fused fog path throughout.
    // Even, equal bands share one field. Otherwise overlap by one edge, so the two smooth fades sum to one.
    @Nullable PlacedField field(long densities, boolean upper) {
        int low = (int) densities;
        int high = (int) (densities >>> 32);
        int band = upper ? high : low;
        // Uneven bands cannot share: one tall field could only move by its narrow top's radius.
        boolean single = low == high && band == (band & 255) * 0x01010101;
        if (band == 0 || (single && upper)) {
            return null;
        }
        if (single && band == INTACT) {
            return intact;
        }
        double start = upper ? Math.max(fog.y(), middle - fog.edge() / 2) : fog.y();
        double end = fog.y() + fog.height();
        if (!single && !upper) {
            end = Math.min(end, middle + fog.edge() / 2);
        }

        // Each quarter limits how far the haze reaches towards it by its own rock alone, so digging
        // elsewhere never brings haze back to an open side. Fit a circle to the four limits and the cone.
        double nw = reach(band);
        double ne = reach(band >>> 8);
        double sw = reach(band >>> 16);
        double se = reach(band >>> 24);
        double southEast = (se - nw) * 0.5;
        double southWest = (sw - ne) * 0.5;
        double width = Math.min(Math.min(nw + se, ne + sw) * 0.5, 1 - Math.hypot(southEast, southWest));
        double bottom = radiusAt(start);
        double top = radiusAt(end);
        double shift = Math.min(bottom, top) * Math.sqrt(0.5);
        double weight = Math.max(Math.max(band & 255, band >>> 8 & 255), Math.max(band >>> 16 & 255, band >>> 24)) / (double) STEPS;
        return HoleGasInputs.fieldOf(new GasFog(fog.medium(), fog.x() + (southEast - southWest) * shift, start, fog.z() + (southEast + southWest) * shift,
                (float) (bottom * width), (float) (top * width), (float) (end - start),
                (float) (densityAt(start) * weight), (float) (densityAt(end) * weight), fog.edge(), false));
    }

    // Of the cone's radius, along the diagonal through the quarter in the low byte.
    private static double reach(int quarter) {
        return 1 - RETREAT * (1 - (quarter & 255) / (double) STEPS);
    }

    private double radiusAt(double y) {
        return fog.bottomRadius() + (fog.topRadius() - fog.bottomRadius()) * ((y - fog.y()) / fog.height());
    }

    private double densityAt(double y) {
        double fraction = (y - fog.y()) / fog.height();
        double bottom = fog.bottomDensity();
        double top = fog.topDensity();
        return bottom > 0 && top > 0 ? bottom * Math.pow(top / bottom, fraction) : bottom + (top - bottom) * fraction;
    }
}
