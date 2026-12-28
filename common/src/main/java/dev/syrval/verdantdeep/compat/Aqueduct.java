package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.compat.CityStructure.Site;
import dev.syrval.verdantdeep.ravine.CityGround;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * One of the city's four main lines, from the pool to the cavern's wall. {@code origin} is where its middle would cross the
 * middle of the pool. A line that carries water has a {@code waterfall}.
 *
 * <p>Distances run outwards from the origin, and heights are over the paving.
 */
record Aqueduct(BlockPos origin, Direction out, Optional<Waterfall> waterfall) {
    static final int HALF_WIDTH = 4;
    /** Where the accepted channel ends. The bed drops a block every {@link #RUN} blocks from here to the pool. */
    static final int HEAD = 115;
    /** A stream runs this far on the level before it needs another drop. */
    static final int RUN = 7;
    /** The first course over the pool. */
    static final int LIP = 10;
    /** The least drop of the water from the wall to the channel where a disc leaves no more room. */
    static final int LOW_DROP = 6;
    /** The least and greatest drop otherwise. */
    static final int LEAST_DROP = 10;
    static final int GREATEST_DROP = 15;
    /** The waterfalls land where the bed steps down, so the runs below them stay whole. */
    static final int[] LANDINGS = {94, 101, 108, 115, 122};

    private static final int LEAST_WET = 2;
    // The rock closes round the spout this many blocks behind the water, at best and at worst.
    private static final int BEST_GAP = 2;
    private static final int WORST_GAP = 10;
    private static final int FURTHEST_ASIDE = 5;
    private static final int SPOUT_HALF_WIDTH = 2;
    // For what grows on a disc.
    private static final int DISC_MARGIN = 1;

    /** Water that leaves the wall {@code drop} blocks over the channel and lands in it {@code landing} blocks from the pool's middle. */
    record Waterfall(int landing, int drop) {}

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

    /** The trough and its water, a layer of its own because no root may interrupt it. The last length ends under the waterfall. */
    enum Channel {
        SPOUT(LIP), INNER(35), CROSSING(67);

        /** The first course of the length that ends under the waterfall. */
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

    static String waterfallTemplate(int drop) {
        return "aqueduct/waterfall_" + drop;
    }

    /** A city's four lines, by the side of the pool each is on. Two or three of them carry water. */
    static Map<Direction, Aqueduct> of(Site site) {
        long hash = site.hole().hash();
        int wanted = (hash & 8) != 0 ? 3 : LEAST_WET;
        List<Direction> order = Stream.of(1, 3, 2, 0)
                .map(side -> Direction.from2DDataValue(side + Direction.EAST.get2DDataValue() + (int) (hash & 3))).toList();
        var lines = new EnumMap<Direction, Aqueduct>(Direction.class);
        for (Direction out : order) {
            // A side with no room for a waterfall is broken, and the next one in the order takes its place.
            Optional<Aqueduct> wet = wetLines(lines) < wanted ? wet(site, out, LEAST_DROP) : Optional.empty();
            lines.put(out, wet.orElseGet(() -> dry(site, out)));
        }
        for (Direction out : order) {
            // Discs can hang before nearly all of the wall. Water from under one is better than a city with a single stream.
            if (wetLines(lines) < LEAST_WET && !lines.get(out).isWet()) {
                wet(site, out, LOW_DROP).ifPresent(line -> lines.put(out, line));
            }
        }
        return lines;
    }

    private static long wetLines(Map<Direction, Aqueduct> lines) {
        return lines.values().stream().filter(Aqueduct::isWet).count();
    }

    private static Optional<Aqueduct> wet(Site site, Direction out, int leastDrop) {
        return positions(site, out).flatMap(origin -> bestWaterfall(site.ground(), origin, out, leastDrop).stream()
                .map(waterfall -> new Aqueduct(origin, out, Optional.of(waterfall)))).filter(line -> line.isClear(site.ground())).findFirst();
    }

    private static Aqueduct dry(Site site, Direction out) {
        // Better a stem in the channel than a line that is not there.
        return positions(site, out).map(origin -> new Aqueduct(origin, out, Optional.empty())).filter(line -> line.isClear(site.ground())).findFirst()
                .orElseGet(() -> new Aqueduct(site.paving(), out, Optional.empty()));
    }

