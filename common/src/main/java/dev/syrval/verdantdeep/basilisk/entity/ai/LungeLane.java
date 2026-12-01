package dev.syrval.verdantdeep.basilisk.entity.ai;

import java.util.ArrayList;
import java.util.List;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.MobGriefing;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The one obstruction rule for a lunge. BasiliskAttackGoal uses it to choose a lane, to keep sight through the wind-up, and on
 * every tick of the dash to recheck the path the body is about to sweep, so an obstacle that appears after the lane was chosen
 * still stops it.
 *
 * <p>The basilisk's box, swept along the lane, may touch only open air and basilisk foliage ({@link #FOLIAGE}) that it may
 * break ({@link MobGriefing}), no more than an allowance of foliage along the path, and the ground under it must be a safe
 * landing ({@link TerrainProbe#isUnsafeLanding}). Sight to the target passes through tagged foliage within the same allowance.
 */
public final class LungeLane {
    /** Soft foliage a basilisk breaks through: its lunge breaks what its body touches, and walking it chews a way through. */
    public static final TagKey<Block> FOLIAGE = TagKey.create(Registries.BLOCK, VerdantDeep.id("basilisk_foliage"));
    /** Blocks between sampled positions of the swept box. */
    private static final double STEP = 0.5D;
    /** The swept box's bottom is raised this much, so slabs, carpets and snow layers that it steps onto do not stop it. */
    private static final double STEP_UP = 0.5D;
    /** Vanilla's line-of-sight limit (LivingEntity.hasLineOfSight). */
    private static final double SIGHT_RANGE = 128.0D;

    /** What ended a lane early. */
    public enum Stop {
        /** It ran its full length. */
        NONE,
        /** A block that is not basilisk foliage. */
        SOLID,
        /** Foliage it may not break: mobGriefing is off or the loader vetoed this block. */
        FORBIDDEN,
        /** More foliage than the allowance left. */
        DENSE,
        /** No floor within its safe drop, or lava, ahead. */
        UNSAFE
    }

    /**
     * @param clear        how far the box can go along the lane before something stops it
     * @param foliage      the foliage blocks the box touches within {@code clear}
     * @param foliageDepth blocks of travel within {@code clear} during which the front of the box was in foliage
     * @param stop         what ended the lane early
     * @param blocker      the block that stopped it, if one did
     */
    public record Trace(double clear, List<BlockPos> foliage, double foliageDepth, Stop stop, @Nullable BlockPos blocker) {}

    private LungeLane() {}

    /**
     * Sweeps the basilisk's box from where it stands {@code length} blocks along the flat unit vector {@code dir}.
     * @param foliageAllowance blocks of foliage the lane may go through, along its path
     */
    public static Trace trace(Basilisk basilisk, Vec3 dir, double length, double foliageAllowance) {
        Level level = basilisk.level();
        AABB box0 = basilisk.getBoundingBox();
        AABB start = new AABB(box0.minX, Math.min(box0.minY + STEP_UP, box0.maxY), box0.minZ, box0.maxX, box0.maxY, box0.maxZ);
        CollisionContext context = CollisionContext.of(basilisk);
        Griefing griefing = new Griefing(basilisk);
        LongOpenHashSet classified = new LongOpenHashSet();
        List<BlockPos> foliage = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int maxDrop = basilisk.getMaxFallDistance();
        double clear = 0.0D;
        double depth = 0.0D;
        int steps = (int) Math.ceil(length / STEP - 1.0E-6D);
        double front = front(start, dir);
        for (int k = 1; k <= steps; k++) {
            double d = Math.min(k * STEP, length);
            AABB box = start.move(dir.x * d, 0.0D, dir.z * d);
            int found = foliage.size();
            for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX - 1.0E-7D); x++) {
                for (int y = Mth.floor(box.minY); y <= Mth.floor(box.maxY - 1.0E-7D); y++) {
                    for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ - 1.0E-7D); z++) {
                        long key = BlockPos.asLong(x, y, z);
                        if (classified.contains(key)) continue;
                        pos.set(x, y, z);
                        BlockState state = level.getBlockState(pos);
                        VoxelShape shape = state.getCollisionShape(level, pos, context);
                        if (shape.isEmpty()) {
                            classified.add(key);
                            continue;
                        }
                        if (!touches(shape, pos, box)) continue; // a partial shape may still be reached further on
                        classified.add(key);
                        if (!state.is(FOLIAGE)) return new Trace(clear, foliage, depth, Stop.SOLID, pos.immutable());
                        if (!griefing.mayBreak(pos, state)) return new Trace(clear, foliage, depth, Stop.FORBIDDEN, pos.immutable());
                        foliage.add(pos.immutable());
                    }
                }
            }
            double nextFront = front(box, dir);
            double plowed = plowed(foliage, box, dir, front, nextFront);
            if (plowed > 0.0D) {
                if (depth + plowed > foliageAllowance + 1.0E-6D) {
                    BlockPos first = foliage.get(Math.min(found, foliage.size() - 1));
                    foliage.subList(found, foliage.size()).clear();
                    return new Trace(clear, foliage, depth, Stop.DENSE, first);
                }
                depth += plowed;
            }
            if (TerrainProbe.isUnsafeLanding(level, basilisk.getX() + dir.x * d, basilisk.getY(), basilisk.getZ() + dir.z * d, maxDrop)) {
                foliage.subList(found, foliage.size()).clear();
                return new Trace(clear, foliage, depth, Stop.UNSAFE, null);
            }
            clear = d;
            front = nextFront;
        }
        return new Trace(clear, foliage, depth, Stop.NONE, null);
    }

    /** How far the box reaches along the flat unit vector {@code dir}. */
    private static double front(AABB box, Vec3 dir) {
        return (dir.x > 0.0D ? box.maxX : box.minX) * dir.x + (dir.z > 0.0D ? box.maxZ : box.minZ) * dir.z;
    }

    /**
     * How much of the front's advance from {@code from} to {@code to} (measured along {@code dir}) lies within foliage the box
     * touches: the length of path on which the body pushes through leaves, whatever its size, ignoring leaves it only brushes
     * along its sides.
     */
    private static double plowed(List<BlockPos> foliage, AABB box, Vec3 dir, double from, double to) {
        double[] lo = new double[foliage.size()];
        double[] hi = new double[foliage.size()];
        int n = 0;
        for (BlockPos pos : foliage) {
            if (!box.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)) continue;
            double base = pos.getX() * dir.x + pos.getZ() * dir.z;
            double a = Math.max(from, base + Math.min(0.0D, dir.x) + Math.min(0.0D, dir.z));
            double b = Math.min(to, base + Math.max(0.0D, dir.x) + Math.max(0.0D, dir.z));
            if (a < b) {
                lo[n] = a;
                hi[n] = b;
                n++;
            }
        }
        double length = 0.0D, reached = Double.NEGATIVE_INFINITY;
        for (int done = 0; done < n; done++) { // union of the intervals, smallest start first; n is a handful
            int next = -1;
            for (int i = 0; i < n; i++) if (lo[i] != Double.MAX_VALUE && (next < 0 || lo[i] < lo[next])) next = i;
            double a = Math.max(lo[next], reached);
            if (hi[next] > a) length += hi[next] - a;
            reached = Math.max(reached, hi[next]);
            lo[next] = Double.MAX_VALUE;
        }
        return length;
    }

    /**
     * Like LivingEntity.hasLineOfSight from {@code eye} to the target's eyes, except that up to {@code foliageAllowance} blocks of
     * basilisk foliage do not block it. Whether the foliage may be broken is the lane's question, not sight's.
     */
    public static boolean sees(Basilisk basilisk, Vec3 eye, LivingEntity target, double foliageAllowance) {
        Vec3 to = new Vec3(target.getX(), target.getEyeY(), target.getZ());
        if (to.distanceToSqr(eye) > SIGHT_RANGE * SIGHT_RANGE) return false;
        Level level = basilisk.level();
        int[] foliage = {0};
        return BlockGetter.traverseBlocks(eye, to, CollisionContext.of(basilisk), (context, pos) -> {
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos, context);
            if (shape.isEmpty() || shape.clip(eye, to, pos) == null) return null;
            if (state.is(FOLIAGE) && ++foliage[0] <= foliageAllowance) return null;
            return Boolean.FALSE;
        }, context -> Boolean.TRUE);
    }

    private static boolean touches(VoxelShape shape, BlockPos pos, AABB box) {
        for (AABB part : shape.toAabbs()) {
            if (part.move(pos).intersects(box)) return true;
        }
        return false;
    }

    /** MobGriefing asked once per trace for the mob, then per foliage block. */
    private static final class Griefing {
        private final Basilisk basilisk;
        private final boolean allowed;

        Griefing(Basilisk basilisk) {
            this.basilisk = basilisk;
            this.allowed = basilisk.level() instanceof ServerLevel server && MobGriefing.get().mayGrief(server, basilisk);
        }

        boolean mayBreak(BlockPos pos, BlockState state) {
            return allowed && MobGriefing.get().mayBreak(basilisk, pos.immutable(), state);
        }
    }
}
