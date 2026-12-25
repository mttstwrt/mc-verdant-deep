package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

/**
 * Tall rocks that stand on a disc, as part of its {@link DiscRelief}: what is left of beds of rock that were tipped on edge and
 * worn down. All of one disc's run the same way and lean the same way, and the same sloping beds of {@code strata} go through
 * all of them. Unlike the rest of the ground they lean and overhang, so they are not a height for each column but a
 * {@link Sculpture} each, planned with the cell's discs so that every chunk writes its part of the same rock.
 *
 * @param every  blocks of the disc's top to each sculpture, before those that find no room are left out
 * @param gap    open blocks kept between any two, seen from above, and round ruins, troves and falls
 * @param height blocks a sculpture stands over the ground; less under a low roof, and none where not even the least fits
 * @param length blocks from one end of a fin to the other
 * @param lean   degrees from upright
 * @param kinds  how common each kind of sculpture is
 * @param strata the beds, each picked at random from these, so one that is listed twice is twice as common
 * @param crust  what lies on the rock where it is open above
 */
public record DiscSculptures(
        int every, int gap, InclusiveRange<Integer> height, InclusiveRange<Integer> length, InclusiveRange<Integer> lean, Kinds kinds,
        List<BlockStateProvider> strata, Optional<Crust> crust) {
    // Named because the owner's dials hold what they turn to the same limits (see Dials).
    static final int LEAST_EVERY = 40;
    static final int MOST_EVERY = 100_000;
    private static final int LEAST_HEIGHT = 5;

    /**
     * How common each kind is beside the others.
     *
     * @param fins     long thin walls with a broken crest, some with a window through them
     * @param spires   short rows of pointed rocks
     * @param balanced boulders on a narrow foot
     */
    public record Kinds(float fins, float spires, float balanced) {
        static final Codec<Kinds> CODEC = RecordCodecBuilder.<Kinds>create(i -> i.group(
                Codec.floatRange(0, 1000).optionalFieldOf("fins", 0F).forGetter(Kinds::fins),
                Codec.floatRange(0, 1000).optionalFieldOf("spires", 0F).forGetter(Kinds::spires),
                Codec.floatRange(0, 1000).optionalFieldOf("balanced", 0F).forGetter(Kinds::balanced)
        ).apply(i, Kinds::new)).validate(kinds -> kinds.sum() > 0 ? DataResult.success(kinds) : DataResult.error(() -> "no kind of sculpture has a weight"));

        private float sum() {
            return fins + spires + balanced;
        }
    }

    /** {@code block} in patches on {@code cover} of the rock's upper faces. */
    public record Crust(BlockStateProvider block, float cover) {
        static final Codec<Crust> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockStateProvider.CODEC.fieldOf("block").forGetter(Crust::block),
                Codec.floatRange(0, 1).fieldOf("cover").forGetter(Crust::cover)
        ).apply(i, Crust::new));
    }

    static final Codec<DiscSculptures> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(LEAST_EVERY, MOST_EVERY).fieldOf("every").forGetter(DiscSculptures::every),
            Codec.intRange(1, 16).optionalFieldOf("gap", 4).forGetter(DiscSculptures::gap),
            InclusiveRange.codec(Codec.intRange(LEAST_HEIGHT, 32)).fieldOf("height").forGetter(DiscSculptures::height),
            InclusiveRange.codec(Codec.intRange(6, 40)).fieldOf("length").forGetter(DiscSculptures::length),
            InclusiveRange.codec(Codec.intRange(0, 40)).fieldOf("lean").forGetter(DiscSculptures::lean),
            Kinds.CODEC.fieldOf("kinds").forGetter(DiscSculptures::kinds),
            BlockStateProvider.CODEC.listOf(1, 64).fieldOf("strata").forGetter(DiscSculptures::strata),
            Crust.CODEC.optionalFieldOf("crust").forGetter(DiscSculptures::crust)
    ).apply(i, DiscSculptures::new));

    private static final int HASH_BASE = 2_400_000;
    // Draws of one disc's sculptures: the first few for the disc, then a run of them for each sculpture.
    private static final int STRIKE_DRAW = 0;
    private static final int LEAN_DRAW = 1;
    private static final int SIDE_DRAW = 2;
    private static final int DIP_DRAW = 3;
    private static final int COUNT_DRAW = 4;
    private static final int ROUGH_DRAW = 5;
    private static final int CRUST_DRAW = 6;
    private static final int BED_DRAWS = 1_000_000;
    private static final int FIRST_SCULPTURE = 1000;
    private static final int PER_SCULPTURE = 300;
    private static final int FIRST_TRY = 100;
    private static final int TRIES = 90;

    // Blocks inside the rim that nothing of a sculpture reaches into.
    private static final double EDGE = 3;
    // Blocks of air kept between a sculpture and the wall, a roof, or another disc's rock.
    private static final double CLEAR_AIR = 2;
    // Discs whose tops lie within this of each other where they overlap are one floor to walk on.
    private static final int ONE_FLOOR = 4;
    // How far under the ground at a sculpture's middle its foot may go to reach the ground elsewhere: a mound and the bowl.
    private static final int SUNK = 12;
    // Up to this far over the ground a sculpture is beside its own platform, and the rock round it says nothing.
    private static final int FOOT = 3;
    // Less rock than this is a leftover of a shape and not a sculpture.
    private static final int LEAST_ROCK = 40;
    // How much of its length a sculpture keeps that found no room at its full one.
    private static final double SHORTER = 0.6;
    private static final double ROUGH_SIZE = 2.7;
    private static final double CRUST_SIZE = 4;
    // Sculptures of one disc run the same way within this many radians to either side.
    private static final double STRIKE_SPREAD = 0.16;

    /** Whether a point is open air with room round it. */
    @FunctionalInterface
    private interface Open {
        boolean at(double x, double y, double z);
    }

    /** The grounds of a cell's discs, in the layout's order, with the sculptures that stand on each. */
    static List<DiscGround> on(RavineSettings settings, RavineBounds bounds, RavineCell cell, DiscLayout layout, List<DiscGround> grounds) {
        Open open = (x, y, z) -> RavineShape.rockDistance(settings, bounds, cell, layout, x, y, z) >= CLEAR_AIR
                && RavineShape.signedDistance(settings, bounds, cell, layout, x, y, z) <= -CLEAR_AIR;
        return grounds.stream()
                .map(ground -> ground.relief().sculptures().map(sculptures -> ground.with(new Mason(sculptures, ground, layout, open).carve())).orElse(ground))
                .toList();
    }

    /**
     * The sloping beds that run through all the sculptures of a disc: level along one direction, and falling away across it.
     *
     * @param slopeX blocks a bed falls for each block along x
     * @param slopeZ blocks a bed falls for each block along z
     */
    private record Beds(long hash, double slopeX, double slopeZ, List<BlockStateProvider> strata) {
        private static final double THICKNESS = 1.2;
        private static final double WAVE = 1.5;
        private static final double WAVE_SIZE = 11;

        BlockStateProvider at(int x, int y, int z) {
            double height = y + x * slopeX + z * slopeZ + WAVE * RavineCells.smoothAt(hash, ROUGH_DRAW, x / WAVE_SIZE, z / WAVE_SIZE);
            return strata.get((int) (RavineCells.unit(hash, BED_DRAWS + (int) Math.floor(height / THICKNESS)) * strata.size()));
        }
    }

    /** One rock: which blocks of a box are its own, and what they are made of. */
    static final class Sculpture {
        private final int minX;
        private final int minY;
        private final int minZ;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;
        private final BitSet rock;
        private final Beds beds;
        private final Optional<Crust> crust;

        private Sculpture(Box box, BitSet rock, Beds beds, Optional<Crust> crust) {
            this.minX = box.minX;
            this.minY = box.minY;
            this.minZ = box.minZ;
            this.sizeX = box.sizeX;
            this.sizeY = box.sizeY;
            this.sizeZ = box.sizeZ;
            this.rock = rock;
            this.beds = beds;
            this.crust = crust;
        }

        boolean holds(int x, int y, int z) {
            int dx = x - minX;
            int dy = y - minY;
            int dz = z - minZ;
            return dx >= 0 && dx < sizeX && dy >= 0 && dy < sizeY && dz >= 0 && dz < sizeZ && rock.get((dx * sizeZ + dz) * sizeY + dy);
        }

        /** The blocks of the rock in the columns from {@code (fromX, fromZ)} to 15 further each way, between {@code fromY} and {@code toY} (exclusive). */
        void forEachBlock(int fromX, int fromZ, int fromY, int toY, DiscBlockTest wanted, DiscBlockSink sink) {
            for (int x = Math.max(fromX, minX); x < Math.min(fromX + 16, minX + sizeX); x++) {
                for (int z = Math.max(fromZ, minZ); z < Math.min(fromZ + 16, minZ + sizeZ); z++) {
                    for (int y = Math.max(fromY, minY); y < Math.min(toY, minY + sizeY); y++) {
                        if (holds(x, y, z) && wanted.test(x, y, z)) {
                            sink.accept(x, y, z, blockAt(x, y, z));
                        }
                    }
                }
            }
        }

        private BlockStateProvider blockAt(int x, int y, int z) {
            if (crust.isPresent() && !holds(x, y + 1, z)
                    && RavineCells.smoothAt(beds.hash, CRUST_DRAW, x / CRUST_SIZE, z / CRUST_SIZE) >= RavineCells.levelBelow(1 - crust.get().cover())) {
                return crust.get().block();
            }
            return beds.at(x, y, z);
        }
    }

    /** The blocks a sculpture may fill. */
    private record Box(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        int indexOf(int dx, int dy, int dz) {
            return (dx * sizeZ + dz) * sizeY + dy;
        }
    }

    /**
     * What a sculpture looks like from its own foot: {@code along} the way it runs, {@code across} it, and {@code up} from the
     * ground, all in blocks. The lean is taken out before, so a shape stands upright.
     */
    private interface Shape {
        /** How far inside the rock a point is, below 0 outside. {@code rough} is the unevenness of its surface there, -1 to 1. */
        double inside(double along, double across, double up, double rough);

        /** The furthest the rock goes from the middle, before it leans. */
        double reach();
    }

    /**
     * A wall that thins from its foot to a broken crest, highest at {@code peak} (a share of the half length, to either side of
     * the middle) and falling steeply to its ends.
     */
    private record Fin(long hash, int draws, double height, double half, double thick, double peak, Optional<Window> window) implements Shape {
        // Thinner than this, a wall at an angle to the blocks has holes in it.
        private static final double LEAST = 0.85;
        private static final double TOOTH = 3.4;

        @Override
        public double inside(double along, double across, double up, double rough) {
            double top = peak * half;
            double fromPeak = along < top ? (top - along) / (half + top) : (along - top) / (half - top);
            if (fromPeak >= 1) {
                return -1;
            }
            // Never wider than this at any height, which is known without working out the crest.
            if (Math.abs(across) >= thick + LEAST + 1.5) {
                return -1;
            }
            double notch = Math.max(0, RavineCells.smoothAt(hash, draws, along / TOOTH, 0) - 0.35) / 0.65;
            double crest = height * Math.pow(1 - Math.pow(fromPeak, 2.4), 0.55) * (1 - 0.5 * notch);
            if (up > crest) {
                return -1;
            }
            double wide = thick * Math.pow(1 - up / crest, 0.45) * (1 - 0.4 * fromPeak * fromPeak) + LEAST + Math.max(0, 0.8 - 0.4 * up);
            double wall = Math.max(LEAST, wide + 0.7 * rough) - Math.abs(across);
            return window.map(hole -> Math.min(wall, hole.outside(along, up))).orElse(wall);
        }

        @Override
        public double reach() {
            return half + 1;
        }
    }

    /** A hole worn through a fin. */
    private record Window(double along, double up, double wide, double high) {
        double outside(double atAlong, double atUp) {
            return Math.hypot((atAlong - along) / wide, (atUp - up) / high) - 1;
        }
    }

    /** Pointed rocks in a row. */
    private record Spires(List<Spire> spires) implements Shape {
        private record Spire(double along, double across, double height, double thick) {}

        @Override
        public double inside(double along, double across, double up, double rough) {
            double best = -1;
            for (Spire spire : spires) {
                if (up <= spire.height) {
                    double wide = 0.8 + spire.thick * Math.pow(1 - up / spire.height, 0.75) + Math.max(0, 0.9 - 0.45 * up);
                    best = Math.max(best, Math.max(0.8, wide + 0.6 * rough) - Math.hypot((along - spire.along) / 1.3, across - spire.across));
                }
            }
            return best;
        }

        @Override
        public double reach() {
            return spires.stream().mapToDouble(spire -> Math.hypot(spire.along, spire.across) + 1.3 * (spire.thick + 2.5)).max().orElseThrow();
        }
    }

    /** A boulder tipped on a foot that is narrowest where the two meet. */
    private record Balanced(double foot, double wide, double deep, double high, double tilt) implements Shape {
        @Override
        public double inside(double along, double across, double up, double rough) {
            double boulderUp = up - foot - 0.8 * high;
            double turned = along * Math.cos(tilt) + boulderUp * Math.sin(tilt);
            double risen = boulderUp * Math.cos(tilt) - along * Math.sin(tilt);
            // The fourth power makes it blockier than an egg.
            double out = Math.pow(turned / wide, 4) + Math.pow(across / deep, 4) + Math.pow(risen / high, 4);
            double boulder = (1 - Math.pow(out, 0.25)) * Math.min(deep, high) + 0.45 * rough;
            double narrowed = up / foot;
            double pedestal = up <= foot + 1 ? 1.1 + 1.6 * Math.pow(Math.max(0, 1 - narrowed), 1.4) + 0.25 * rough - Math.hypot(along, across) : -1;
            return Math.max(boulder, pedestal);
        }

        @Override
        public double reach() {
            return wide + high + 1;
        }
    }

    /** One sculpture before it has a place. */
    private record Block(int draws, Kind kind, double height, double length) {}

    private enum Kind { FIN, SPIRES, BALANCED }

    /** Finds room for one disc's sculptures. It is used once and thrown away; what it carved is what is kept. */
    private static final class Mason {
        private final DiscSculptures wanted;
        private final DiscGround ground;
        private final Disc disc;
        private final Open open;
        private final long hash;
        private final double strike;
        // Blocks a rock moves across its run for each block up.
        private final double lean;
        private final Beds beds;
        // The columns round the disc's axis that nothing may stand in or hang over.
        private final BitSet taken;
        private final int cornerX;
        private final int cornerZ;
        private final int across;
        private final List<Sculpture> carved = new ArrayList<>();

        Mason(DiscSculptures wanted, DiscGround ground, DiscLayout layout, Open open) {
            this.wanted = wanted;
            this.ground = ground;
            this.disc = ground.disc();
            this.open = open;
            this.hash = RavineCells.bits(ground.hash(), HASH_BASE + ground.index());
            this.strike = draw(STRIKE_DRAW) * Math.PI;
            this.lean = Math.tan(Math.toRadians(between(wanted.lean, draw(LEAN_DRAW)))) * (draw(SIDE_DRAW) < 0.5 ? 1 : -1);
            // The beds climb along the run, so that they cross a fin's broad faces as slanting bands.
            double dip = Math.tan(Math.toRadians(18 + 17 * draw(DIP_DRAW)));
            this.beds = new Beds(hash, Math.cos(strike) * dip, Math.sin(strike) * dip, wanted.strata);
            this.cornerX = (int) Math.floor(disc.x() - disc.radius());
            this.cornerZ = (int) Math.floor(disc.z() - disc.radius());
            this.across = 2 * (int) Math.ceil(disc.radius()) + 2;
            this.taken = new BitSet(across * across);
            for (int x = cornerX; x < cornerX + across; x++) {
                for (int z = cornerZ; z < cornerZ + across; z++) {
                    if (isKept(layout, x, z)) {
                        taken.set(columnOf(x, z));
                    }
                }
            }
        }

        // Near the rim, near something that stands or falls on the disc, and where another disc's top is part of the same floor.
        private boolean isKept(DiscLayout layout, int x, int z) {
            double fromAxis = Math.hypot(x - disc.x(), z - disc.z());
            if (fromAxis > disc.radius() - EDGE) {
                return true;
            }
            for (DiscGround.Flat flat : ground.flats()) {
                if (Math.hypot(x - flat.x(), z - flat.z()) < flat.radius() + wanted.gap) {
                    return true;
                }
            }
            for (Disc other : layout.near(x, z)) {
                double fromOther = Math.hypot(x - other.x(), z - other.z());
                if (!other.equals(disc) && fromOther < other.radius() && Math.abs(other.topBlockAt(fromOther) - disc.topBlockAt(fromAxis)) <= ONE_FLOOR) {
                    return true;
                }
            }
            return false;
        }

        List<Sculpture> carve() {
            double room = Math.PI * Math.pow(Math.max(0, disc.radius() - EDGE), 2);
            int count = (int) (room / wanted.every + draw(COUNT_DRAW));
            var blocks = new ArrayList<Block>(count);
            for (int i = 0; i < count; i++) {
                blocks.add(block(FIRST_SCULPTURE + i * PER_SCULPTURE));
            }
            // The longest first, while there is room for them.
            blocks.sort(Comparator.comparingDouble(Block::length).reversed());
            for (Block block : blocks) {
                // Where a long one finds no room, a shorter one may.
                if (!place(block, block.length)) {
                    place(block, block.length * SHORTER);
                }
            }
            return List.copyOf(carved);
        }

        private Block block(int draws) {
            double pick = draw(draws) * wanted.kinds.sum();
            Kind kind = pick < wanted.kinds.fins ? Kind.FIN : pick < wanted.kinds.fins + wanted.kinds.spires ? Kind.SPIRES : Kind.BALANCED;
            double height = between(wanted.height, draw(draws + 1));
            double length = switch (kind) {
                case FIN -> between(wanted.length, draw(draws + 2));
                case SPIRES -> Math.min(wanted.length.maxInclusive(), 5 + 7 * draw(draws + 2));
                case BALANCED -> 5 + 3 * draw(draws + 2);
            };
            return new Block(draws, kind, height, length);
        }

        private boolean place(Block block, double length) {
            double turned = strike + STRIKE_SPREAD * (2 * draw(block.draws + 3) - 1);
            double leaning = block.kind == Kind.BALANCED ? 0 : lean * (0.8 + 0.4 * draw(block.draws + 4));
            for (int t = 0; t < TRIES; t++) {
                double angle = draw(block.draws + FIRST_TRY + 2 * t) * 2 * Math.PI;
                double away = Math.sqrt(draw(block.draws + FIRST_TRY + 2 * t + 1)) * (disc.radius() - EDGE);
                double x = disc.x() + away * Math.cos(angle);
                double z = disc.z() + away * Math.sin(angle);
                var stance = new Stance(x, z, Math.cos(turned), Math.sin(turned), leaning, ground.topBlockAt((int) Math.floor(x), (int) Math.floor(z)) + 1);
                if (isTakenAlong(stance, length / 2)) {
                    continue;
                }
                // A place with room for most of its height comes first, and any other after that.
                double least = t < TRIES / 2 ? Math.max(LEAST_HEIGHT, 0.8 * block.height) : LEAST_HEIGHT;
                double height = roomOver(stance, block.height, least, length);
                if (height < least) {
                    continue;
                }
                Optional<Sculpture> found = cut(stance, shapeOf(block, height, length), height);
                if (found.isPresent()) {
                    carved.add(found.get());
                    return true;
                }
            }
            return false;
        }

        // A cheap look at the line a sculpture runs along, before any of it is worked out.
        private boolean isTakenAlong(Stance stance, double half) {
            for (double along = -half; along <= half; along += 1.5) {
                int x = (int) Math.floor(stance.xAt(along, 0));
                int z = (int) Math.floor(stance.zAt(along, 0));
                if (isTaken(x, z) || isByWater(x, z)) {
                    return true;
                }
            }
            return false;
        }

        // The most of its height a sculpture can have here, or 0 if that is under {@code least}.
        private double roomOver(Stance stance, double most, double least, double length) {
            if (!hasRoom(stance, least, length)) {
                return 0;
            }
            double height = most;
            while (height > least && !hasRoom(stance, height, length)) {
                height--;
            }
            return Math.max(height, least);
        }

        // Whether there is open air at the crest of a sculpture so high and at the shoulders to either side.
        private boolean hasRoom(Stance stance, double height, double length) {
            double moved = stance.lean * height;
            double shoulder = stance.base + 0.7 * height;
            return open.at(stance.xAt(0, moved), stance.base + height, stance.zAt(0, moved))
                    && open.at(stance.xAt(length / 3, 0.7 * moved), shoulder, stance.zAt(length / 3, 0.7 * moved))
                    && open.at(stance.xAt(-length / 3, 0.7 * moved), shoulder, stance.zAt(-length / 3, 0.7 * moved));
        }

        private Shape shapeOf(Block block, double height, double length) {
            int draws = block.draws + 10;
            return switch (block.kind) {
                case FIN -> {
                    double half = length / 2;
                    double peak = 1.1 * draw(draws) - 0.55;
                    boolean open = half >= 7 && height >= 9 && draw(draws + 1) < 0.45;
                    // Under the crest's highest part, where the wall stands however the crest is broken.
                    Optional<Window> window = open
                            ? Optional.of(new Window(half * peak * 0.8, height * (0.26 + 0.08 * draw(draws + 2)), 1.5 + 1.2 * draw(draws + 3), height * 0.19))
                            : Optional.empty();
                    yield new Fin(hash, draws + 4, height, half, 0.35 + 0.045 * half + 0.5 * draw(draws + 5), peak, window);
                }
                case SPIRES -> {
                    int count = 2 + (int) (draw(draws) * 3);
                    int tallest = (int) (draw(draws + 1) * count);
                    var spires = new ArrayList<Spires.Spire>(count);
                    for (int i = 0; i < count; i++) {
                        spires.add(new Spires.Spire(
                                length * ((i + 0.5) / count - 0.5) + draw(draws + 3 * i + 2) - 0.5, 1.6 * draw(draws + 3 * i + 3) - 0.8,
                                i == tallest ? height : height * (0.4 + 0.45 * draw(draws + 3 * i + 4)), 0.9 + 0.05 * height));
                    }
                    yield new Spires(List.copyOf(spires));
                }
                case BALANCED -> {
                    double foot = Math.min(5, height * 0.4);
                    double high = Math.min(3.2, (height - foot) / 2);
                    yield new Balanced(foot, length / 2, length * (0.33 + 0.1 * draw(draws)), high, 0.5 * draw(draws + 1) - 0.25);
                }
            };
        }

        // Works a sculpture out block by block, and keeps it if all of it has room.
        private Optional<Sculpture> cut(Stance stance, Shape shape, double height) {
            int reach = (int) Math.ceil(shape.reach() + Math.abs(stance.lean) * height);
            var box = new Box(
                    (int) Math.floor(stance.x) - reach, stance.base - SUNK, (int) Math.floor(stance.z) - reach,
                    2 * reach + 2, (int) Math.ceil(height) + SUNK + 1, 2 * reach + 2);
            var rock = new BitSet(box.sizeX * box.sizeY * box.sizeZ);
            var standing = new ArrayDeque<Integer>();
            for (int dx = 0; dx < box.sizeX; dx++) {
                for (int dz = 0; dz < box.sizeZ; dz++) {
                    if (!cutColumn(stance, shape, box, dx, dz, rock, standing)) {
                        return Optional.empty();
                    }
                }
            }
            BitSet whole = joinedTo(standing, rock, box);
            if (whole.cardinality() < LEAST_ROCK || !isInOpenAir(whole, box)) {
                return Optional.empty();
            }
            takeRound(whole, box);
            return Optional.of(new Sculpture(box, whole, beds, wanted.crust));
        }

        // One column of a sculpture, or false where it may not be. Its lowest block over the ground is added to {@code standing}.
        private boolean cutColumn(Stance stance, Shape shape, Box box, int dx, int dz, BitSet rock, ArrayDeque<Integer> standing) {
            int x = box.minX + dx;
            int z = box.minZ + dz;
            double fromX = x + 0.5 - stance.x;
            double fromZ = z + 0.5 - stance.z;
            double along = fromX * stance.cos + fromZ * stance.sin;
            double across = fromZ * stance.cos - fromX * stance.sin;
            if (Math.abs(along) > shape.reach()) {
                return true;
            }
            int floor = Integer.MIN_VALUE;
            int lowest = Integer.MAX_VALUE;
            for (int dy = 0; dy < box.sizeY; dy++) {
                int y = box.minY + dy;
                // Where the ground is lower than at the middle, the foot goes on down to it.
                double up = Math.max(0, y - stance.base) + 0.5;
                double upright = across - stance.lean * up;
                if (Math.abs(upright) > shape.reach()) {
                    continue;
                }
                // Most of the box is outside however rough the surface is there.
                if (shape.inside(along, upright, up, 1) <= 0) {
                    continue;
                }
                double rough = 2 * RavineCells.smoothAt(hash, ROUGH_DRAW, (x + 0.6 * y) / ROUGH_SIZE, (z - 0.4 * y) / ROUGH_SIZE) - 1;
                if (shape.inside(along, upright, up, rough) <= 0) {
                    continue;
                }
                if (floor == Integer.MIN_VALUE) {
                    if (isTaken(x, z)) {
                        return false;
                    }
                    floor = ground.topBlockAt(x, z);
                }
                if (y > floor) {
                    rock.set(box.indexOf(dx, dy, dz));
                    lowest = Math.min(lowest, y);
                }
            }
            if (lowest == Integer.MAX_VALUE) {
                return true;
            }
            if (lowest <= floor + FOOT && isByWater(x, z)) {
                return false;
            }
            if (lowest == floor + 1) {
                standing.add(box.indexOf(dx, lowest - box.minY, dz));
            }
            return true;
        }

        // Whether nothing but air was where the rock is to be. Asking that is the costly part, so it is asked last.
        private boolean isInOpenAir(BitSet rock, Box box) {
            for (int column = 0; column < box.sizeX * box.sizeZ; column++) {
                int from = column * box.sizeY;
                int highest = rock.previousSetBit(from + box.sizeY - 1);
                if (highest < from) {
                    continue;
                }
                int x = box.minX + column / box.sizeZ;
                int z = box.minZ + column % box.sizeZ;
                int lowest = Math.max(box.minY + rock.nextSetBit(from) - from, ground.topBlockAt(x, z) + FOOT + 1);
                // Close enough together that no platform lies between two of them, nor the end of a stem.
                for (int y = box.minY + highest - from; y > lowest; y -= (int) (2 * CLEAR_AIR)) {
                    if (!open.at(x, y, z)) {
                        return false;
                    }
                }
                if (box.minY + highest - from >= lowest && !open.at(x, lowest, z)) {
                    return false;
                }
            }
            return true;
        }

        // The part of the rock that hangs together from the ground up: a rough surface leaves loose blocks beside a thin crest.
        private static BitSet joinedTo(ArrayDeque<Integer> standing, BitSet rock, Box box) {
            var joined = new BitSet(rock.size());
            standing.forEach(joined::set);
            while (!standing.isEmpty()) {
                int at = standing.pop();
                int dy = at % box.sizeY;
                int dz = at / box.sizeY % box.sizeZ;
                int dx = at / box.sizeY / box.sizeZ;
                join(dy > 0, at - 1, rock, joined, standing);
                join(dy < box.sizeY - 1, at + 1, rock, joined, standing);
                join(dz > 0, at - box.sizeY, rock, joined, standing);
                join(dz < box.sizeZ - 1, at + box.sizeY, rock, joined, standing);
                join(dx > 0, at - box.sizeY * box.sizeZ, rock, joined, standing);
                join(dx < box.sizeX - 1, at + box.sizeY * box.sizeZ, rock, joined, standing);
            }
            return joined;
        }

        private static void join(boolean inBox, int at, BitSet rock, BitSet joined, ArrayDeque<Integer> next) {
            if (inBox && rock.get(at) && !joined.get(at)) {
                joined.set(at);
                next.push(at);
            }
        }

        // Takes the columns of a sculpture and those too near it for another.
        private void takeRound(BitSet rock, Box box) {
            for (int column = 0; column < box.sizeX * box.sizeZ; column++) {
                int first = rock.nextSetBit(column * box.sizeY);
                if (first < 0 || first >= (column + 1) * box.sizeY) {
                    continue;
                }
                int x = box.minX + column / box.sizeZ;
                int z = box.minZ + column % box.sizeZ;
                for (int dx = -wanted.gap; dx <= wanted.gap; dx++) {
                    for (int dz = -wanted.gap; dz <= wanted.gap; dz++) {
                        if (dx * dx + dz * dz <= wanted.gap * wanted.gap && isInside(x + dx, z + dz)) {
                            taken.set(columnOf(x + dx, z + dz));
                        }
                    }
                }
            }
        }

        private boolean isByWater(int x, int z) {
            return ground.water().isPresent() && ground.water().get().dryRoomAt(ground.hash(), ground.index(), x, z, 1) < 1;
        }

        private boolean isTaken(int x, int z) {
            return !isInside(x, z) || taken.get(columnOf(x, z));
        }

        private boolean isInside(int x, int z) {
            return x >= cornerX && x < cornerX + across && z >= cornerZ && z < cornerZ + across;
        }

        private int columnOf(int x, int z) {
            return (x - cornerX) * across + z - cornerZ;
        }

        private double draw(int index) {
            return RavineCells.unit(hash, index);
        }

        private static double between(InclusiveRange<Integer> range, double unit) {
            return range.minInclusive() + unit * (range.maxInclusive() - range.minInclusive());
        }
    }

    /** Where a sculpture stands: its middle, the way it runs, how it leans, and the first open block over the ground there. */
    private record Stance(double x, double z, double cos, double sin, double lean, int base) {
        double xAt(double along, double across) {
            return x + along * cos - across * sin;
        }

        double zAt(double along, double across) {
            return z + along * sin + across * cos;
        }
    }
}