    /** A line moves aside as a whole for a stem, no further than its lip still reaches over the pool. The nearest positions are first. */
    private static Stream<BlockPos> positions(Site site, Direction out) {
        return IntStream.rangeClosed(0, 2 * FURTHEST_ASIDE)
                .mapToObj(i -> site.paving().relative(out.getClockWise(), (i + 1) / 2 * (i % 2 == 0 ? 1 : -1)));
    }

    boolean isWet() {
        return waterfall.isPresent();
    }

    BlockPos at(int distance, int height, int aside) {
        return at(origin, out, distance, height, aside);
    }

    private static BlockPos at(BlockPos origin, Direction out, int distance, int height, int aside) {
        return origin.relative(out, distance).relative(out.getClockWise(), aside).above(height);
    }

    private boolean isClear(CityGround ground) {
        int end = waterfall.map(Waterfall::landing).orElse(HEAD) + 1;
        for (int distance = LIP; distance <= end; distance++) {
            int bottom = bed(distance);
            int top = distance >= end - 2 ? bottom + 1 + waterfall.map(Waterfall::drop).orElse(LEAST_DROP / 2) : bottom + 2;
            for (int aside = -SPOUT_HALF_WIDTH; aside <= SPOUT_HALF_WIDTH; aside++) {
                for (int height = bottom; height <= top; height++) {
                    BlockPos pos = at(distance, height, aside);
                    if (ground.isStem(pos.getX(), pos.getY(), pos.getZ())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** The tallest waterfall whose spout stays near the wall. The wall leans in, so a higher spout lands nearer the pool. */
    private static Optional<Waterfall> bestWaterfall(CityGround ground, BlockPos origin, Direction out, int leastDrop) {
        Waterfall best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int landing : LANDINGS) {
            for (int drop = leastDrop; drop <= GREATEST_DROP; drop++) {
                int spout = bed(landing) + 1 + drop;
                int gap = gapBehind(ground, origin, out, landing, spout);
                double worth = drop - 2.5 * Math.abs(gap - BEST_GAP);
                if (gap <= WORST_GAP && worth > most && dropIsOpen(ground, origin, out, landing, bed(landing) + 3, spout + 1)) {
                    most = worth;
                    best = new Waterfall(landing, drop);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    // Blocks from the falling water back to where rock lies all round the spout.
    private static int gapBehind(CityGround ground, BlockPos origin, Direction out, int landing, int spout) {
        return IntStream.rangeClosed(1, WORST_GAP)
                .filter(gap -> isAll(origin, out, landing + gap, landing + gap, spout - 1, spout + 2,
                        pos -> !ground.isOpen(pos.getX(), pos.getY(), pos.getZ())))
                .findFirst().orElse(WORST_GAP + 1);
    }

    private static boolean dropIsOpen(CityGround ground, BlockPos origin, Direction out, int landing, int bottom, int top) {
        return isAll(origin, out, landing - 1, landing, bottom, top, pos -> ground.isOpen(pos.getX(), pos.getY(), pos.getZ())
                && !ground.isDisc(pos.getX(), pos.getY(), pos.getZ(), DISC_MARGIN));
    }

    private static boolean isAll(BlockPos origin, Direction out, int from, int to, int bottom, int top, Predicate<BlockPos> wanted) {
        for (int distance = from; distance <= to; distance++) {
            for (int aside = -SPOUT_HALF_WIDTH; aside <= SPOUT_HALF_WIDTH; aside++) {
                for (int height = bottom; height <= top; height++) {
                    if (!wanted.test(at(origin, out, distance, height, aside))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** A template of this line: the distance of its first course, and the height of its lowest layer over the paving. */
    record Part(String template, int start, int height, boolean masonry) {}

    /** The line's templates in the order they are built. The channel cuts through the masonry's roots and the waterfall into the channel. */
    List<Part> parts() {
        var parts = new ArrayList<Part>();
        for (Section section : Section.values()) {
            parts.add(new Part(section.template(isWet()), section.start, 0, true));
        }
        waterfall.ifPresent(found -> {
            for (Channel channel : Channel.values()) {
                parts.add(new Part(channel.template(), channel.start, 0, false));
            }
            parts.add(new Part(Channel.last(found.landing()), Channel.LAST, 0, false));
            parts.add(new Part(waterfallTemplate(found.drop()), found.landing() - 1, bed(found.landing()) + 1, false));
        });
        return parts;
    }
}
