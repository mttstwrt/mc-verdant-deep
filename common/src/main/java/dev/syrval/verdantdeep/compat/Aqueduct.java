package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.compat.CityStructure.Site;
import dev.syrval.verdantdeep.ravine.CityGround;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * One of the city's four main lines, from the pool to the cavern's wall. {@code origin} is where its middle would cross the
 * middle of the pool. A line that carries water has a {@code fall}.
 *
 * <p>Distances run outwards from the origin, and heights are over the paving.
 */
record Aqueduct(BlockPos origin, Direction out, Optional<Fall> fall) {
    static final int HALF_WIDTH = 4;
    /** Where the accepted channel ends. The bed drops a block every {@link #RUN} blocks from here to the pool. */
    static final int HEAD = 115;
    /** A stream runs this far on the level before it needs another drop. */
    static final int RUN = 7;
    /** The first course over the pool. */
    static final int LIP = 10;
    /** The least and greatest drop of the water from the wall to the channel. */
    static final int LEAST_DROP = 10;
    static final int GREATEST_DROP = 15;
    /** The falls land where the bed steps down, so the runs below them stay whole. */
    static final int[] LANDINGS = {94, 101, 108, 115, 122};

    // The rock closes round the spout this many blocks behind the water, at best and at worst.
    private static final int BEST_GAP = 2;
    private static final int WORST_GAP = 8;
    private static final int FURTHEST_ASIDE = 5;
    private static final int SPOUT_HALF_WIDTH = 2;

    /** Water that leaves the wall {@code drop} blocks over the channel and lands in it {@code landing} blocks from the pool's middle. */
    record Fall(int landing, int drop) {}

    static int bed(int distance) {
        return 26 - Math.floorDiv(HEAD - distance, RUN);
    }

    /** The masonry in four lengths, by the first course of each. */
    enum Section {
        SPOUT(LIP), INNER(35), CROSSING(67), INTAKE(99);

        final int start;

        Section(int start) {
            this.start = start;
        }

        String template(boolean wet) {
            return "aqueduct/" + name().toLowerCase(Locale.ROOT) + (wet ? "_wet" : "_dry");
        }
    }

    /** The trough and its water, a layer of its own because no root may interrupt it. The last length ends under the fall. */
    enum Channel {
        SPOUT(LIP), INNER(35), CROSSING(67);

        /** The first course of the length that ends under the fall. */
        static final int LAST = LANDINGS[0] - RUN + 1;

        final int start;

        Channel(int start) {
            this.start = start;
        }

        String template() {
            return "aqueduct/channel/" + name().toLowerCase(Locale.ROOT);
        }

        static String last(int landing) {
            return "aqueduct/channel/landing_" + landing;
        }
    }

    static String fallTemplate(int drop) {
        return "aqueduct/fall_" + drop;
    }

    /**
     * The line on one side of a city. It moves aside as a whole for a stem, no further than its lip still reaches over the
     * pool.
     */
    static Aqueduct on(Site site, Direction out) {
        // The low two bits of the hash choose the side that is broken. Another bit sometimes takes out the opposite one too.
        int side = Math.floorMod(out.get2DDataValue() - Direction.EAST.get2DDataValue() - (int) site.hole().hash(), 4);
        boolean wet = side != 0 && (side != 2 || (site.hole().hash() & 8) != 0);
        for (int aside = 0; aside <= 2 * FURTHEST_ASIDE; aside++) {
            int shift = (aside + 1) / 2 * (aside % 2 == 0 ? 1 : -1);
            BlockPos origin = site.paving().relative(out.getClockWise(), shift);
            Optional<Fall> fall = wet ? bestFall(site.ground(), origin, out) : Optional.empty();
            if (isClear(site.ground(), origin, out, fall) && (!wet || fall.isPresent())) {
                return new Aqueduct(origin, out, fall);
            }
        }
        // Better a stem in the channel, or a spout that stands out from the wall, than a line that is not there.
        return new Aqueduct(site.paving(), out, wet ? bestFall(site.ground(), site.paving(), out).or(() -> Optional.of(new Fall(HEAD, LEAST_DROP))) : Optional.empty());
    }

