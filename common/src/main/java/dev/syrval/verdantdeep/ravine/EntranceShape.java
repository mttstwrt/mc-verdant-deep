package dev.syrval.verdantdeep.ravine;

/**
 * One shape in the slope of an entrance bowl (see {@link EntranceShapes}). Its place is counted along the slope from
 * {@code turn} (0 to 1 round the axis) and up it from {@code radius} blocks out, so it follows the bowl round.
 *
 * @param hash   the cell's hash, and {@code draws} the first of the two indices its outline is drawn from
 * @param across blocks along the slope from side to side
 * @param along  blocks from the lower end to the upper end
 * @param height blocks an outcrop stands over the slope, a slump lies under it or a step drops
 */
record EntranceShape(Kind kind, long hash, int draws, double turn, double radius, double across, double along, double height) {
    enum Kind { OUTCROP, SLUMP, STEP }

    // Blocks from one waver of an outline to the next, broad and fine, and how far each moves it as a share of the shape's size.
    private static final double BROAD_SIZE = 9;
    private static final double BROAD = 0.26;
    private static final double FINE_SIZE = 4;
    private static final double FINE = 0.12;
    // Shares of a shape's half width or length over which it comes out of the slope.
    private static final double OUTCROP_FRONT = 0.2;
    private static final double OUTCROP_SIDE = 0.4;
    private static final double SLUMP_SIDE = 0.4;
    private static final double STEP_SIDE = 0.35;
    // The rest are places up a shape, from its lower end at -1 to its upper end at 1. An outcrop is highest here.
    private static final double OUTCROP_BROW = -0.6;
    // Where a slump's scar is deepest, where what slid down starts and where that is highest, and how high it is as a share of
    // the depth.
    private static final double SCAR = 0.7;
    private static final double TOE = -0.3;
    private static final double TOE_TOP = -0.65;
    private static final double TOE_HEIGHT = 0.4;

    /** The furthest a shape's outline reaches from its middle, as a share of its half width or length. */
    static final double FURTHEST = 1 + BROAD + FINE;

    /** Blocks along the slope from the shape's middle, at the shape's own distance from the axis. */
    double asideOf(double otherTurn) {
        double apart = otherTurn - turn;
        return (apart - Math.rint(apart)) * 2 * Math.PI * radius;
    }

    /**
     * How far the slope is raised, or lowered below 0, in the column {@code (x, z)} at this turn and distance from the axis. It is
     * never more than {@link #height}.
     */
    double liftAt(int x, int z, double otherTurn, double radial) {
        double side = Math.abs(asideOf(otherTurn)) / (across / 2);
        double up = (radial - radius) / (along / 2);
        if (side >= FURTHEST || Math.abs(up) >= FURTHEST) {
            return 0;
        }
        double waver = BROAD * (RavineCells.smoothOver(hash, draws, x, z, BROAD_SIZE) * 2 - 1)
                + FINE * (RavineCells.smoothOver(hash, draws + 1, x, z, FINE_SIZE) * 2 - 1);
        up += waver;
        if (Math.abs(up) >= 1) {
            return 0;
        }
        // The waver moves the sides the other way from the ends, or a shape would only be pushed about.
        double fromSide = 1 - side + waver;
        return height * switch (kind) {
            case OUTCROP -> outcropAt(up) * eased(fromSide / OUTCROP_SIDE);
            case SLUMP -> slumpAt(up) * eased(fromSide / SLUMP_SIDE);
            // The slope is raised above the drop's lip and lowered under it, each less the further from the lip, so that both
            // sides of the drop run nearly level.
            case STEP -> (up >= 0 ? 1 - up : -1 - up) / 2 * eased(fromSide / STEP_SIDE);
        };
    }

    // A crag: a face at the lower end, and a top that runs back from its brow until the slope has come up to it.
    private static double outcropAt(double up) {
        return up < OUTCROP_BROW ? eased((up + 1) / OUTCROP_FRONT) : (1 - up) / (1 - OUTCROP_BROW);
    }

    // The share of its depth that a slump's ground is moved by: a steep scar at its upper end, then ground that comes back to
    // the slope and stands over it where what slid down has piled up.
    private static double slumpAt(double up) {
        if (up > SCAR) {
            return -(1 - up) / (1 - SCAR);
        }
        if (up > TOE) {
            return -(up - TOE) / (SCAR - TOE);
        }
        return TOE_HEIGHT * eased(up > TOE_TOP ? (TOE - up) / (TOE - TOE_TOP) : (up + 1) / (TOE_TOP + 1));
    }

    private static double eased(double share) {
        double t = Math.clamp(share, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
