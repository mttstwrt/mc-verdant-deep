package dev.syrval.verdantdeep.ravine;

import java.util.List;
import net.minecraft.core.BlockPos;

/** A reserved walk. Route points are adjacent supporting blocks, including both landings. */
public record DiscLink(double holeX, double holeZ, Kind kind, int from, int to, List<BlockPos> route, int footing, int headroom) {
    public enum Kind { LINK_ROOT, ROCK_BRIDGE, WALL_LEDGE }

    public DiscLink {
        route = List.copyOf(route);
    }
}
