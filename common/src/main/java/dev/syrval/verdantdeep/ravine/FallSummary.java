package dev.syrval.verdantdeep.ravine;

import java.util.OptionalInt;

/**
 * One fall of a hole as an audit sees it (see {@code AbyssAuditCommand}): its place in the hole's list of falls, the disc it
 * leaves and the one whose plunge pool it lands in, by their places in the hole's layout, the layer each of the two is in (see
 * {@code DiscLayout#layerOf}) and whether the first is a surface disc, how many falls came before it in its
 * cascade, the column its drop comes down, the height of the lip's water and of the ground it lands on, which the
 * pool is let into, how wide the lip is, and the fall
 * led on from that pool, if there is one.
 */
public record FallSummary(
        double holeX, double holeZ, int index, int from, int onto, int fromLayer, int ontoLayer, boolean fromSurface, int step,
        int x, int z, int lip, int landing, int width, OptionalInt next) {}
