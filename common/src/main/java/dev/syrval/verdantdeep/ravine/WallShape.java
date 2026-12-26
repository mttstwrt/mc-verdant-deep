package dev.syrval.verdantdeep.ravine;

/**
 * One large shape in a cone's wall, as the distance it moves the wall along the line out from the axis at each place on it. So
 * along any such line air still turns to rock exactly once, and whatever stands out is joined to the wall behind it. A place on
 * the wall is {@code aside} blocks round it from the shape's middle, counted at the height of the shape's {@code level}, and a
 * height.
 */
final class WallShape {
    /** How far the wavering of a shape's outline can take a depth past the one drawn, as a factor. */
    static final double MOST_WAVER = 1.2;
    /** The most the wall is set back over a shelf or under an overhang, and by the lean an alcove's back does not follow. */
    static final double MOST_SETBACK = 6;
    // Blocks from one waver of the outline to the next.
    private static final double WAVER = 7;
    // The wall over a shelf stands upright this far up, room for a player, and is back where it was at the second height.
    private static final double HEADROOM = 5;
    private static final double OVER_A_SHELF = 11;
    // The wall under an overhang's lip is hollowed this far down, by this share of the overhang's depth.
    private static final double HOLLOW = 9;
    private static final double HOLLOW_SHARE = 0.5;
    // How far a rib strays to either side on its way down, as a share of its width, and how far down it does so.
    private static final double STRAY = 0.2;
    private static final double STRAY_LENGTH = 24;
    // The shares of a rib's height over which it rises out of the wall, at its foot and at its head. The wall leans in over the
    // head, so that a long rise there leaves the crest near upright.
    static final double FOOT = 0.15;
    private static final double HEAD = 0.5;

    enum Kind { ALCOVE, SHELF, RIB, OVERHANG }

    private final Kind kind;
    private final long hash;
    private final int draws;
    private final double turn;
    private final int level;
    private final double around;
    private final double halfAcross;
    private final double height;
    private final double depth;
    private final double lean;
    private final double halfTurn;
    private final int lowest;
    private final int highest;

    /**
     * @param draws  the first of the two hash indices its outline is drawn from
     * @param turn   how far round the axis its middle is, from 0 to 1
     * @param level  the lowest open block of an alcove, the open block on a shelf's top, the lowest block of a rib, and the
     *               lowest block of an overhang's lip
     * @param around blocks round the wall at that height
     * @param lean   blocks the wall comes in towards the axis for each block up, there
     */
    WallShape(Kind kind, long hash, int draws, double turn, int level, double around, double across, double height, double depth, double lean) {
        this.kind = kind;
        this.hash = hash;
        this.draws = draws;
        this.turn = turn;
        this.level = level;
        this.around = around;
        this.halfAcross = across / 2;
        this.height = height;
        this.depth = depth;
        this.lean = lean;
        this.halfTurn = (halfAcross + (kind == Kind.RIB ? STRAY * across : 0)) / around;
        this.lowest = switch (kind) {
            case ALCOVE, RIB -> level;
            // A shelf's top may be a block lower or higher than its level.
            case SHELF -> level - (int) Math.ceil(height) - 1;
            case OVERHANG -> level - (int) HOLLOW;
        };
        this.highest = kind == Kind.SHELF ? level + (int) OVER_A_SHELF + 1 : level + (int) Math.ceil(height);
    }

    Kind kind() {
        return kind;
    }

    double turn() {
        return turn;
    }

    int level() {
        return level;
    }

    double around() {
        return around;
    }

    double halfTurn() {
        return halfTurn;
    }

    /** The lowest height at which it may move the wall. */
    int lowest() {
        return lowest;
    }

    /** The highest height at which it may move the wall. */
    int highest() {
        return highest;
    }

    // The highest block of the rock it adds; below its lowest block where it adds none.
    private int rockTop() {
        return switch (kind) {
            case ALCOVE -> lowest - 1;
            case SHELF -> level;
            case RIB, OVERHANG -> highest;
        };
    }

    private int rockBottom() {
        return kind == Kind.OVERHANG ? level : lowest;
    }

    // The lowest block of the wall it opens; above its highest block where it opens none.
    private int openBottom() {
        return switch (kind) {
            case ALCOVE, SHELF -> level;
            case RIB -> highest + 1;
            case OVERHANG -> lowest;
        };
    }

    private int openTop() {
        return kind == Kind.OVERHANG ? level - 1 : highest;
    }

    /**
     * Whether this shape and one of another kind may share a stretch of the way round. Their rock may run together, as a rib's
     * into a shelf's, and so may what they open, as an alcove under a lean-out. What one opens has to stay {@code clearance}
     * blocks above or below the rock of the other, except that an alcove may have its floor level with a shelf.
     */
    boolean goesWith(WallShape other, int clearance) {
        return (kind == Kind.ALCOVE && other.kind == Kind.SHELF && level == other.level) || (kind != other.kind
                && apart(rockBottom(), rockTop(), other.openBottom(), other.openTop(), clearance)
                && apart(openBottom(), openTop(), other.rockBottom(), other.rockTop(), clearance));
    }

