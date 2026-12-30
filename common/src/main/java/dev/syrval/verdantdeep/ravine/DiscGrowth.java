package dev.syrval.verdantdeep.ravine;

import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Where the themes of a cell's discs grow things in one chunk (see {@link DiscTheme.Growth}). Each block of a surface is drawn
 * for from the cell's hash and its own coordinates, so the places are the same whatever order chunks generate in. Within a
 * chunk a disc's growths come in the order its theme lists them.
 *
 * <p>On a surface shelf the sun is the open sky (see {@link DiscLayout#sunAt}). Growth marked {@code sun} there grows only
 * where it is open, and what the shelf would have grown where it is covered grows in its open part instead: a shelf partly
 * under an overhang has its trees out in the open rather than fewer of them. The layout knows where other discs cover the
 * shelf, and so spreads that growth over the whole shelf (see {@link DiscLayout#sunShare}). Roots and the terrain can cover
 * it too, which only the level knows as the chunk grows, so what they cover is spread over the open part of the shelf in this
 * chunk.
 */
final class DiscGrowth {
    private static final int GROWTH_HASH_BASE = 300_000;
    // Hash indices kept apart for this many growths per theme.
    private static final int MAX_GROWTHS = 64;
    private static final int[][] BESIDE = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int CHUNK_SIZE = 16;
    private static final int CHUNK_COLUMNS = CHUNK_SIZE * CHUNK_SIZE;

    private DiscGrowth() {}

    /** The places in the chunk whose lowest corner is {@code (minX, minZ)}. */
    static void forEach(RavineSettings settings, RavineCell cell, CellDiscs discs, int minX, int minZ, DiscSkyTest sky, DiscGrowthSink sink) {
        List<Disc> all = discs.layout().discs();
        DiscShape shape = settings.discs();
        var lava = new DiscLava(discs, minX, minZ);
        for (int i = 0; i < all.size(); i++) {
            Optional<DiscTheme> theme = discs.themes().get(i);
            if (theme.isEmpty() || theme.get().growth().isEmpty()) {
                continue;
            }
            Disc disc = all.get(i);
            List<DiscTheme.Growth> growth = theme.get().growth();
            double wildness = theme.get().wildness().factorFor(cell.hash(), i);
            DiscGround ground = discs.grounds().get(i);
            // One growth at a time, in the order the theme lists them, so that what is listed later finds what was listed
            // earlier already there: vines after the trees they hang from.
            for (int g = 0; g < Math.min(growth.size(), MAX_GROWTHS); g++) {
                DiscTheme.Growth each = growth.get(g);
                int index = i;
                Column start = (x, z, fromAxis) -> placeOn(each.on(), theme.get(), disc, ground, shape, lava, cell.hash(), index, x, z, fromAxis);
                DiscScatter.Weight weight = (x, z) -> each.weightAt(cell.hash(), index, discs.layout(), disc, x, z);
                if (each.light().filter(DiscTheme.Light.SUN::equals).isPresent() && discs.layout().isSurface(disc)) {
                    weight = underOpenSky(disc, each.on(), minX, minZ, gathered(weight, discs.layout().sunShare(disc)), start, sky);
                }
                DiscScatter.forEachPick(cell.hash(), GROWTH_HASH_BASE + i * MAX_GROWTHS + g, disc, each.on(), each.every(), wildness,
                        weight, minX, minZ, (x, z, fromAxis) -> {
                            OptionalInt y = start.at(x, z, fromAxis);
                            // Nothing is started in a fall's water or by it, on a disc or over its lip, to stand in the water's way;
                            // nor by a terrace's notch. Nor under a beehive, where a giant's cap would close the way in to its chest.
                            if (y.isPresent() && !discs.links().contains(x, y.getAsInt(), z) && !(each.on() != DiscTheme.Surface.UNDERSIDE
                                    && (isByFallingWater(discs, ground, x, y.getAsInt(), z) || discs.stood().isByABeehive(x, y.getAsInt(), z)))) {
                                sink.accept(x, y.getAsInt(), z, each.feature(), each.on());
                            }
                        });
            }
        }
    }

    /** The block a growth would start in, in one column of its disc. */
    @FunctionalInterface
    private interface Column {
        OptionalInt at(int x, int z, double fromAxis);
    }

    // The weight of each column of a surface shelf open to the sky, scaled so that the open columns of the shelf in this chunk
    // weigh as much together as they and the covered ones did; nothing in the covered ones. A buried column never had room to
    // grow anything, so its share is not handed on. Asked of the level before any of the shelf's growth, so that its own trunks
    // do not count as cover.
    private static DiscScatter.Weight underOpenSky(
            Disc disc, DiscTheme.Surface on, int minX, int minZ, DiscScatter.Weight weight, Column start, DiscSkyTest sky) {
        var open = new BitSet(CHUNK_COLUMNS);
        double[] sums = new double[2];
        DiscScatter.forEachColumn(disc, on, minX, minZ, (x, z, fromAxis) -> {
            OptionalInt y = start.at(x, z, fromAxis);
            DiscSkyTest.Sky over = y.isPresent() ? sky.at(x, y.getAsInt(), z) : DiscSkyTest.Sky.BURIED;
            if (over == DiscSkyTest.Sky.BURIED) {
                return;
            }
            double each = weight.at(x, z);
            sums[0] += each;
            if (over == DiscSkyTest.Sky.OPEN) {
                open.set(columnIndex(x - minX, z - minZ));
                sums[1] += each;
            }
        });
        if (sums[1] <= 0) {
            return (x, z) -> 0;
        }
        double scale = sums[0] / sums[1];
        return (x, z) -> open.get(columnIndex(x - minX, z - minZ)) ? weight.at(x, z) * scale : 0;
    }

    private static DiscScatter.Weight gathered(DiscScatter.Weight weight, double share) {
        return share <= 0 ? (x, z) -> 0 : (x, z) -> weight.at(x, z) / share;
    }

    private static int columnIndex(int dx, int dz) {
        return dx * CHUNK_SIZE + dz;
    }

    private static boolean isByFallingWater(CellDiscs discs, DiscGround ground, int x, int y, int z) {
        return discs.falls().isNear(x, y, z) || ground.terraces().filter(plan -> plan.isNear(x, y, z)).isPresent();
    }

    // The block a growth starts in: the open one over the ground or under the disc's lowest rock (the stem's flare under
    // most of a standing disc), the lowest block of water (a terrace's pool's or the theme's own), the open one over lava, or
    // the open one beside the top block of the rim.
    static OptionalInt placeOn(
            DiscTheme.Surface on, DiscTheme theme, Disc disc, DiscGround ground, DiscShape shape, DiscLava lava, long hash, int index, int x, int z,
            double fromAxis) {
        return switch (on) {
            case TOP -> OptionalInt.of(ground.topBlockAt(x, z) + 1);
            case UNDERSIDE -> disc.hangBlockAt(shape, x, z);
            case WATER -> {
                Optional<DiscTerraces.Water> pool = ground.terraces().flatMap(plan -> plan.waterAt(x, z));
                if (pool.isPresent()) {
                    yield OptionalInt.of(pool.get().level() - pool.get().depth() + 1);
                }
                int depth = depthOf(DiscWater.Fluid.WATER, theme, disc, hash, index, x, z);
                yield depth > 0 ? OptionalInt.of(disc.topBlockAt(fromAxis) - depth + 1) : OptionalInt.empty();
            }
            case LAVA -> {
                int surface = disc.topBlockAt(fromAxis);
                boolean held = depthOf(DiscWater.Fluid.LAVA, theme, disc, hash, index, x, z) > 0
                        && lava.liesClear(index, x, surface, z, theme.water().map(DiscWater::clear).orElse(0));
                yield held ? OptionalInt.of(surface + 1) : OptionalInt.empty();
            }
            case RIM -> fromAxis < disc.radius() ? OptionalInt.empty() : besideRim(disc, x, z);
        };
    }

    // How deep a theme's ponds and streams are in a column, if that is what they hold.
    private static int depthOf(DiscWater.Fluid fluid, DiscTheme theme, Disc disc, long hash, int index, int x, int z) {
        return theme.water().filter(water -> water.fluid() == fluid).map(water -> water.depthAt(disc, hash, index, x, z)).orElse(0);
    }

    // The height of the highest top block among the platform's columns next to this one, which is outside the platform; empty
    // if none of them is the platform's. The bowl's last step up may fall short of the rim, so this is asked of each column.
    private static OptionalInt besideRim(Disc disc, int x, int z) {
        OptionalInt top = OptionalInt.empty();
        for (int[] step : BESIDE) {
            double fromAxis = Math.hypot(x + step[0] - disc.x(), z + step[1] - disc.z());
            if (fromAxis < disc.radius() && (top.isEmpty() || disc.topBlockAt(fromAxis) > top.getAsInt())) {
                top = OptionalInt.of(disc.topBlockAt(fromAxis));
            }
        }
        return top;
    }
}
