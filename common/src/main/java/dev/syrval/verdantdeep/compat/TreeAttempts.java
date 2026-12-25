package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;

/**
 * The debug log of the trees disc growth tries to grow. A tree feature says only whether it grew, so what it was given is
 * written beside that: the block it starts in, the ground under it, how much room it has above and whether the sky is open
 * over it. One line per attempt, for following why a disc has the trees it has.
 */
final class TreeAttempts {
    // Further up than any tree a disc grows is tall: room beyond this is "this much or more".
    private static final int MOST_ROOM = 40;

    private final String at;
    private final String on;
    private final int room;
    private final String sky;

    private TreeAttempts(WorldGenLevel level, BlockPos pos) {
        at = name(level.getBlockState(pos));
        on = name(level.getBlockState(pos.below()));
        room = roomAbove(level, pos);
        sky = skyOver(level, pos);
    }

    /** What a tree attempt finds at {@code pos}, read before it grows; null unless the log is on and the feature is a tree. */
    static TreeAttempts before(WorldGenLevel level, ConfiguredFeature<?, ?> feature, BlockPos pos) {
        return VerdantDeep.LOGGER.isDebugEnabled() && isTree(feature) ? new TreeAttempts(level, pos) : null;
    }

    void log(String from, String feature, BlockPos pos, String outcome) {
        VerdantDeep.LOGGER.debug("Tree attempt {} {} at {}: {}; in {}, on {}, room {}, sky {}", from, feature, pos.toShortString(), outcome, at, on,
                room >= MOST_ROOM ? MOST_ROOM + "+" : room, sky);
    }

    // A random selector of trees is a tree as much as one tree is.
    private static boolean isTree(ConfiguredFeature<?, ?> feature) {
        //? if <26.1 {
        return feature.getFeatures().anyMatch(each -> each.feature() instanceof TreeFeature);
        //?} else
        //return feature instanceof TreeFeature || feature.getSubFeatures().anyMatch(each -> isTree(each.value()));
    }

    // The blocks straight up that a trunk may grow into, as vanilla's tree feature judges them.
    private static int roomAbove(WorldGenLevel level, BlockPos pos) {
        var up = pos.mutable();
        int room = 0;
        while (room < MOST_ROOM && !level.isOutsideBuildHeight(up) && TreeFeature.validTreePos(level, up)) {
            room++;
            up.move(0, 1, 0);
        }
        return room;
    }

    // Open when nothing but leaves stands over the place; otherwise the highest such block, which is the cover furthest up.
    private static String skyOver(WorldGenLevel level, BlockPos pos) {
        if (DiscGrower.isUnderOpenSky(level, pos.getX(), pos.getY(), pos.getZ())) {
            return "open";
        }
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        BlockPos cover = new BlockPos(pos.getX(), top - 1, pos.getZ());
        return "covered by " + name(level.getBlockState(cover)) + " at y " + cover.getY() + (level.getBlockState(cover).is(BlockTags.LOGS) ? " (a log)" : "");
    }

    private static String name(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }
}
