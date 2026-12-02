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
 * <p>The basilisk's box, reaching up to its posed head ({@link Head}) and swept along the lane, may touch only open air and
 * basilisk foliage ({@link #FOLIAGE}) that it may break ({@link MobGriefing}), no more than an allowance of foliage along the
 * path, and the ground under it must be a safe landing ({@link TerrainProbe#isUnsafeLanding}). Sight to the target passes
 * through tagged foliage within the same allowance.
 */
public final class LungeLane {
    /** Soft foliage a basilisk breaks through: its lunge breaks what its body touches, and walking it chews a way through. */
    public static final TagKey<Block> FOLIAGE = TagKey.create(Registries.BLOCK, VerdantDeep.id("basilisk_foliage"));
    /** A move that meets something it may not go through is tried again this long, so the body stops closer to it. */
    private static final double SHORT_MOVE = 0.5D;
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

    /**
     * How far above the body's box the posed head reaches along a lane: {@code lift} blocks at the start, coming down evenly to
     * nothing over the first {@code over} blocks, as a strike brings the raised head down onto its target. The lane's box
     * reaches up to the head, so the head and the neck under it go only where the body may.
     */
    public record Head(double lift, double over) {
        public static final Head DOWN = new Head(0.0D, 1.0D);

        /** The head held at this lift for the whole lane: one tick of the dash, which checks the head where it is. */
        public static Head held(double lift) {
            return new Head(lift, Double.POSITIVE_INFINITY);
        }

        double at(double along) {
            return lift <= 0.0D ? 0.0D : lift * Math.max(0.0D, 1.0D - along / over);
        }
    }

    /** One move checked but not yet taken: the foliage it would touch, or what stops it. */
    private record Move(AABB end, List<BlockPos> touched, double plowed, Stop stop, @Nullable BlockPos blocker) {}

    private LungeLane() {}

    /**
     * Sweeps the basilisk's box from where it stands {@code length} blocks along the flat unit vector {@code dir}, in moves of
     * {@code move} blocks, each checked the way Entity.move will make it: up by {@code rise} first, then along the longer
     * horizontal axis, then the shorter. So a diagonal dash is checked along the corner its body really cuts, and nothing it
     * collides with is left for vanilla's step-up to climb (this mob steps 5 to 8.75 blocks). Each move's box reaches up to
     * the head where it is at the start of that move.
     *
     * @param move             blocks the body moves per tick
     * @param rise             blocks the body rises this tick before it moves sideways (the dash's opening hop)
     * @param head             how far above the body the posed head reaches along the lane
     * @param foliageAllowance blocks of foliage the lane may go through, along its path
     */
    public static Trace trace(Basilisk basilisk, Vec3 dir, double length, double move, double rise, Head head, double foliageAllowance) {
        AABB box = basilisk.getBoundingBox();
        AABB body = new AABB(box.minX, Math.min(box.minY + STEP_UP, box.maxY), box.minZ, box.maxX, box.maxY + Math.max(0.0D, rise), box.maxZ);
        Sweep sweep = new Sweep(basilisk, dir);
        double clear = 0.0D;
        double depth = 0.0D;
        while (clear < length - 1.0E-6D) {
            double m = Math.min(move, length - clear);
            AABB at = body.setMaxY(body.maxY + head.at(clear));
            Move next = sweep.check(at, m, clear + m, depth, foliageAllowance);
            if (next.stop() != Stop.NONE && m > SHORT_MOVE + 1.0E-6D) {
                Move shorter = sweep.check(at, SHORT_MOVE, clear + SHORT_MOVE, depth, foliageAllowance);
                if (shorter.stop() == Stop.NONE) {
                    sweep.take(shorter);
                    clear += SHORT_MOVE;
                    depth += shorter.plowed();
                }
            }
            if (next.stop() != Stop.NONE) return new Trace(clear, sweep.foliage, depth, next.stop(), next.blocker());
            sweep.take(next);
            clear += m;
            depth += next.plowed();
            body = body.move(dir.x * m, 0.0D, dir.z * m);
        }
        return new Trace(clear, sweep.foliage, depth, Stop.NONE, null);
    }

    /** The checks one trace shares: what it has accepted so far, and MobGriefing asked once for the mob. */
    private static final class Sweep {
        private final Basilisk basilisk;
        private final Level level;
        private final Vec3 dir;
        private final CollisionContext context;
        private final boolean mayGrief;
        private final int maxDrop;
        final List<BlockPos> foliage = new ArrayList<>();
        private final LongOpenHashSet taken = new LongOpenHashSet();

        Sweep(Basilisk basilisk, Vec3 dir) {
            this.basilisk = basilisk;
            this.level = basilisk.level();
            this.dir = dir;
            this.context = CollisionContext.of(basilisk);
            this.mayGrief = level instanceof ServerLevel server && MobGriefing.get().mayGrief(server, basilisk);
            this.maxDrop = basilisk.getMaxFallDistance();
        }

        /** One move of {@code m} blocks from {@code from}, ending {@code along} blocks down the lane; nothing is kept. */
        Move check(AABB from, double m, double along, double depth, double foliageAllowance) {
            double mx = dir.x * m, mz = dir.z * m;
            // Entity.collideWithShapes moves along the longer horizontal axis first. Each leg is shorter than the box is wide
            // (a move is at most a block; the smallest basilisk is 1.8 wide), so the box at each leg's end covers the leg.
            AABB corner = Math.abs(mx) >= Math.abs(mz) ? from.move(mx, 0.0D, 0.0D) : from.move(0.0D, 0.0D, mz);
            AABB end = from.move(mx, 0.0D, mz);
            List<BlockPos> touched = new ArrayList<>();
            LongOpenHashSet seen = new LongOpenHashSet();
            for (AABB box : new AABB[] {corner, end}) {
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
                for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX - 1.0E-7D); x++) {
                    for (int y = Mth.floor(box.minY); y <= Mth.floor(box.maxY - 1.0E-7D); y++) {
                        for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ - 1.0E-7D); z++) {
                            long key = BlockPos.asLong(x, y, z);
                            if (taken.contains(key) || seen.contains(key)) continue;
                            pos.set(x, y, z);
                            BlockState state = level.getBlockState(pos);
                            VoxelShape shape = state.getCollisionShape(level, pos, context);
                            if (shape.isEmpty() || !touches(shape, pos, box)) continue;
                            seen.add(key);
                            if (!state.is(FOLIAGE)) return new Move(end, touched, 0.0D, Stop.SOLID, pos.immutable());
                            if (!mayGrief || !MobGriefing.get().mayBreak(basilisk, pos.immutable(), state)) {
                                return new Move(end, touched, 0.0D, Stop.FORBIDDEN, pos.immutable());
                            }
                            touched.add(pos.immutable());
                        }
                    }
                }
            }
            double plowed = plowed(foliage, touched, corner, end, dir, front(from, dir), front(end, dir));
            if (depth + plowed > foliageAllowance + 1.0E-6D) {
                return new Move(end, touched, plowed, Stop.DENSE, touched.isEmpty() ? null : touched.getFirst());
            }
            if (TerrainProbe.isUnsafeLanding(level, basilisk.getX() + dir.x * along, basilisk.getY(), basilisk.getZ() + dir.z * along, maxDrop)) {
                return new Move(end, touched, plowed, Stop.UNSAFE, null);
            }
            return new Move(end, touched, plowed, Stop.NONE, null);
        }

        void take(Move move) {
            for (BlockPos pos : move.touched()) {
                if (taken.add(pos.asLong())) foliage.add(pos);
            }
        }
    }

    /** How far the box reaches along the flat unit vector {@code dir}. */
    private static double front(AABB box, Vec3 dir) {
        return (dir.x > 0.0D ? box.maxX : box.minX) * dir.x + (dir.z > 0.0D ? box.maxZ : box.minZ) * dir.z;
    }

    /**
     * How much of the front's advance from {@code from} to {@code to} (measured along {@code dir}) lies within foliage the box
     * touches on this move: the length of path on which the body pushes through leaves, whatever its size, ignoring leaves it
     * only brushes along its sides. Leaves taken on earlier moves still count while the front is inside them.
     */
    private static double plowed(List<BlockPos> taken, List<BlockPos> touched, AABB corner, AABB end, Vec3 dir, double from, double to) {
        int size = taken.size() + touched.size();
        double[] lo = new double[size];
        double[] hi = new double[size];
        int n = 0;
        for (int i = 0; i < size; i++) {
            BlockPos pos = i < taken.size() ? taken.get(i) : touched.get(i - taken.size());
            if (!corner.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)
                && !end.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)) continue;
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
}
