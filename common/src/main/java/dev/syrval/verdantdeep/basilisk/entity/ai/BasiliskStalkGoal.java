package dev.syrval.verdantdeep.basilisk.entity.ai;

import java.util.EnumSet;

import dev.syrval.verdantdeep.basilisk.BasiliskTuning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Shadow a visible target on one flank. Out of sight, go to where it was last seen or heard (BasiliskSenses#lastKnown), and
 * again each time a noise gives it away somewhere else; BasiliskHuntGoal decides when to give up.
 */
public class BasiliskStalkGoal extends Goal {
    private static final int REPATH_MIN = 8;
    private static final int REPATH_RANGE = 7;
    private static final double LEG_TARGET_DRIFT_SQR = 4.0D * 4.0D;
    /** A last known place this far from the one being searched is searched next. */
    private static final double SEARCH_DRIFT_SQR = 3.0D * 3.0D;

    private final Basilisk basilisk;
    private LivingEntity observedTarget;
    private Vec3 legCenter;
    @Nullable
    private Vec3 searching;
    private int repathIn;

    public BasiliskStalkGoal(Basilisk basilisk) {
        this.basilisk = basilisk;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = basilisk.getTarget();
        return target != null && target.isAlive();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        basilisk.getNavigation().stop();
        observedTarget = null;
        legCenter = null;
        searching = null;
    }

    @Override
    public void tick() {
        LivingEntity target = basilisk.getTarget();
        if (target == null) return;
        if (observedTarget != target) {
            basilisk.getNavigation().stop();
            observedTarget = target;
            legCenter = null;
            searching = null;
            repathIn = 0;
        }
        double speed = BasiliskTuning.get().get(Dial.CIRCLE_SPEED);
        if (!basilisk.getSensing().hasLineOfSight(target)) {
            search(basilisk.senses().lastKnown(), speed);
            return;
        }

        basilisk.getLookControl().setLookAt(target, 30.0F, 30.0F);
        Vec3 seen = target.position();
        if (searching != null) {
            basilisk.getNavigation().stop();
            searching = null;
            legCenter = null;
            repathIn = 0;
        }
        if (--repathIn > 0) return;
        repathIn = REPATH_MIN + basilisk.getRandom().nextInt(REPATH_RANGE);
        if (!basilisk.getNavigation().isDone() && legCenter != null && legCenter.distanceToSqr(seen) < LEG_TARGET_DRIFT_SQR) return;

        BasiliskTactics tactics = basilisk.tactics();
        legCenter = seen;
        if (tactics.burstDue() && moveTo(tactics.strikePoint(target, BasiliskAttackGoal.strikeDistance(basilisk)), speed)) return;
        if (moveTo(tactics.circlePoint(target), speed)) return;
        tactics.reverse();
        basilisk.getNavigation().stop();
    }

    /**
     * Look toward where the target was last seen or heard, and go there once the current walk is over; then again each time it
     * gives itself away somewhere else.
     */
    private void search(@Nullable Vec3 known, double speed) {
        if (known == null) return;
        basilisk.getLookControl().setLookAt(known.x, known.y + basilisk.getEyeHeight(), known.z);
        if (searching == null ? !basilisk.getNavigation().isDone() : searching.distanceToSqr(known) < SEARCH_DRIFT_SQR) return;
        searching = known;
        if (TerrainProbe.isNearEdge(basilisk.level(), known.x, known.y, known.z) || !moveTo(known, speed)) basilisk.getNavigation().stop();
    }

    private boolean moveTo(@Nullable Vec3 point, double speed) {
        if (point == null || basilisk.position().distanceToSqr(point) < 1.0D) return false;
        return BasiliskNavigation.walkTo(basilisk, point, speed);
    }
}
