package dev.syrval.verdantdeep.ravine;

/** A column through a standing stem's core, from its support to the underside of its platform, both ends inclusive. */
@FunctionalInterface
public interface StemColumnSink {
    void accept(int x, int z, int bottom, int top, boolean toHoleFloor);
}
