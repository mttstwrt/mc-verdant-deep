package dev.syrval.verdantdeep.ravine;

/** Asks the level what lies over the block a growth would start in, as decoration has left it so far (see {@link DiscGrowth}). */
@FunctionalInterface
public interface DiscSkyTest {
    DiscSkyTest OPEN_EVERYWHERE = (x, y, z) -> Sky.OPEN;

    Sky at(int x, int y, int z);

    enum Sky {
        /** Nothing but leaves stands over the block. */
        OPEN,
        /** The block is open, but something else stands over it: an overhang. */
        COVERED,
        /** The block itself is filled, as a shelf's back is where the bowl's terrain runs over it. */
        BURIED
    }
}
