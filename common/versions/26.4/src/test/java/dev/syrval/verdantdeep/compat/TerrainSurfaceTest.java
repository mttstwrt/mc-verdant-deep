package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.syrval.verdantdeep.ravine.SurfaceProbe;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.junit.jupiter.api.Test;

/** The ground read from a level's density. */
class TerrainSurfaceTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // The overworld's: from -64 up 384 blocks, in noise cells 8 high.
    private static final NoiseSettings NOISE = NoiseSettings.create(-64, 384);

    /** Rock from the bottom up to a height, less a cave. */
    private record Terrain(int surface, int caveFloor, int caveRoof, AtomicInteger sampled) implements DensitySampler {
        Terrain(int surface) {
            this(surface, 0, 0, new AtomicInteger());
        }

        @Override
        public float sampleValue(SamplerContext context, int x, int y, int z) {
            sampled.incrementAndGet();
            return y <= surface && !(y > caveFloor && y < caveRoof) ? 0.4F : -0.2F;
        }

        @Override
        public void sampleVolume(SamplerContext context, DensityBuffer output, DensityVolume volume) {
            DensitySampler.sampleVolumeNaive(context, output, volume, this);
        }
    }

    @Test
    void theGroundIsTheHighestRockOfTheColumn() {
        for (int surface = 60; surface <= 90; surface++) {
            assertEquals(surface, TerrainSurface.of(NOISE, new Terrain(surface)).heightAt(5, -7, 400), "ground at " + surface);
        }
        assertEquals(319, TerrainSurface.of(NOISE, new Terrain(1000)).heightAt(0, 0, 400), "rock to the top of the level");
        assertEquals(-65, TerrainSurface.of(NOISE, new Terrain(-1000)).heightAt(0, 0, 400), "no rock at all is under the bottom");
    }

    @Test
    void groundAboveWhatWasAskedIsNotMeasured() {
        Terrain mountain = new Terrain(200);
        assertEquals(150, TerrainSurface.of(NOISE, mountain).heightAt(0, 0, 150));
        assertTrue(mountain.sampled().get() <= 150 + 64 + 1, "nothing over what was asked is sampled");
        assertEquals(71, TerrainSurface.of(NOISE, new Terrain(71)).heightAt(0, 0, 71));
        assertEquals(70, TerrainSurface.of(NOISE, new Terrain(71)).heightAt(0, 0, 70));
    }

    @Test
    void aCaveUnderTheGroundDoesNotCountAsTheGround() {
        SurfaceProbe caved = TerrainSurface.of(NOISE, new Terrain(80, 40, 60, new AtomicInteger()));
        assertEquals(80, caved.heightAt(0, 0, 400));
        assertEquals(40, caved.heightAt(0, 0, 55), "asked from inside the cave, the ground is the cave's floor");
    }
}