    boolean isWet() {
        return fall.isPresent();
    }

    BlockPos at(int distance, int height, int aside) {
        return at(origin, out, distance, height, aside);
    }

    private static BlockPos at(BlockPos origin, Direction out, int distance, int height, int aside) {
        return origin.relative(out, distance).relative(out.getClockWise(), aside).above(height);
    }

    private static boolean isClear(CityGround ground, BlockPos origin, Direction out, Optional<Fall> fall) {
        int end = fall.map(Fall::landing).orElse(HEAD) + 1;
        for (int distance = LIP; distance <= end; distance++) {
            int bottom = bed(distance);
            int top = distance >= end - 2 ? bottom + 1 + fall.map(Fall::drop).orElse(LEAST_DROP / 2) : bottom + 2;
            for (int aside = -SPOUT_HALF_WIDTH; aside <= SPOUT_HALF_WIDTH; aside++) {
                for (int height = bottom; height <= top; height++) {
                    BlockPos pos = at(origin, out, distance, height, aside);
                    if (ground.isStem(pos.getX(), pos.getY(), pos.getZ())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** The tallest fall whose spout stays near the wall. The wall leans in, so a higher spout lands nearer the pool. */
    private static Optional<Fall> bestFall(CityGround ground, BlockPos origin, Direction out) {
        Fall best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int landing : LANDINGS) {
            for (int drop = LEAST_DROP; drop <= GREATEST_DROP; drop++) {
                int spout = bed(landing) + 1 + drop;
                int gap = gapBehind(ground, origin, out, landing, spout);
                double worth = drop - 2.5 * Math.abs(gap - BEST_GAP);
                if (gap <= WORST_GAP && worth > most && dropIsOpen(ground, origin, out, landing, bed(landing) + 3, spout + 1)) {
                    most = worth;
                    best = new Fall(landing, drop);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    // Blocks from the falling water back to where rock lies all round the spout.
    private static int gapBehind(CityGround ground, BlockPos origin, Direction out, int landing, int spout) {
        return IntStream.rangeClosed(1, WORST_GAP)
                .filter(gap -> isAll(ground, origin, out, landing + gap, spout - 1, spout + 2, false))
                .findFirst().orElse(WORST_GAP + 1);
    }

    private static boolean dropIsOpen(CityGround ground, BlockPos origin, Direction out, int landing, int bottom, int top) {
        return isAll(ground, origin, out, landing - 1, bottom, top, true) && isAll(ground, origin, out, landing, bottom, top, true);
    }

    private static boolean isAll(CityGround ground, BlockPos origin, Direction out, int distance, int bottom, int top, boolean open) {
        for (int aside = -SPOUT_HALF_WIDTH; aside <= SPOUT_HALF_WIDTH; aside++) {
            for (int height = bottom; height <= top; height++) {
                BlockPos pos = at(origin, out, distance, height, aside);
                if (ground.isOpen(pos.getX(), pos.getY(), pos.getZ()) != open) {
                    return false;
                }
            }
        }
        return true;
    }

    /** A template of this line: the distance of its first course, and the height of its lowest layer over the paving. */
    record Part(String template, int start, int height, boolean masonry) {}

    /** The line's templates in the order they are built. The channel cuts through the masonry's roots and the fall into the channel. */
    List<Part> parts() {
        var parts = new ArrayList<Part>();
        for (Section section : Section.values()) {
            parts.add(new Part(section.template(isWet()), section.start, 0, true));
        }
        fall.ifPresent(found -> {
            for (Channel channel : Channel.values()) {
                parts.add(new Part(channel.template(), channel.start, 0, false));
            }
            parts.add(new Part(Channel.last(found.landing()), Channel.LAST, 0, false));
            parts.add(new Part(fallTemplate(found.drop()), found.landing() - 1, bed(found.landing()) + 1, false));
        });
        return parts;
    }
}
