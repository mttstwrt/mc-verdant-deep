package dev.syrval.verdantdeep.basilisk.entity.ai;

import java.util.Arrays;

import dev.syrval.verdantdeep.basilisk.BasiliskTuning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskSize;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The basilisk's fighting plan, shared by BasiliskStalkGoal (circling between combat bursts) and BasiliskAttackGoal (the bursts
 * and the retreats after them): when the next burst is due, whether the target has walked up on it, which way and how wide it
 * circles, and where it goes to circle, to retreat or to strike from. Server-side state owned by one basilisk; not saved, so a
 * reloaded basilisk starts a fresh fight.
 *
 * <p>Points are picked from a handful of candidates. None is near a drop (TerrainProbe.isNearEdge), and with the COVER dial up
 * the ones the target cannot see are preferred, so between strikes it lurks behind trunks and bushes where there are any.
 */
public final class BasiliskTactics {
    /** Blocks of arc advanced round the target per circling step. */
    private static final double CIRCLE_ARC = 5.0D;
    private static final double[] CIRCLE_STEPS = {1.0D, 0.5D, 1.6D};
    private static final double[] CIRCLE_RADIUS_OFFSETS = {0.0D, -3.0D, 3.0D};
    /** Radians off straight away from the target that a retreat may take. */
    private static final double[] RETREAT_BEARINGS = {0.0D, 0.5D, -0.5D, 1.0D, -1.0D, 1.5D, -1.5D};
    /** Radians off the current bearing from which a strike may be lined up. */
    private static final double[] STRIKE_BEARINGS = {0.0D, 0.4D, -0.4D, 0.8D, -0.8D};
    /** Score a spot fully out of the target's sight gains, times the COVER dial. */
    private static final double COVER_SCORE = 4.0D;
    /** Blocks above and below the reference height in which a picked spot is put on the ground. */
    private static final int GROUND_SEARCH_UP = 3;
    /** Ticks between the target's remembered positions; WALK_UP_SAMPLES of them cover how far back a walk-up is judged. */
    private static final int WALK_UP_SAMPLE_TICKS = 5;
    private static final int WALK_UP_SAMPLES = 2;
    /** Blocks the target must have come nearer over that time to have walked up. A sneaking player covers about 0.6. */
    private static final double WALK_UP_CLOSING = 0.4D;

    private final Basilisk basilisk;
    private int nextBurstAt;
    private int biteReadyAt;
    private boolean clockwise;
    private double circleRadius;
    /** The target's positions at the last few samples, oldest first; nulls until filled. */
    private final Vec3[] targetTrail = new Vec3[WALK_UP_SAMPLES + 1];

    public BasiliskTactics(Basilisk basilisk) {
        this.basilisk = basilisk;
    }

    /** Arm on acquisition because the attack goal can run before the first stalk tick. */
    public void engage() {
        nextBurstAt = Math.max(nextBurstAt, basilisk.tickCount + BasiliskTuning.get().ticks(Dial.FIRST_LUNGE_DELAY));
        circleRadius = BasiliskTuning.get().between(Dial.CIRCLE_MIN, Dial.CIRCLE_MAX, basilisk.getRandom()) * reach();
        clockwise = basilisk.getRandom().nextBoolean();
        Arrays.fill(targetTrail, null);
    }

    /** Server side, every tick while it has a target: remembers where the target was, for walkedUp. */
    public void observe(LivingEntity target) {
        if (basilisk.tickCount % WALK_UP_SAMPLE_TICKS != 0) return;
        System.arraycopy(targetTrail, 1, targetTrail, 0, WALK_UP_SAMPLES);
        targetTrail[WALK_UP_SAMPLES] = target.position();
    }

    /** The oldest remembered target position: half a second back, or less just after a new target is acquired. */
    @Nullable
    private Vec3 oldestSample() {
        for (Vec3 sample : targetTrail) {
            if (sample != null) return sample;
        }
        return null;
    }

    public boolean burstDue() {
        return basilisk.tickCount >= nextBurstAt;
    }

    /** Ticks until the next combat burst is due; 0 or less when due. */
    public int ticksToBurst() {
        return nextBurstAt - basilisk.tickCount;
    }

    /** A combat burst is over: wait the strike interval before the next. */
    public void burstEnded() {
        nextBurstAt = basilisk.tickCount + BasiliskTuning.get().ticksBetween(Dial.STRIKE_INTERVAL_MIN, Dial.STRIKE_INTERVAL_MAX, basilisk.getRandom());
    }

    public boolean biteReady() {
        return basilisk.tickCount >= biteReadyAt;
    }

    public void bit() {
        biteReadyAt = basilisk.tickCount + BasiliskTuning.get().ticks(Dial.BITE_COOLDOWN);
    }

    /** ENGAGE_RANGE for its size. */
    public double engageRange() {
        return BasiliskTuning.get().get(Dial.ENGAGE_RANGE) * reach();
    }

