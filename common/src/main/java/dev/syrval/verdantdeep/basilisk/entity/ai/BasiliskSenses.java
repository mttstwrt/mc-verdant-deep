package dev.syrval.verdantdeep.basilisk.entity.ai;

import java.util.Optional;

import dev.syrval.verdantdeep.basilisk.BasiliskTuning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules.Noise;
import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules.Sense;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import dev.syrval.verdantdeep.ravine.DiscSummary;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * What an awake basilisk notices, and how it keeps track of what it hunts. Every POLL_TICKS it looks over the level's players
 * (NoticeRules): it sees a player in its line of sight, which leaves block, and hears the noise the player made since the last
 * look. The noise is read from the player's own movement statistics, which the server counts from the moves it accepts, so a
 * step, sprint or jump between two looks is never missed.
 *
 * <p>The disc the basilisk stands on comes from the hole plan (RavineFootprint#discUnder); anywhere on it is in range.
 *
 * <p>Server-thread state owned by one basilisk; not saved, so a reloaded basilisk starts afresh.
 */
public final class BasiliskSenses {
    private static final int POLL_TICKS = 5;
    private static final int DISC_REFRESH_TICKS = 20;
    /** Blocks beyond a disc's rim that still count as standing on it. */
    private static final double DISC_MARGIN = 1.5D;
    /** Ticks after a player hits something, or is hit, during which the fight is still heard. */
    private static final int FIGHT_NOISE_TICKS = 20;
    /** A tick long enough ago that the disc is checked at the next look, without overflowing tickCount - NEVER. */
    private static final int NEVER = -1_000_000;

    /** A player's movement statistics at the last look, in centimetres and jumps. */
    private record Steps(int quiet, int loud, int at) {}

    private final Basilisk basilisk;
    private final Int2ObjectOpenHashMap<Steps> steps = new Int2ObjectOpenHashMap<>();
    private Optional<DiscSummary> disc = Optional.empty();
    private int discCheckedAt = NEVER;
    @Nullable
    private ServerPlayer noticed;
    private Sense noticedBy = Sense.NONE;
    // The hunt: what began it, and when and how the quarry was last seen, heard or felt.
    private Sense huntBegunBy = Sense.NONE;
    private Sense perceivedBy = Sense.NONE;
    private int perceivedAt;
    private int hurtSeenAt;
    @Nullable
    private Vec3 lastKnown;

    public BasiliskSenses(Basilisk basilisk) {
        this.basilisk = basilisk;
    }

    /** Server side, every tick. */
    public void tick() {
        if (basilisk.isAsleep() || !(basilisk.level() instanceof ServerLevel level)) {
            forget();
            return;
        }
        int now = basilisk.tickCount;
        LivingEntity target = basilisk.getTarget();
        if (basilisk.getLastHurtByMobTimestamp() != hurtSeenAt) {
            hurtSeenAt = basilisk.getLastHurtByMobTimestamp();
            if (target != null && basilisk.getLastHurtByMob() == target) track(target, Sense.HURT);
        }
        if ((now + basilisk.getId()) % POLL_TICKS != 0) return;
        if (now - discCheckedAt >= DISC_REFRESH_TICKS) {
            disc = RavineFootprintHolder.of(level).discUnder(basilisk.getX(), basilisk.getY(), basilisk.getZ(), DISC_MARGIN);
            discCheckedAt = now;
        }
        noticed = null;
        noticedBy = Sense.NONE;
        double nearest = Double.POSITIVE_INFINITY;
        for (ServerPlayer player : level.players()) {
            boolean quarry = player == target;
            Sense sense = perceive(level, player, quarry);
            if (sense == Sense.NONE) continue;
            if (quarry) {
                track(player, sense);
            } else if (target == null) {
                double distance = basilisk.distanceToSqr(player);
                if (distance < nearest) {
                    nearest = distance;
                    noticed = player;
                    noticedBy = sense;
                }
            }
        }
        if (target != null && !(target instanceof ServerPlayer) && target.distanceTo(basilisk) <= followRange()
            && basilisk.getSensing().hasLineOfSight(target)) {
            track(target, Sense.SIGHT);
        }
        steps.int2ObjectEntrySet().removeIf(entry -> entry.getValue().at() != now);
    }

    /** A player this basilisk noticed at its last look while it hunted nothing, the nearest if several; null if none. */
    @Nullable
    public ServerPlayer noticed() {
        return noticed != null && noticed.isAlive() ? noticed : null;
    }

    public Sense noticedBy() {
        return noticedBy;
    }

    /** The hunt for {@code quarry} begins: it is where it is now. */
    public void startHunt(LivingEntity quarry, Sense how) {
        huntBegunBy = how;
        track(quarry, how);
    }

    public void endHunt() {
        huntBegunBy = Sense.NONE;
        perceivedBy = Sense.NONE;
        lastKnown = null;
    }

    /** Ticks since the quarry was last seen, heard or felt. */
    public int unperceivedTicks() {
        return basilisk.tickCount - perceivedAt;
    }

    /** Where the quarry was when last seen, heard or felt; null outside a hunt. */
    @Nullable
    public Vec3 lastKnown() {
        return lastKnown;
    }

    public Sense huntBegunBy() {
        return huntBegunBy;
    }

    /** How the quarry was last perceived. */
    public Sense perceivedBy() {
        return perceivedBy;
    }

    /** The disc this basilisk stood on at its last check, if any. */
    public Optional<DiscSummary> disc() {
        return disc;
    }

    private void track(LivingEntity quarry, Sense sense) {
        perceivedBy = sense;
        perceivedAt = basilisk.tickCount;
        lastKnown = quarry.position();
    }

    private void forget() {
        steps.clear();
        noticed = null;
        noticedBy = Sense.NONE;
        discCheckedAt = NEVER;
    }

    /**
     * Whether the player is seen or heard now. Its quarry is seen as far as the basilisk's follow range; anyone else only within
     * NOTICE_RANGE, or anywhere on the basilisk's own disc.
     */
    private Sense perceive(ServerLevel level, ServerPlayer player, boolean quarry) {
        if (!player.isAlive() || player.isSpectator() || player.isCreative() || !basilisk.canAttack(player)) return Sense.NONE;
        BasiliskTuning tuning = BasiliskTuning.get();
        double range = tuning.get(Dial.NOTICE_RANGE);
        double sightRange = quarry ? Math.max(range, followRange()) : range;
        double walkRange = tuning.get(Dial.HEAR_WALK);
        double distance = basilisk.distanceTo(player);
        boolean onDisc = distance > range && onMyDisc(level, player);
        if (distance > Math.max(sightRange, walkRange) && !onDisc) return Sense.NONE;
        Noise noise = noiseOf(player);
        boolean seen = !player.isInvisible() && basilisk.getSensing().hasLineOfSight(player);
        return NoticeRules.perceive(distance, onDisc, seen, noise, sightRange, range, walkRange);
    }

    private boolean onMyDisc(ServerLevel level, ServerPlayer player) {
        if (disc.isEmpty()) return false;
        DiscSummary mine = disc.get();
        double dx = player.getX() - mine.x(), dz = player.getZ() - mine.z();
        double reach = mine.radius() + DISC_MARGIN;
        if (dx * dx + dz * dz > reach * reach) return false;
        return RavineFootprintHolder.of(level).discUnder(player.getX(), player.getY(), player.getZ(), DISC_MARGIN)
            .filter(mine::isSameDisc).isPresent();
    }

    /** The noise the player made since the last look, and its statistics for the next. */
    private Noise noiseOf(ServerPlayer player) {
        ServerStatsCounter stats = player.getStats();
        int quiet = sum(stats, MovementStats.QUIET);
        int loud = sum(stats, MovementStats.LOUD);
        Steps last = steps.put(player.getId(), new Steps(quiet, loud, basilisk.tickCount));
        boolean moved = last != null && quiet > last.quiet();
        boolean sprintedOrJumped = last != null && loud > last.loud();
        // An arm swing is breaking or placing a block, or a blow; the client sends one for each.
        boolean action = player.swinging || recent(player, player.getLastHurtMob(), player.getLastHurtMobTimestamp())
            || recent(player, player.getLastHurtByMob(), player.getLastHurtByMobTimestamp());
        return NoticeRules.noise(player.isShiftKeyDown(), moved, sprintedOrJumped || action);
    }

    private static boolean recent(ServerPlayer player, @Nullable LivingEntity other, int at) {
        return other != null && player.tickCount - at < FIGHT_NOISE_TICKS;
    }

    private static int sum(ServerStatsCounter stats, Stat<?>[] which) {
        int total = 0;
        for (Stat<?> stat : which) total += stats.getValue(stat);
        return total;
    }

    private double followRange() {
        return basilisk.getAttributeValue(Attributes.FOLLOW_RANGE);
    }

    /**
     * The statistics ServerPlayer#checkMovementStatistics and Player#jumpFromGround award for a player's own moves. Crouching
     * is left out: it is silent. A holder, so the stat objects are made on the server thread on first use.
     */
    private static final class MovementStats {
        static final Stat<?>[] QUIET = of(Stats.WALK_ONE_CM, Stats.SWIM_ONE_CM, Stats.WALK_ON_WATER_ONE_CM,
            Stats.WALK_UNDER_WATER_ONE_CM, Stats.CLIMB_ONE_CM);
        static final Stat<?>[] LOUD = of(Stats.SPRINT_ONE_CM, Stats.JUMP);

        private static Stat<?>[] of(ResourceLocation... names) {
            Stat<?>[] stats = new Stat<?>[names.length];
            for (int i = 0; i < names.length; i++) stats[i] = Stats.CUSTOM.get(names[i]);
            return stats;
        }
    }
}
