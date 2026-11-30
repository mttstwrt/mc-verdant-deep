package dev.syrval.verdantdeep.ravine;

import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

/** A column of a standing stem's core at its foot on the floor of the hole, {@code foot} being the lowest block of the stem. */
@FunctionalInterface
public interface StemFootSink {
    void accept(int x, int z, int foot, BlockStateProvider block);
}