    /**
     * Whether the target has walked up on it: it is within engageRange and has come nearer by its own moves over the last
     * half second or so (less just after the target was acquired). Measured from where the basilisk is now, so the basilisk's own moves do not count.
     */
    public boolean walkedUp(LivingEntity target) {
        Vec3 before = oldestSample();
        if (before == null || basilisk.distanceTo(target) > engageRange()) return false;
        return basilisk.position().distanceTo(before) - basilisk.position().distanceTo(target.position()) >= WALK_UP_CLOSING;
    }

    public void reverse() {
        clockwise = !clockwise;
    }

    /** Nearest and farthest it circles, for its size. */
    public double circleMin() {
        BasiliskTuning tuning = BasiliskTuning.get();
        return Math.min(tuning.get(Dial.CIRCLE_MIN), tuning.get(Dial.CIRCLE_MAX)) * reach();
    }

    public double circleMax() {
        BasiliskTuning tuning = BasiliskTuning.get();
        return Math.max(tuning.get(Dial.CIRCLE_MIN), tuning.get(Dial.CIRCLE_MAX)) * reach();
    }

    public double retreatDistance() {
        return BasiliskTuning.get().get(Dial.RETREAT_DISTANCE) * reach();
    }

    /** The next spot round the ring: a step ahead in the way it is going, the ring's radius kept, out of sight if it can be. */
    @Nullable
    public Vec3 circlePoint(LivingEntity target) {
        double bearing = bearing(target);
        double cover = BasiliskTuning.get().get(Dial.COVER);
        Vec3 best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        double sign = clockwise ? 1.0D : -1.0D;
        double min = circleMin();
        double max = circleMax();
        for (double step : CIRCLE_STEPS) {
            for (double offset : CIRCLE_RADIUS_OFFSETS) {
                double radius = Math.clamp(circleRadius + offset, min, max);
                Vec3 p = pointAround(target, bearing + sign * step * CIRCLE_ARC / radius, radius);
                if (TerrainProbe.isNearEdge(basilisk.level(), p.x, p.y, p.z)) continue;
                double score = -Math.abs(radius - circleRadius) * 0.3D - Math.abs(step - 1.0D)
                    + (cover > 0.0D && hiddenFrom(target, p) ? cover * COVER_SCORE : 0.0D) + basilisk.getRandom().nextDouble() * 0.5D;
                if (score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
        }
        return best;
    }

    /** Where to retreat to: retreatDistance from the target, about straight away, out of sight if it can be. */
    @Nullable
    public Vec3 retreatPoint(LivingEntity target) {
        double bearing = bearing(target);
        double cover = BasiliskTuning.get().get(Dial.COVER);
        double radius = retreatDistance() + 1.5D; // aim a little past it, so it is passed while still moving
        Vec3 best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (double offset : RETREAT_BEARINGS) {
            Vec3 p = pointAround(target, bearing + offset, radius);
            if (TerrainProbe.isNearEdge(basilisk.level(), p.x, p.y, p.z)) continue;
            double score = -Math.abs(offset) * 1.5D + (hiddenFrom(target, p) ? cover * COVER_SCORE : 0.0D);
            if (score > bestScore) {
                bestScore = score;
                best = p;
            }
        }
        return best;
    }

    /**
     * A spot at {@code radius} from the target, near the current bearing, from which the target can be seen to lunge at: in the
     * open, or through as much foliage as a lunge may break (LungeLane), so it can strike from inside a bush.
     */
    @Nullable
    public Vec3 strikePoint(LivingEntity target, double radius) {
        double bearing = bearing(target);
        double foliage = BasiliskTuning.get().get(Dial.LUNGE_FOLIAGE);
        for (double offset : STRIKE_BEARINGS) {
            Vec3 p = pointAround(target, bearing + offset, radius);
            if (!TerrainProbe.isNearEdge(basilisk.level(), p.x, p.y, p.z)
                && LungeLane.sees(basilisk, p.add(0.0D, basilisk.getEyeHeight(), 0.0D), target, foliage)) return p;
        }
        return null;
    }

    /** Radians, from the target to us. */
    public double bearing(LivingEntity target) {
        return Math.atan2(basilisk.getZ() - target.getZ(), basilisk.getX() - target.getX());
    }

    /** A spot round the target, on the ground there if there is ground near the lower of the two heights. */
    public Vec3 pointAround(LivingEntity target, double bearing, double radius) {
        double x = target.getX() + Math.cos(bearing) * radius;
        double z = target.getZ() + Math.sin(bearing) * radius;
        double y = Math.min(basilisk.getY(), target.getY());
        double ground = TerrainProbe.groundY(basilisk.level(), x, y + GROUND_SEARCH_UP, z, 2 * GROUND_SEARCH_UP);
        return new Vec3(x, Double.isNaN(ground) ? y : ground, z);
    }

    private double reach() {
        return BasiliskSize.reachMultiplier(basilisk.getScale());
    }

    /** Whether something solid stands between the target's eyes and where the head would be at {@code p}. */
    private boolean hiddenFrom(LivingEntity target, Vec3 p) {
        Level level = basilisk.level();
        Vec3 head = p.add(0.0D, basilisk.getBbHeight() * 0.5D, 0.0D);
        return level.clip(new ClipContext(target.getEyePosition(), head, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target))
            .getType() != HitResult.Type.MISS;
    }
}
