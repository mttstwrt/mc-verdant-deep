package dev.syrval.verdantdeep.basilisk.entity.ai;

import java.util.EnumSet;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules.Sense;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Picks what the basilisk stalks and when it gives up. It turns on whatever hits it, and otherwise on the nearest player
 * BasiliskSenses noticed. It keeps its quarry while unseen and quiet for up to SEARCH_PATIENCE (the stalk goal searches where
 * it was last seen or heard meanwhile), so stepping behind a bush does not shake it off. The only target goal: vanilla's
 * TargetGoal drops an unseen target after three seconds and stops at the follow range, even on the basilisk's own disc.
 */
public final class BasiliskHuntGoal extends Goal {
    private final Basilisk basilisk;
    /** The last hit already answered (LivingEntity#getLastHurtByMobTimestamp). */
    private int hurtAnsweredAt;

    public BasiliskHuntGoal(Basilisk basilisk) {
        this.basilisk = basilisk;
        this.setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (basilisk.isAsleep()) return false;
        return newAttacker() != null || basilisk.getTarget() != null || basilisk.senses().noticed() != null;
    }

    /** A target something else set (another mod, an event handler) is hunted like one it noticed, so it is given up too. */
    @Override
    public void start() {
        LivingEntity attacker = newAttacker();
        LivingEntity target = basilisk.getTarget();
        if (attacker != null) {
            begin(attacker, Sense.HURT);
        } else if (target != null) {
            begin(target, Sense.NONE);
        } else {
            LivingEntity noticed = basilisk.senses().noticed();
            if (noticed != null) begin(noticed, basilisk.senses().noticedBy());
        }
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = basilisk.getTarget();
        if (basilisk.isAsleep() || target == null || !target.isAlive() || target.level() != basilisk.level()
            || !basilisk.canAttack(target)) return false;
        if (target instanceof Player player && (player.isSpectator() || player.isCreative())) return false;
        return basilisk.senses().unperceivedTicks() < BasiliskTuning.get().ticks(Dial.SEARCH_PATIENCE);
    }

    @Override
    public void tick() {
        LivingEntity attacker = newAttacker();
        if (attacker != null && attacker != basilisk.getTarget()) begin(attacker, Sense.HURT);
    }

    @Override
    public void stop() {
        VerdantDeep.LOGGER.debug("Basilisk {} gave up on {} after {} ticks unperceived", basilisk.getId(), basilisk.getTarget(),
            basilisk.senses().unperceivedTicks());
        basilisk.setTarget(null);
        basilisk.senses().endHunt();
    }

    private void begin(LivingEntity quarry, Sense how) {
        hurtAnsweredAt = basilisk.getLastHurtByMobTimestamp();
        basilisk.setTarget(quarry);
        basilisk.senses().startHunt(quarry, how);
        VerdantDeep.LOGGER.debug("Basilisk {} noticed {} by {} at {} blocks", basilisk.getId(), quarry.getName().getString(), how,
            String.format("%.1f", basilisk.distanceTo(quarry)));
    }

    /** Whatever hit it since the last hit it answered, if it may be fought. */
    @Nullable
    private LivingEntity newAttacker() {
        LivingEntity attacker = basilisk.getLastHurtByMob();
        if (attacker == null || basilisk.getLastHurtByMobTimestamp() == hurtAnsweredAt || !attacker.isAlive()
            || !basilisk.canAttack(attacker)) return null;
        return attacker;
    }
}
