package dev.syrval.verdantdeep.basilisk.entity.ai;

import java.util.EnumSet;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.BasiliskEntities;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskPhase;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskPose;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskSize;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The basilisk's combat bursts and the retreats after them: a fast lunge-and-bite predator that hangs back, then closes in
 * for a quick run of strikes and gets out, rather than a heavy hitter that stays in melee. A burst starts when BasiliskTactics'
 * clock says one is due (FIRST_LUNGE_DELAY after noticing, then the STRIKE_INTERVAL dials after each burst), or at once when
 * the target walks up within ENGAGE_RANGE (BasiliskTactics#walkedUp). In a burst it closes in and makes up to BURST_STRIKES lunges or
 * bites, starting none after BURST_TIME from the first, then retreats; between bursts BasiliskStalkGoal circles.
 *
 *   LUNGE   strike due, target LUNGE_MIN_RANGE..LUNGE_MAX_RANGE away on a straight lane that LungeLane allows (open, or
 *           through a little foliage): telegraph (REAR, or COIL where the raised head has no room) that rises, holds for
 *           LUNGE_HOLD and locks its aim, then a ~7 block dash (STRIKE) along the ground while the head comes down from the
 *           wind-up onto the target. It breaks the foliage its body and head touch and hits once for 1.5x attack_damage
 *           plus knockback, then a RECOVERY (RECOVER) where it is slowed and exposed: the punish window.
 *   BITE    target within BITE_RANGE (it came too close) and the BITE_COOLDOWN is over: a very short, low draw of the head
 *           (BITE), then one snap (STRIKE) for attack_damage with Poison as a side effect.
 *   RETREAT after either attack, or when the target comes too close and it cannot snap: run to RETREAT_DISTANCE from
 *           the target, out of its sight if it can, within RETREAT_TIME. Then the stalk goal circles again.
 *
 * Counterplay: the aim locks a few ticks before the dash, so changing direction makes it miss; a shield blocks
 * the hit and the poison; a lunge that would land in lava, an abyss or a wall is not started, and the dash stops short of
 * one that appears after it was.
 *
 * NAGA: roughly NagaMovementPattern's INTIMIDATE -> CHARGE -> DAZE, with an aimed dash instead of a
 * path-following charge, so the pathfinder losing track cannot dodge it.
 */
public class BasiliskAttackGoal extends Goal {
    // --- bite
    private static final double BITE_RANGE = 3.0D;          // base blocks from the basilisk to the target (at scale 1)
    private static final double BITE_RANGE_PER_SCALE = 0.8D; // added per scale unit above 1: the hitbox is that much wider
    private static final double LUNGE_MIN_GAP = 1.0D;       // lunge starts this far beyond bite range
    private static final double BITE_HIT_LENIENCY = 0.8D;   // extra reach at the moment the bite lands
    private static final int BITE_WINDUP_TICKS = 5;
    private static final int BITE_HOLD_TICKS = 4;           // how long the open-jaw phase stays up after the bite
    private static final int BITE_SNAP_TICKS = 3;           // the head's draw-back is released over this many ticks
    // --- lunge
    private static final double LUNGE_MAX_RANGE = 9.0D;     // x BasiliskSize.reachMultiplier
    private static final double LUNGE_MAX_Y_DIFF = 1.5D;    // the target may stand this much higher or lower; the dash follows the ground
    private static final int LUNGE_RISE_REAR_TICKS = 10;    // until the raised pose is up (Basilisk REAR_RISE); then LUNGE_HOLD
    private static final int LUNGE_RISE_COIL_TICKS = 5;     // no room for the raised head: until it is drawn back (Basilisk CURL_RISE)
    private static final int LUNGE_AIM_LOCK_TICKS = 3;
    public static final double LUNGE_SPEED = 1.0D;          // blocks per tick during the dash; Basilisk aims the head's dive by it
    private static final double LUNGE_MAX_DISTANCE = 7.0D;  // blocks covered by a full dash, x BasiliskSize.reachMultiplier
    private static final double LUNGE_HIT_REACH = 0.45D;    // the body's box hits what comes this close to it
    private static final float LUNGE_DAMAGE_MULTIPLIER = 1.5F;
    private static final double LUNGE_KNOCKBACK = 0.8D;
    private static final int LUNGE_RECOVER_TICKS = 20;
    private static final double LUNGE_RECOVER_SPEED_SCALE = 0.25D; // residual momentum kept each tick while recovering
    // --- burst
    private static final int CLOSE_IN_TICKS = 100;        // longest it closes in before a burst's first strike
    private static final int CLOSE_IN_LOST_TICKS = 20;    // the target out of its sight this long ends a burst
    private static final double CLOSE_IN_SPEED = 1.2D;    // times its engaged speed
    private static final int CLOSE_IN_LANE_TICKS = 20;    // looking for a lunge lane this long, it goes straight in to bite
    // --- retreat: distance, time and speed are the RETREAT dials
    private static final int REPATH_TICKS = 6;

    /** CLOSE_IN: in a burst, moving to strike or waiting out a bite's snap. */
    public enum Step { CLOSE_IN, BITE_WINDUP, LUNGE_WINDUP, LUNGE, RECOVER, RETREAT, DONE }

    private final Basilisk basilisk;
    private Step step = Step.DONE;
    private int ticks;
    // The burst in progress: strikes it may still start, and when it may start none (-1 until its first strike).
    private boolean inBurst;
    private int strikesLeft;
    private int burstEndsAt = -1;
    private int closeInUntil;
    private int unseenTicks;
    private int windup;
    private int lungeTicks;
    private int retreatTicks;
    private boolean hitLanded;
    private int windupTargetId;
    private Vec3 aim;
    private Vec3 lungeDir = Vec3.ZERO;
    private double foliageLeft;     // blocks of foliage this dash may still go through
    private int foliageBroken;
    private boolean stoppedShort;   // the dash met something it may not go through
    private LungeLane.Stop endedBy = LungeLane.Stop.NONE;
    private BlockPos endedAt;

    public BasiliskAttackGoal(Basilisk basilisk) {
        this.basilisk = basilisk;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        LivingEntity t = basilisk.getTarget();
        if (t == null || !t.isAlive() || basilisk.isGroggy() || basilisk.getPhase() != BasiliskPhase.IDLE) return false;
        BasiliskTactics tactics = basilisk.tactics();
        return (tactics.burstDue() || tactics.walkedUp(t)) && canStrikeAt(t);
    }

    /** It can see the target, through as much foliage as a lunge may break. */
    private boolean canStrikeAt(LivingEntity t) {
        return LungeLane.sees(basilisk, basilisk.getEyePosition(), t, foliageAllowance());
    }

    private boolean canBite(LivingEntity t) {
        return basilisk.distanceTo(t) <= biteRange() && basilisk.tactics().biteReady()
            && Math.abs(t.getY() - basilisk.getY()) <= 2.5D && basilisk.hasLineOfSight(t);
    }

    /**
     * The wind-up a lunge at the target would start from, or null if it cannot lunge now. Raised (REAR) when the raised head has
     * room where it stands and the lane lets the head come down from that height; otherwise low (COIL) when the lane lets the
     * low head through.
     */
    @Nullable
    private BasiliskPhase lungePose(LivingEntity t) {
        double d = basilisk.distanceTo(t);
        if (d < lungeMinRange() || d > lungeMaxRange() || Math.abs(t.getY() - basilisk.getY()) > LUNGE_MAX_Y_DIFF) return null;
        double foliage = foliageAllowance();
        if (!LungeLane.sees(basilisk, basilisk.getEyePosition(), t, foliage)) return null;
        Vec3 dir = flatDirection(basilisk.position(), t.position());
        if (dir == null) return null;
        double length = Math.min(d + 0.5D, lungeMaxDistance());
        double fall = strikeTicks(d, t) * LUNGE_SPEED;
        if (TerrainProbe.hasHeadroom(basilisk.level(), basilisk, basilisk.getBbHeight() + headLift(BasiliskPhase.REAR))
            && laneAllows(dir, length, new LungeLane.Head(headLift(BasiliskPhase.REAR), fall), foliage)) return BasiliskPhase.REAR;
        return laneAllows(dir, length, new LungeLane.Head(headLift(BasiliskPhase.COIL), fall), foliage) ? BasiliskPhase.COIL : null;
    }

    private boolean laneAllows(Vec3 dir, double length, LungeLane.Head head, double foliage) {
        return LungeLane.trace(basilisk, dir, length, LUNGE_SPEED, 0.0D, head, foliage).stop() == LungeLane.Stop.NONE;
    }

    /** How far above the body's box a wind-up pose holds the head, in blocks. */
    private double headLift(BasiliskPhase pose) {
        return BasiliskPose.raise(BasiliskPose.ease(pose.rearTarget())) * basilisk.getScale();
    }

    /**
     * Ticks the head takes to come down in a dash at a target this far away: until the body, moving LUNGE_SPEED a tick, comes
     * within hitting reach of it. So the head arrives with the hit.
     */
    private int strikeTicks(double flatDistance, LivingEntity t) {
        double gap = 0.5D * basilisk.getBbWidth() + LUNGE_HIT_REACH + 0.5D * t.getBbWidth();
        int ticks = (int) Math.round((flatDistance - gap) / LUNGE_SPEED);
        return Math.max(1, Math.min(ticks, lungeTicksFor(flatDistance, lungeMaxDistance())));
    }

    @Override
    public boolean canContinueToUse() {
        return step != Step.DONE;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true; // our timers count ticks
    }

    @Override
    public void start() {
        LivingEntity t = basilisk.getTarget();
        if (t == null) {
            step = Step.DONE;
            return;
        }
        beginBurst(t);
    }

    @Override
    public void stop() {
        if (inBurst) endBurst();
        step = Step.DONE;
        basilisk.setPhase(BasiliskPhase.IDLE);
        basilisk.getNavigation().stop();
    }

    /** What it is doing, for /abyss basilisk inspect. */
    public Step step() {
        return step;
    }

    /** The burst in progress, for /abyss basilisk inspect: strikes it may still start, and ticks left to start them. */
    public String burst() {
        if (!inBurst) return "none";
        int max = (int) Math.round(BasiliskTuning.get().get(Dial.BURST_STRIKES));
        String time = burstEndsAt < 0 ? "closing in" : String.format("%.1f s left", (burstEndsAt - basilisk.tickCount) / 20.0D);
        return (max - strikesLeft) + " of " + max + " strikes, " + time;
    }

    // ---------------------------------------------------------------- burst

    private void beginBurst(LivingEntity t) {
        BasiliskTuning tuning = BasiliskTuning.get();
        inBurst = true;
        strikesLeft = (int) Math.round(tuning.get(Dial.BURST_STRIKES));
        burstEndsAt = -1;
        closeInUntil = basilisk.tickCount + CLOSE_IN_TICKS;
        unseenTicks = 0;
        step = Step.CLOSE_IN;
        ticks = 0;
        basilisk.getNavigation().stop();
        VerdantDeep.LOGGER.debug("Basilisk {} starts a combat burst at {} blocks", basilisk.getId(),
            String.format("%.1f", basilisk.distanceTo(t)));
        nextStrike(t);
    }

    /** The next strike of the burst if one can start now; if the burst is spent, it ends. Otherwise it stays closing in. */
    private void nextStrike(LivingEntity t) {
        if (strikesLeft <= 0 || (burstEndsAt >= 0 && basilisk.tickCount >= burstEndsAt)) {
            endBurst();
            return;
        }
        if (canBite(t)) {
            beginBite();
            return;
        }
        BasiliskPhase pose = lungePose(t);
        if (pose != null) beginLungeWindup(t, pose);
    }

    private void countStrike() {
        strikesLeft--;
        if (burstEndsAt < 0) burstEndsAt = basilisk.tickCount + BasiliskTuning.get().ticks(Dial.BURST_TIME);
    }

    /** A strike is over: the next, or the end of the burst. */
    private void afterStrike() {
        step = Step.CLOSE_IN;
        ticks = 0;
        unseenTicks = 0;
        basilisk.getNavigation().stop();
        if (strikesLeft <= 0 || basilisk.tickCount >= burstEndsAt) endBurst();
    }

    /** Then it retreats, unless it never got a strike in: then it simply stalks on. */
    private void endBurst() {
        inBurst = false;
        basilisk.tactics().burstEnded();
        if (step == Step.DONE) return;
        if (burstEndsAt < 0) {
            step = Step.DONE;
        } else {
            beginRetreat();
        }
    }

    /**
     * Toward a spot to lunge from until a bite or a lunge can start; straight at the target to bite when there is no such spot,
     * or when a second there has brought no lane (the target stands in a dip, say, too far below for a lunge).
     */
    private void tickCloseIn(LivingEntity t) {
        if (basilisk.getPhase() == BasiliskPhase.STRIKE) {
            if (ticks < BITE_HOLD_TICKS) return; // a bite's open jaw
            basilisk.setPhase(BasiliskPhase.IDLE);
        }
        if (canStrikeAt(t)) {
            unseenTicks = 0;
        } else if (++unseenTicks > CLOSE_IN_LOST_TICKS) {
            endBurst();
            return;
        }
        if (burstEndsAt < 0 && basilisk.tickCount >= closeInUntil) {
            endBurst();
            return;
        }
        nextStrike(t);
        if (step != Step.CLOSE_IN) return;
        basilisk.getLookControl().setLookAt(t, 40.0F, 40.0F);
        if (ticks % REPATH_TICKS != 1) return;
        boolean lunging = ticks <= CLOSE_IN_LANE_TICKS && basilisk.distanceTo(t) > biteRange();
        Vec3 spot = lunging ? basilisk.tactics().strikePoint(t, strikeDistance(basilisk)) : null;
        double speed = CLOSE_IN_SPEED;
        if (spot == null || !BasiliskNavigation.walkTo(basilisk, spot, speed)) basilisk.getNavigation().moveTo(t, speed);
    }

    private void beginBite() {
        countStrike();
        basilisk.getNavigation().stop();
        ticks = 0;
        step = Step.BITE_WINDUP;
        windup = BITE_WINDUP_TICKS;
        basilisk.setPhase(BasiliskPhase.BITE);
    }

    private void beginLungeWindup(LivingEntity t, BasiliskPhase pose) {
        countStrike();
        basilisk.getNavigation().stop();
        ticks = 0;
        aim = null;
        hitLanded = false;
        windupTargetId = t.getId();
        step = Step.LUNGE_WINDUP;
        windup = (pose == BasiliskPhase.REAR ? LUNGE_RISE_REAR_TICKS : LUNGE_RISE_COIL_TICKS) + BasiliskTuning.get().ticks(Dial.LUNGE_HOLD);
        basilisk.setPhase(pose);
        basilisk.playSound(BasiliskEntities.SND_REAR.get(), 1.6F, 1.1F + basilisk.getRandom().nextFloat() * 0.2F);
    }

    @Override
    public void tick() {
        ticks++;
        LivingEntity t = basilisk.getTarget();
        if (t == null || !t.isAlive()) {
            if (step == Step.LUNGE) { beginRecover(); } else if (step != Step.RECOVER) { step = Step.DONE; }
        }
        switch (step) {
            case CLOSE_IN -> tickCloseIn(t);
            case BITE_WINDUP -> tickBiteWindup(t);
            case LUNGE_WINDUP -> tickLungeWindup(t);
            case LUNGE -> tickLunge(t);
            case RECOVER -> tickRecover();
            case RETREAT -> tickRetreat(t);
            default -> { }
        }
    }

    // ---------------------------------------------------------------- bite

    private void tickBiteWindup(LivingEntity t) {
        basilisk.getNavigation().stop();
        face(t);
        if (ticks < windup) return;
        basilisk.strike(BITE_SNAP_TICKS);
        basilisk.swing(InteractionHand.MAIN_HAND);
        basilisk.playSound(BasiliskEntities.SND_STRIKE.get(), 1.2F, 1.1F + basilisk.getRandom().nextFloat() * 0.2F);
        if (basilisk.distanceTo(t) <= biteRange() + BITE_HIT_LENIENCY && basilisk.hasLineOfSight(t)
            && basilisk.doHurtTarget(t)) { // a shield-blocked bite returns false, so blocking also blocks the poison
            basilisk.applyVenom(t);
        }
        basilisk.tactics().bit();
        afterStrike();
    }

    // ---------------------------------------------------------------- lunge

    private void tickLungeWindup(LivingEntity t) {
        if (t.getId() != windupTargetId || (aim == null && !LungeLane.sees(basilisk, basilisk.getEyePosition(), t, foliageAllowance()))) {
            basilisk.setPhase(BasiliskPhase.IDLE);
            afterStrike();
            return;
        }
        basilisk.getNavigation().stop();
        if (ticks < windup - LUNGE_AIM_LOCK_TICKS) {
            face(t);
        } else if (aim == null) {
            // Lock on with a little lead. Changing direction after this makes it miss.
            aim = t.position().add(t.getDeltaMovement().multiply(1.0D, 0.0D, 1.0D).scale(2.0D));
        }
        if (ticks >= windup) beginLunge(t);
    }

    private void beginLunge(LivingEntity t) {
        Vec3 from = basilisk.position();
        Vec3 to = aim != null ? aim : t.position();
        Vec3 dir = flatDirection(from, to);
        if (dir == null) dir = Vec3.directionFromRotation(0.0F, basilisk.getYRot());
        double dist = Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
        lungeTicks = lungeTicksFor(dist, lungeMaxDistance());

        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        basilisk.setYRot(yaw);
        basilisk.yBodyRot = yaw;
        basilisk.yHeadRot = yaw;

        lungeDir = dir;
        hitLanded = false;
        foliageLeft = foliageAllowance();
        foliageBroken = 0;
        stoppedShort = false;
        endedBy = LungeLane.Stop.NONE;
        endedAt = null;
        step = Step.LUNGE;
        ticks = 0;
        basilisk.strike(strikeTicks(dist, t));
        basilisk.setDeltaMovement(Vec3.ZERO);
        basilisk.playSound(BasiliskEntities.SND_STRIKE.get(), 1.4F, 0.95F + basilisk.getRandom().nextFloat() * 0.1F);
        tickLunge(t); // the first step of the dash moves this tick, checked like every other
    }

    /** Ticks of dash needed to cover a flat distance (target distance plus a little overshoot), capped at one full dash. */
    static int lungeTicksFor(double flatDistance, double maxDistance) {
        double reach = Math.min(Math.max(flatDistance + 0.5D, 1.0D), maxDistance);
        return (int) Math.ceil(reach / LUNGE_SPEED);
    }

    /**
     * One tick of the dash. The path this tick's move will sweep, up to the head where it is now, is checked first with the
     * rule that chose the lane: the foliage the body and head will touch is broken, and the move is cut short before anything
     * they may not go through. The move rises or drops with the ground the lane follows, so the dash takes inclines and floor
     * decoration in its stride instead of catching on them (vanilla steps a mob up only while it stands on the ground).
     */
    private void tickLunge(LivingEntity t) {
        Vec3 mv = basilisk.getDeltaMovement();
        double speed = hitLanded ? LUNGE_SPEED * 0.2D : LUNGE_SPEED;
        LungeLane.Trace path = LungeLane.trace(basilisk, lungeDir, speed, speed, Math.min(0.0D, mv.y),
            LungeLane.Head.held(basilisk.headLift()), foliageLeft);
        for (BlockPos pos : path.foliage()) basilisk.breakFoliage(pos);
        foliageBroken += path.foliage().size();
        foliageLeft -= path.foliageDepth();
        if (path.stop() != LungeLane.Stop.NONE) {
            stoppedShort = true;
            endedBy = path.stop();
            endedAt = path.blocker();
        }
        basilisk.setDeltaMovement(lungeDir.x * path.clear(), path.climb(), lungeDir.z * path.clear());
        basilisk.hasImpulse = true;

        if (!hitLanded && t != null && t.isAlive()
            && basilisk.getBoundingBox().inflate(LUNGE_HIT_REACH, 0.3D, LUNGE_HIT_REACH).intersects(t.getBoundingBox())) {
            basilisk.swing(InteractionHand.MAIN_HAND);
            basilisk.lungeHit(t, LUNGE_DAMAGE_MULTIPLIER, LUNGE_KNOCKBACK, lungeDir);
            hitLanded = true;
        }
        if (ticks >= lungeTicks || stoppedShort || basilisk.horizontalCollision || (hitLanded && ticks >= 2)) beginRecover();
    }

    private void beginRecover() {
        if (step == Step.LUNGE) {
            VerdantDeep.LOGGER.debug("Basilisk {} lunge ended after {} ticks: {}, stopped by {}{}, {} foliage blocks broken",
                basilisk.getId(), ticks, hitLanded ? "hit" : "missed", endedBy, endedAt == null ? "" : " at " + endedAt.toShortString(),
                foliageBroken);
        }
        step = Step.RECOVER;
        ticks = 0;
        basilisk.setPhase(BasiliskPhase.RECOVER);
        basilisk.getNavigation().stop();
    }

    private void tickRecover() {
        Vec3 mv = basilisk.getDeltaMovement();
        // The dash's momentum slides on, but only where a lunge could go without breaking anything: never into (or, with its
        // step height, onto) what stopped it. A dash cut short stops dead.
        double slide = stoppedShort ? 0.0D : Math.sqrt(mv.x * mv.x + mv.z * mv.z) * LUNGE_RECOVER_SPEED_SCALE;
        double vy = mv.y;
        if (slide > 1.0E-3D) {
            LungeLane.Trace path = LungeLane.trace(basilisk, lungeDir, slide, slide, Math.min(0.0D, mv.y),
                LungeLane.Head.held(basilisk.headLift()), 0.0D);
            slide = path.clear();
            vy = path.climb();
        }
        basilisk.setDeltaMovement(lungeDir.x * slide, vy, lungeDir.z * slide);
        if (ticks < LUNGE_RECOVER_TICKS) return;
        basilisk.setPhase(BasiliskPhase.IDLE);
        if (inBurst) {
            afterStrike();
        } else {
            beginRetreat();
        }
    }

    // ---------------------------------------------------------------- retreat

    private void beginRetreat() {
        step = Step.RETREAT;
        ticks = 0;
        retreatTicks = BasiliskTuning.get().ticks(Dial.RETREAT_TIME);
        if (basilisk.getPhase() != BasiliskPhase.STRIKE) basilisk.setPhase(BasiliskPhase.IDLE);
    }

    /**
     * Away from the target, out of its sight if it can, until RETREAT_DISTANCE is reached or RETREAT_TIME runs out. A target
     * that follows it in starts the next burst at once.
     */
    private void tickRetreat(LivingEntity t) {
        if (ticks >= BITE_HOLD_TICKS && basilisk.getPhase() == BasiliskPhase.STRIKE) basilisk.setPhase(BasiliskPhase.IDLE);
        BasiliskTactics tactics = basilisk.tactics();
        if (t == null || ticks >= retreatTicks) {
            step = Step.DONE;
            return;
        }
        if (basilisk.getPhase() == BasiliskPhase.IDLE && tactics.walkedUp(t) && canStrikeAt(t)) {
            beginBurst(t);
            return;
        }
        if (!basilisk.getSensing().hasLineOfSight(t)) {
            if (basilisk.getNavigation().isDone()) step = Step.DONE;
            return;
        }
        if (basilisk.distanceTo(t) >= tactics.retreatDistance()) {
            step = Step.DONE;
            return;
        }
        basilisk.getLookControl().setLookAt(t, 40.0F, 40.0F);
        if (ticks % REPATH_TICKS != 1 || !basilisk.getNavigation().isDone()) return;
        Vec3 p = tactics.retreatPoint(t);
        if (p == null || !BasiliskNavigation.walkTo(basilisk, p, BasiliskTuning.get().get(Dial.RETREAT_SPEED))) {
            step = Step.DONE; // cornered: stand and face it; the stalk goal and the next burst take it from here
        }
    }

    // ---------------------------------------------------------------- helpers

    private double biteRange() {
        return BITE_RANGE + BITE_RANGE_PER_SCALE * (basilisk.getScale() - 1.0D);
    }

    private double lungeMinRange() {
        return biteRange() + LUNGE_MIN_GAP;
    }

    private double lungeMaxRange() {
        return LUNGE_MAX_RANGE * BasiliskSize.reachMultiplier(basilisk.getScale());
    }

    /** Where to stand to lunge from: the middle of the lunge range, for this basilisk's size. */
    static double strikeDistance(Basilisk basilisk) {
        double bite = BITE_RANGE + BITE_RANGE_PER_SCALE * (basilisk.getScale() - 1.0D);
        return 0.5D * (bite + LUNGE_MIN_GAP + LUNGE_MAX_RANGE * BasiliskSize.reachMultiplier(basilisk.getScale()));
    }

    private static double foliageAllowance() {
        return BasiliskTuning.get().get(Dial.LUNGE_FOLIAGE);
    }

    private double lungeMaxDistance() {
        return LUNGE_MAX_DISTANCE * BasiliskSize.reachMultiplier(basilisk.getScale());
    }

    private void face(LivingEntity t) {
        basilisk.lookAt(t, 60.0F, 60.0F);
        basilisk.getLookControl().setLookAt(t, 60.0F, 60.0F);
    }

    /** Unit horizontal vector from a to b, or null if they are practically on top of each other. */
    private static Vec3 flatDirection(Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        return len < 0.3D ? null : new Vec3(dx / len, 0.0D, dz / len);
    }
}
