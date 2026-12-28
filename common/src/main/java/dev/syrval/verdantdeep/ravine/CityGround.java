package dev.syrval.verdantdeep.ravine;

/**
 * What a hole's city is laid out by. The falls and the large shapes in the wall are found round the city afterwards, so this
 * knows nothing of them, and a city may ask it while the rest of its hole is still being planned.
 */
public interface CityGround {
    /** Whether a block is in the open cavern, inside its wall as that is before it has its large shapes. */
    boolean isOpen(int x, int y, int z);

    /** Whether a block belongs to a standing stem. */
    boolean isStem(int x, int y, int z);

    /** Whether a block is in a disc or what holds it up, or less than {@code margin} blocks from its platform. */
    boolean isDisc(int x, int y, int z, int margin);
}
