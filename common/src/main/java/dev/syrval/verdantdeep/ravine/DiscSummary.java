package dev.syrval.verdantdeep.ravine;

import java.util.Optional;

/**
 * One disc of a hole as an audit sees it (see {@code AbyssAuditCommand}): its place in the hole's layout, the middle of its
 * platform's top, its radius, its theme's label (see {@link ChasmStats}) and what holds it up.
 */
public record DiscSummary(
        double holeX, double holeZ, int index, double x, double z, double floor, double radius,
        String theme, String support, Optional<Stem> stem) {

    /** Whether this is the same disc of the same hole as {@code other}. */
    public boolean isSameDisc(DiscSummary other) {
        return index == other.index && holeX == other.holeX && holeZ == other.holeZ;
    }

    /** The core's planned bounds, before it meets terrain below the nominal hole floor. */
    public record Stem(double radius, int bottom, boolean toHoleFloor, double bowl, double platformThickness) {}
}
