package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.SurfaceProbe;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * The ground a level's terrain makes before any ravine is carved into it, read from the level's own final density: a block is
 * rock where that is above 0, as in the noise fill. A column is sampled whole, as the noise fill samples a chunk, so it is
 * blended between noise cells in the same way and the ground it gives is the fill's to the block.
 *
 * <p>This is for the few columns that decide where a hole's top is and how high its domes may be: the noise fill shares its
 * work between a chunk's columns, and a column by itself pays for all of it.
 */
final class TerrainSurface implements SurfaceProbe {
    private final DensitySampler density;
    private final int bottom;
    private final int top;

    private TerrainSurface(DensitySampler density, int bottom, int top) {
        this.density = density;
        this.bottom = bottom;
        this.top = top;
    }

    /** The ground of a level with these settings, as {@code uncarved}, wired from the settings alone, makes it. */
    static SurfaceProbe of(NoiseGeneratorSettings settings, RandomState uncarved) {
        return of(settings.noiseSettings(), uncarved.getSampler(settings.noiseRouter().finalDensity()));
    }

    static SurfaceProbe of(NoiseSettings noise, DensitySampler density) {
        return new TerrainSurface(density, noise.minY(), noise.minY() + noise.height() - 1);
    }

    @Override
    public int heightAt(int blockX, int blockZ, int from) {
        int start = Math.min(from, top);
        if (start < bottom) {
            return bottom - 1;
        }
        var column = new DensityVolume(1, start - bottom + 1, 1, blockX, bottom, blockZ);
        // The functions name what they share, and only a context that caches keeps it from being worked out for each of them.
        SamplerContext context = SamplerContext.builder().enableCaches().build();
        try (var densities = density.bind(context).sampleVolume(column)) {
            for (int y = start; y >= bottom; y--) {
                if (densities.get(y - bottom) > 0) {
                    return y;
                }
            }
            return bottom - 1;
        } finally {
            context.clearCaches();
        }
    }
}
