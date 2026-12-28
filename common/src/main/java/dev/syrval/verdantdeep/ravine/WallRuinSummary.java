package dev.syrval.verdantdeep.ravine;

import java.util.List;

/**
 * One ruin in an alcove of a hole's wall as an audit sees it (see {@code AbyssAuditCommand}): the alcove by its index among the
 * wall's shapes, what the ruin is, its pieces, how many discs across the hole see it, and the nearest place it is seen from.
 */
public record WallRuinSummary(double holeX, double holeZ, int alcove, String kind, List<RuinSite> pieces, int seenFrom, int viewX, int viewY, int viewZ) {}