    private static boolean apart(int bottom, int top, int otherBottom, int otherTop, int clearance) {
        return top < bottom || otherTop < otherBottom || bottom - otherTop > clearance || otherBottom - top > clearance;
    }

    /** How far round from its middle a place at {@code turn} is, in blocks: below 0 on the side the turn counts from. */
    double asideOf(double turn) {
        double apart = turn - this.turn;
        return (apart - Math.rint(apart)) * around;
    }

    /** How far it moves the wall there: above 0 back into the rock, below 0 out into the hole. */
    double offsetAt(double aside, double y) {
        if (y < lowest || y > highest || Math.abs(aside) >= halfTurn * around) {
            return 0;
        }
        return switch (kind) {
            case ALCOVE -> alcove(aside, y - level);
            case SHELF -> shelf(aside, y);
            case RIB -> rib(aside, (y - level) / height);
            case OVERHANG -> overhang(aside, y - level);
        };
    }

    /**
     * How far behind the plain wall the rock is to be whole at a place on the wall: {@link WallShapes#LINING} blocks behind the
     * shape's face there and round its edges, or 0 where the shape is not that near.
     */
    double liningAt(double aside, double y) {
        double furthest = 0;
        boolean near = offsetAt(aside, y) != 0;
        for (int step = -WallShapes.LINING; step <= WallShapes.LINING; step += 2 * WallShapes.LINING) {
            double over = offsetAt(aside, y + step);
            double beside = offsetAt(aside + step, y);
            near |= over != 0 || beside != 0;
            furthest = Math.max(furthest, Math.max(over, beside));
        }
        return near ? Math.max(furthest, offsetAt(aside, y)) + WallShapes.LINING : 0;
    }

    // From 0 to 1, changing over a few blocks of the wall.
    private double waver(double aside, double y) {
        return RavineCells.smoothAt(hash, draws, aside / WAVER, y / WAVER);
    }

    // From 0.8 to MOST_WAVER.
    private double wavering(double aside, double y) {
        return 0.8 + (MOST_WAVER - 0.8) * waver(aside, y);
    }

    // 1 across most of the shape and 0 at its sides, with the corners rounded off.
    private double acrossShare(double aside) {
        double out = aside / halfAcross;
        double fourth = out * out * out * out;
        return Math.sqrt(Math.max(0, 1 - fourth));
    }

    // 1 at the middle and down to 0 in a slope at the sides, for what is to grow out of the wall beside it.
    private double swellShare(double aside) {
        double out = aside / halfAcross;
        return Math.pow(Math.max(0, 1 - out * out), 0.6);
    }

    // A level floor and an arch over it, deep nearly all the way to its edges.
    private double alcove(double aside, double up) {
        double arch = height * acrossShare(aside) * (0.85 + 0.15 * waver(aside, 0));
        double share = (up + 1) / arch;
        if (!(share < 1)) {
            return 0;
        }
        double round = acrossShare(aside) * Math.sqrt(1 - share * share * share);
        return round * (depth * wavering(aside, up) + Math.min(MOST_SETBACK, 0.5 * lean * up));
    }

    private double shelf(double aside, double y) {
        double share = swellShare(aside);
        // Drawn along the shelf alone, so that each column has one top. Steps of a block keep it walkable.
        double along = waver(aside, -100);
        double up = y - level - Math.rint((along - 0.5) * 2);
        if (up < 0) {
            double under = (-up - 1) / height;
            return under >= 1 ? 0 : -depth * share * wavering(aside, 100) * Math.pow(1 - under, 1.2);
        }
        double fade = 1 - smooth((up - HEADROOM) / (OVER_A_SHELF - HEADROOM));
        return Math.min(MOST_SETBACK, lean * Math.min(up, HEADROOM)) * fade * share;
    }

    // A ridge, sharpest at its crest, that rises out of the wall at both ends.
    private double rib(double aside, double up) {
        double y = level + up * height;
        double stray = (RavineCells.smoothAt(hash, draws + 1, 0, y / STRAY_LENGTH) * 2 - 1) * STRAY * 2 * halfAcross;
        double out = Math.abs(aside - stray) / halfAcross;
        double ends = smooth(up / FOOT) * smooth((1 - up) / HEAD);
        return out >= 1 ? 0 : -depth * (1 - Math.pow(out, 1.5)) * ends * wavering(0, y);
    }

    private double overhang(double aside, double up) {
        double share = swellShare(aside);
        if (up < 0) {
            double under = 1 + up / HOLLOW;
            return Math.min(MOST_SETBACK, depth * HOLLOW_SHARE) * share * under * under;
        }
        return -depth * share * wavering(aside, 0) * Math.pow(Math.max(0, 1 - up / height), 1.2);
    }

    private static double smooth(double share) {
        double t = Math.clamp(share, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
