package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * The part of its hole a disc belongs to, and whose preference for theme families it follows.
 *
 * @param id        the number of the nearest anchor in the hole, whichever region the disc follows
 * @param preferred the region whose preference it follows: its own or, near a border, maybe the next one. 0 is none
 * @param contrast  whether it turns that preference round
 */
record DiscRegion(int id, int preferred, boolean contrast) {
    static final DiscRegion NONE = new DiscRegion(0, 0, false);
    private static final int FIRST = 210_000;
    private static final int FAMILY = 211_000;
    private static final int STRENGTH = 212_000;
    private static final int BORDER = 213_000;
    private static final int CONTRAST = 214_000;

    static List<DiscRegion> of(Optional<RegionSettings> settings, long hash, List<Disc> discs) {
        int count = discs.size();
        if (settings.isEmpty() || count == 0) {
            return Collections.nCopies(count, NONE);
        }
        RegionSettings regions = settings.get();
        int anchors = Math.max(1, Math.round(count / regions.size()));
        int[] closest = new int[count];
        int[] next = new int[count];
        double[] near = new double[count];
        double[] far = new double[count];
        Arrays.fill(near, Double.POSITIVE_INFINITY);
        Arrays.fill(far, Double.POSITIVE_INFINITY);

        // Place each new anchor on the least covered disc. Updating the two closest in one pass keeps the work
        // linear in the disc count per anchor, without a matrix of disc pairs or any reads of generated chunks.
        int furthest = (int) (RavineCells.unit(hash, FIRST) * count);
        for (int id = 1; id <= anchors; id++) {
            Disc anchor = discs.get(furthest);
            furthest = 0;
            for (int i = 0; i < count; i++) {
                Disc disc = discs.get(i);
                double dx = disc.x() - anchor.x();
                double dz = disc.z() - anchor.z();
                double dy = (disc.floor() - anchor.floor()) / regions.reach();
                double distance = dx * dx + dz * dz + dy * dy;
                if (distance < near[i]) {
                    far[i] = near[i];
                    next[i] = closest[i];
                    near[i] = distance;
                    closest[i] = id;
                } else if (distance < far[i]) {
                    far[i] = distance;
                    next[i] = id;
                }
                if (near[i] > near[furthest]) {
                    furthest = i;
                }
            }
        }
        var assignments = new ArrayList<DiscRegion>(count);
        for (int i = 0; i < count; i++) {
            int preferred = 0;
            if (RavineCells.unit(hash, STRENGTH + i) < regions.strength()) {
                // Equal odds on a border, fading to the nearest anchor alone where the next is twice as far away.
                double blend = far[i] > 0 ? Math.max(0, Math.sqrt(near[i] / far[i]) - 0.5) : 0;
                preferred = RavineCells.unit(hash, BORDER + i) < blend ? next[i] : closest[i];
            }
            assignments.add(new DiscRegion(closest[i], preferred, RavineCells.unit(hash, CONTRAST + i) < regions.contrast()));
        }
        return List.copyOf(assignments);
    }

    /**
     * How soon a family comes up here for a weight of 1, exponentially distributed over the holes. Divided by each family's
     * weight for a disc, the lowest wins as often as its share of the weight, so gathering themes makes none more common.
     * One region has one value for a family whatever the disc, so discs of different sizes and heights still agree.
     */
    double arrival(long hash, String family) {
        double unit = RavineCells.unitAt(hash, FAMILY + preferred, family.hashCode(), 0);
        return -Math.log(contrast ? 1 - unit : unit);
    }
}
