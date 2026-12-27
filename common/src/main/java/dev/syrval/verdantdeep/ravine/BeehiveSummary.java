package dev.syrval.verdantdeep.ravine;

/**
 * One wild beehive of a hole as an audit sees it (see {@code AbyssAuditCommand}): the disc it stands on, by its place in the
 * hole's layout, that disc's theme (see {@link ChasmStats}) and the site itself.
 */
public record BeehiveSummary(double holeX, double holeZ, int disc, String theme, RuinSite site) {}
