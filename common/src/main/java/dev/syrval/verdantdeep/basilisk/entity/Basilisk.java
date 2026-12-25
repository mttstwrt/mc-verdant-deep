package dev.syrval.verdantdeep.basilisk.entity;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.BasiliskEntities;
import dev.syrval.verdantdeep.basilisk.BasiliskSpawning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.MobGriefing;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskHuntGoal;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskMoveControl;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskNavigation;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskPatrolGoal;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskStalkGoal;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskAttackGoal;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskTactics;
import dev.syrval.verdantdeep.basilisk.entity.ai.LungeLane;
import dev.syrval.verdantdeep.basilisk.entity.ai.TerrainProbe;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
//? if <26.1 {
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
//?}
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
//? if <26.1 {
import net.minecraft.world.level.GameRules;
//?} else
/*import net.minecraft.world.level.gamerules.GameRules;*/
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
//? if >=26.1 {
/*import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Jungle ambush predator: chain-of-blocks body like the Twilight Forest naga, but with its own pathing
 * (leaf-chewing, lava-averse, drops and climbs) and a fast lunge-and-bite attack (see BasiliskAttackGoal).
 *
 * Loader-neutral: nothing here imports NeoForge or Fabric.
 */
public class Basilisk extends Monster {
    /** Upper bound of the body length (per-individual count: {@link BasiliskSize#segmentCount}). */
    public static final int SEGMENT_COUNT = BasiliskSize.MAX_SEGMENTS;
    /** Depth-share margin used when rolling the size at a natural spawn (same idea as BasiliskSpawning). */
    private static final double SIZE_DEPTH_MARGIN = 4.0D;
    /** A natural spawn that does not fit at its rolled size tries again this much smaller, down to MIN_SCALE. */
    private static final float SPAWN_SIZE_STEP = 0.25F;
    /** How high the resting head sits at the middle of the sleeping coil, in blocks. */
    public static final float COIL_HEAD_RAISE = 0.4F;

    /** Patrol/idle movement_speed is 0.30 (see createAttributes). While it has a target this much is added: 0.45 total. */
    /** Poison I duration applied by a landed bite or lunge (5 s). */
    private static final int VENOM_TICKS = 100;
    private static final double ENGAGED_SPEED_BONUS = 0.15D;
    private static final ResourceLocation ENGAGED_SPEED_ID =
        ResourceLocation.fromNamespaceAndPath(VerdantDeep.MOD_ID, "basilisk_engaged_speed");

    // --- sleep (how long it is awake and asleep, and patrols, are BasiliskTuning dials)
    private static final int WAKE_CHECK_TICKS = 5;
    private static final double WAKE_RADIUS = 10.0D;
    private static final double WAKE_RADIUS_SNEAK = 4.0D;
    private static final double WAKE_RADIUS_SPRINT = 16.0D;
    private static final int WAKE_GROGGY_TICKS = 15;
    /** Sleeping or engaged basilisks only despawn beyond this distance (blocks). */
    private static final double KEEP_LOADED_DISTANCE = 128.0D;
    // --- climbing
    private static final double CLIMB_WANTED_Y = 0.3D;   // wanted position this far above us
    private static final double CLIMB_TARGET_Y = 0.5D;   // chased target this far above us
    private static final int CLIMB_REQUEST_TICKS = 40;

    private static final EntityDataAccessor<Integer> DATA_PHASE =
        SynchedEntityData.defineId(Basilisk.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_SLEEPING =
        SynchedEntityData.defineId(Basilisk.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_SCALE =
        SynchedEntityData.defineId(Basilisk.class, EntityDataSerializers.FLOAT);
    /** BasiliskVariant ordinal, or -1 until one is chosen where the basilisk first is (see {@link #getVariant}). */
    private static final EntityDataAccessor<Integer> DATA_VARIANT =
        SynchedEntityData.defineId(Basilisk.class, EntityDataSerializers.INT);
    /** Ticks a strike takes to bring the head down from its wind-up pose; set with the STRIKE phase (strike). */
    private static final EntityDataAccessor<Integer> DATA_STRIKE_TICKS =
        SynchedEntityData.defineId(Basilisk.class, EntityDataSerializers.INT);

    private final BasiliskSegment[] hitParts = new BasiliskSegment[SEGMENT_COUNT + 1]; // slot 0 = raised-head hitbox
    private final BasiliskSegmentChain chain = new BasiliskSegmentChain(SEGMENT_COUNT);
    private boolean chainReady;

    // Pose amounts, 0..1, following the synced phase on both sides (BasiliskPose): rise slowly, drop fast.
    private static final float REAR_RISE = 0.1F;   // a full rear takes 10 ticks
    private static final float REAR_DROP = 0.25F;
    private static final float CURL_RISE = 0.15F;  // a full draw-back takes 7 ticks; rearing, it keeps pace with the rise
    private static final float CURL_DROP = 0.34F;  // released within 3 ticks as the strike drives forward
    private float rearAnim, rearAnimO;
    private float curlAnim, curlAnimO;
    private float jawAnim, jawAnimO;
    // The strike in progress, on both sides: ticks since it began (-1 when not striking), the eased pose it began from, and
    // how steeply the head comes down (radians below level).
    private int strikeAge = -1;
    private float strikeRear, strikeCurl, strikeDive;

    private int climbUntil;   // not saved; tick until which a stuck-triggered climb stays on
    private int groggyTicks;  // not saved
    /** Counts down while awake and not fighting; at 0 it wants to rest. -1 = roll a new duration. Saved. */
    private int awakeTicks = -1;
    /** Counts down while asleep; at 0 it wakes by itself. -1 = roll a new duration. Saved. */
    private int restTicks = -1;
    /** Where it patrols around and goes back to rest: where it first appeared. Saved; null until first needed. */
    @Nullable
    private BlockPos den;
    /** Set when its size was fitted to the spawn spot by checkSpawnObstruction, so finalizeSpawn keeps it. Not saved. */
    private boolean sizeFitted;
    /** Natural spawns start in the coil whose room checkSpawnObstruction checked, asleep or not. Not saved. */
    private boolean spawnCoiled;
    private final BasiliskTrail trail = new BasiliskTrail();
    private final BasiliskTactics tactics = new BasiliskTactics(this);

    @Override
    public int getMaxSpawnClusterSize() {
        return 1;
    }

    public Basilisk(EntityType<? extends Basilisk> type, Level level) {
        super(type, level);
        this.xpReward = BasiliskSize.MIN_XP;
        //? if <26.1
        this.noCulling = true; // the body extends well beyond the head's own bounding box
        this.moveControl = new BasiliskMoveControl(this);

        // Pathing costs. -1 = never path through; larger = avoid.
        this.setPathfindingMalus(PathType.LAVA, -1.0F);
        this.setPathfindingMalus(PathType.DAMAGE_FIRE, -1.0F);
        this.setPathfindingMalus(PathType.DANGER_FIRE, 24.0F); // vanilla default 8: keep well away from lava edges
        // Chunk generation can construct a basilisk off the server thread, so only the game rule is read here; aiStep asks
        // MobGriefing, whose loader events belong on the server thread.
        //? if <26.1 {
        this.setLeafMalus(level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING));
        //?} else
        /*this.setLeafMalus(level instanceof ServerLevel server && server.getGameRules().get(GameRules.MOB_GRIEFING));*/
        applyScale(BasiliskSize.roll(this.random.nextDouble(), 0.0D), true); // old saves and summons keep this roll
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, BasiliskSize.MIN_HEALTH)
            .add(Attributes.MOVEMENT_SPEED, 0.30D)
            .add(Attributes.ATTACK_DAMAGE, BasiliskSize.BASE_DAMAGE)
            .add(Attributes.SCALE, 1.0D)
            .add(Attributes.FOLLOW_RANGE, 40.0D)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.6D)
            .add(Attributes.STEP_HEIGHT, BasiliskSize.stepHeight(BasiliskSize.MIN_SCALE)) // raised per size in applyScale; walls are climbed, never broken
            .add(Attributes.SAFE_FALL_DISTANCE, 24.0D)       // a snake lands softly: big drops are routine
            .add(Attributes.FALL_DAMAGE_MULTIPLIER, 0.25D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PHASE, BasiliskPhase.IDLE.ordinal());
        builder.define(DATA_SLEEPING, false);
        builder.define(DATA_SCALE, BasiliskSize.MIN_SCALE);
        builder.define(DATA_VARIANT, -1);
        builder.define(DATA_STRIKE_TICKS, 3);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new FloatGoal(this));
        this.goalSelector.addGoal(2, new BasiliskAttackGoal(this));
        this.goalSelector.addGoal(3, new BasiliskStalkGoal(this));
        this.goalSelector.addGoal(6, new BasiliskPatrolGoal(this));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new BasiliskHuntGoal(this));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new BasiliskNavigation(this, level);
    }

    /** Engaged = has a target: a transient speed bonus (never saved) makes it about 1.5x faster than on patrol. */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        if (target != null && isAsleep()) return;
        LivingEntity previous = getTarget();
        super.setTarget(target);
        if (this.level().isClientSide) return;
        LivingEntity acquired = getTarget();
        if (acquired != null && acquired != previous) tactics.engage();
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean boosted = speed.getModifier(ENGAGED_SPEED_ID) != null;
        if (acquired != null && !boosted) {
            speed.addTransientModifier(new AttributeModifier(ENGAGED_SPEED_ID, ENGAGED_SPEED_BONUS, AttributeModifier.Operation.ADD_VALUE));
        } else if (acquired == null && boosted) {
            speed.removeModifier(ENGAGED_SPEED_ID);
        }
    }

    // ---------------------------------------------------------------- size

    /** This individual's look. Until the server has chosen one (the first tick, for a summon with data), the cobra's. */
    public BasiliskVariant getVariant() {
        return BasiliskVariant.byId(this.entityData.get(DATA_VARIANT)).orElse(BasiliskVariant.COBRA);
    }

    public void setVariant(BasiliskVariant variant) {
        this.entityData.set(DATA_VARIANT, variant.ordinal());
    }

    /**
     * Chooses the look from where it is, once. finalizeSpawn does it for natural spawns, eggs and plain summons; a summon with
     * data skips finalizeSpawn, and a save from before variants has none, so those choose on their first tick.
     */
    private void chooseVariantIfUnset(ServerLevelAccessor level) {
        if (this.entityData.get(DATA_VARIANT) < 0) setVariant(BasiliskSpawning.variantAt(level, blockPosition(), this.random));
    }

    /** This individual's size, BasiliskSize.MIN_SCALE..MAX_SCALE. */
    public float getBasiliskScale() {
        return this.entityData.get(DATA_SCALE);
    }

    /**
     * Set the size and everything derived from it: hitbox (SCALE attribute), health, damage, xp, body length.
     * Runs on both sides; the client gets the value through the synched float.
     */
    private void applyScale(float scale, boolean heal) {
        this.entityData.set(DATA_SCALE, scale);
        setBase(Attributes.SCALE, scale);
        setBase(Attributes.MAX_HEALTH, BasiliskSize.maxHealth(scale));
        setBase(Attributes.ATTACK_DAMAGE, BasiliskSize.attackDamage(scale));
        // Pathfinder (WalkNodeEvaluator) and entity movement both read maxUpStep(), i.e. this attribute.
        setBase(Attributes.STEP_HEIGHT, BasiliskSize.stepHeight(scale));
        this.xpReward = BasiliskSize.xpReward(scale);
        int count = BasiliskSize.segmentCount(scale);
        if (chain.count != count || chain.scale != scale) {
            chain.configure(scale, count);
            chainReady = false;
        }
        refreshDimensions();
        if (heal && !this.level().isClientSide) this.setHealth(this.getMaxHealth());
    }

    private void setBase(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
        AttributeInstance instance = getAttribute(attribute);
        if (instance != null && instance.getBaseValue() != value) instance.setBaseValue(value);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (DATA_SCALE.equals(accessor) && this.level().isClientSide) applyScale(getBasiliskScale(), false);
    }

    // ---------------------------------------------------------------- sleep

    /** Named isAsleep because LivingEntity.isSleeping() is the bed pose. */
    public boolean isAsleep() {
        return this.entityData.get(DATA_SLEEPING);
    }

    public void setAsleep(boolean asleep) {
        this.entityData.set(DATA_SLEEPING, asleep);
    }

    /** True for a moment after waking: the attack goal waits. */
    public boolean isGroggy() {
        return groggyTicks > 0;
    }

    /** A sleeper skips all AI and movement input (LivingEntity.aiStep checks this before serverAiStep). */
    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || isAsleep();
    }

    //? if <26.1 {
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Sleeping", isAsleep());
        tag.putFloat("Scale", getBasiliskScale());
        BasiliskVariant.byId(this.entityData.get(DATA_VARIANT)).ifPresent(variant -> tag.putString("Variant", variant.serializedName()));
        tag.putInt("AwakeTicks", awakeTicks);
        tag.putInt("RestTicks", restTicks);
        if (den != null) tag.put("Den", NbtUtils.writeBlockPos(den));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setAsleep(tag.getBoolean("Sleeping"));
        BasiliskVariant.byName(tag.getString("Variant")).ifPresent(this::setVariant);
        awakeTicks = tag.contains("AwakeTicks") ? tag.getInt("AwakeTicks") : -1;
        restTicks = tag.contains("RestTicks") ? tag.getInt("RestTicks") : -1;
        den = NbtUtils.readBlockPos(tag, "Den").orElse(null);
        boolean saved = tag.contains("Scale");
        restoreScale(saved, tag.getFloat("Scale"));
    }
    //?} else {
    /*@Override
    public void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("Sleeping", isAsleep());
        output.putFloat("Scale", getBasiliskScale());
        BasiliskVariant.byId(this.entityData.get(DATA_VARIANT)).ifPresent(variant -> output.putString("Variant", variant.serializedName()));
        output.putInt("AwakeTicks", awakeTicks);
        output.putInt("RestTicks", restTicks);
        output.storeNullable("Den", BlockPos.CODEC, den);
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        setAsleep(input.getBooleanOr("Sleeping", false));
        input.getString("Variant").flatMap(BasiliskVariant::byName).ifPresent(this::setVariant);
        awakeTicks = input.getIntOr("AwakeTicks", -1);
        restTicks = input.getIntOr("RestTicks", -1);
        den = input.read("Den", BlockPos.CODEC).orElse(null);
        float scale = input.getFloatOr("Scale", Float.NaN);
        restoreScale(!Float.isNaN(scale), scale);
    }
    *///?}

    /** Saved attribute bases were just restored; re-derive them from the size. */
    private void restoreScale(boolean saved, float scale) {
        // A save without a size keeps the roll made at construction and starts at full health.
        applyScale(saved ? Math.clamp(scale, BasiliskSize.MIN_SCALE, BasiliskSize.MAX_SCALE) : getBasiliskScale(), !saved);
    }

    /**
     * Natural spawns (worldgen, spawner, structures) may start asleep, and start coiled; commands, eggs and the like stay
     * awake. Every spawn's den is where it appeared.
     */
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType,
                                        @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        boolean natural = spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION
            || spawnType == MobSpawnType.SPAWNER || spawnType == MobSpawnType.STRUCTURE;
        if (natural && this.random.nextDouble() < BasiliskTuning.get().get(Dial.SPAWN_ASLEEP)) setAsleep(true);
        spawnCoiled = natural;
        den = blockPosition();
        chooseVariantIfUnset(level);
        if (!sizeFitted) applyScale(BasiliskSize.roll(this.random.nextDouble(), natural ? spawnDepth(level) : 0.0D), true);
        return data;
    }

    private double spawnDepth(LevelReader level) {
        if (!(level instanceof ServerLevelAccessor accessor)) return 0.0D;
        return RavineFootprintHolder.of(accessor.getLevel()).depthShareIn(getBlockX(), getBlockY(), getBlockZ(), SIZE_DEPTH_MARGIN).orElse(0.0D);
    }

    /**
     * Natural spawns and spawners: roll the size here, before finalizeSpawn, and accept the spot only if the whole body fits
     * coiled at that size (BasiliskPlacement). The spawner checked only a small mob's box, so a big basilisk in a tight spot
     * used to be embedded in the wall and suffocate. A size that does not fit is tried smaller; if none does, no spawn.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        float scale = BasiliskSize.roll(this.random.nextDouble(), spawnDepth(level));
        while (true) {
            applyScale(scale, true);
            float yaw = super.checkSpawnObstruction(level) ? BasiliskPlacement.coilYaw(level, this) : Float.NaN; // no water at the head's size
            if (!Float.isNaN(yaw)) {
                faceTo(yaw);
                sizeFitted = true;
                return true;
            }
            if (scale <= BasiliskSize.MIN_SCALE) return false;
            scale = Math.max(BasiliskSize.MIN_SCALE, scale - SPAWN_SIZE_STEP);
        }
    }

    private void faceTo(float yaw) {
        setYRot(yaw);
        setYHeadRot(yaw);
        this.yBodyRot = yaw;
    }

    public BasiliskTactics tactics() {
        return tactics;
    }

    /** Its den, which a basilisk from an older save or a command takes to be where it is now. */
    public BlockPos den() {
        if (den == null) den = blockPosition();
        return den;
    }

    /** Awake long enough: the patrol goal takes it back to its den to rest. */
    public boolean wantsRest() {
        return !isAsleep() && awakeTicks == 0;
    }

    /**
     * Lie down here if the coil has room (BasiliskPlacement), turning to fit it. False if it does not fit: the caller walks on
     * and tries again elsewhere.
     */
    public boolean settleToRest() {
        if (!onGround() || isInWater() || isInLava()) return false;
        float yaw = BasiliskPlacement.coilYaw(this.level(), this);
        if (Float.isNaN(yaw)) return false;
        faceTo(yaw);
        fallAsleep();
        return true;
    }

    /** Patrolling (awake, no target) basilisks despawn normally; sleeping or engaged ones are kept until far away. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        if (!isAsleep() && getTarget() == null) return true;
        return distanceToClosestPlayer > KEEP_LOADED_DISTANCE * KEEP_LOADED_DISTANCE;
    }

    private void fallAsleep() {
        setAsleep(true);
        awakeTicks = -1;
        restTicks = -1;
        this.getNavigation().stop();
        this.goalSelector.getAvailableGoals().forEach(net.minecraft.world.entity.ai.goal.WrappedGoal::stop);
        this.setZza(0.0F);
        this.setXxa(0.0F);
    }

    /** Acquisition and retaliation remain owned by the target goals when a sleeper wakes. */
    private void wake(boolean disturbed) {
        setAsleep(false);
        groggyTicks = WAKE_GROGGY_TICKS;
        awakeTicks = -1;
        restTicks = -1;
        this.playSound(BasiliskEntities.SND_AMBIENT.get(), disturbed ? 1.4F : 0.6F, 0.9F + this.random.nextFloat() * 0.2F);
    }

    /**
     * The rest cycle: awake for AWAKE_MIN..MAX seconds of not fighting, then (through wantsRest and the patrol goal) back to its
     * den to sleep for REST_MIN..MAX seconds, then up again. A player close by, or a hit, wakes it early.
     */
    private void tickSleep() {
        if (groggyTicks > 0) groggyTicks--;
        BasiliskTuning tuning = BasiliskTuning.get();
        if (isAsleep()) {
            Vec3 v = getDeltaMovement();
            setDeltaMovement(0.0D, v.y, 0.0D);
            if (this.tickCount % WAKE_CHECK_TICKS == 0) {
                Player p = this.level().getNearestPlayer(getX(), getY(), getZ(), WAKE_RADIUS_SPRINT, EntitySelector.NO_CREATIVE_OR_SPECTATOR);
                if (p != null && distanceTo(p) <= wakeRadius(p)) {
                    wake(true);
                    return;
                }
            }
            if (restTicks < 0) restTicks = tuning.ticksBetween(Dial.REST_MIN, Dial.REST_MAX, this.random);
            if (restTicks > 0 && --restTicks == 0) wake(false);
            return;
        }
        if (awakeTicks < 0) awakeTicks = tuning.ticksBetween(Dial.AWAKE_MIN, Dial.AWAKE_MAX, this.random);
        if (getTarget() == null && getPhase() == BasiliskPhase.IDLE && awakeTicks > 0) awakeTicks--;
    }

    private double wakeRadius(Player p) {
        double radius = p.isCrouching() ? WAKE_RADIUS_SNEAK : WAKE_RADIUS;
        if (p.isSprinting()) radius = WAKE_RADIUS_SPRINT;
        if (!hasLineOfSight(p)) radius *= 0.5D;
        return radius;
    }

    //? if <26.1 {
    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean wasAsleep = isAsleep();
        boolean hurt = super.hurt(source, amount);
        if (hurt && wasAsleep && !this.level().isClientSide) {
            wake(true);
        }
        return hurt;
    }
    //?} else {
    /*@Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean wasAsleep = isAsleep();
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && wasAsleep) {
            wake(true);
        }
        return hurt;
    }
    *///?}

    // ---------------------------------------------------------------- phase + animation state

    public BasiliskPhase getPhase() {
        return BasiliskPhase.byId(this.entityData.get(DATA_PHASE));
    }

    public void setPhase(BasiliskPhase phase) {
        BasiliskPhase old = getPhase();
        this.entityData.set(DATA_PHASE, phase.ordinal());
        if (old != phase && !this.level().isClientSide) {
            VerdantDeep.LOGGER.debug("Basilisk {} (size {}) phase {} -> {} at tick {}", getId(), getBasiliskScale(), old, phase, this.tickCount);
        }
    }

    /**
     * Enters the STRIKE phase. The head comes down from wherever the wind-up holds it to its place at the front of the body over
     * {@code headTicks} ticks, along a straight line while the body dashes, so it arrives as the body reaches the target.
     */
    public void strike(int headTicks) {
        this.entityData.set(DATA_STRIKE_TICKS, Math.max(1, headTicks));
        setPhase(BasiliskPhase.STRIKE);
    }

    /** Radians the head tips down to point along its strike, interpolated for rendering; 0 outside a strike. */
    public float strikeDive(float partialTick) {
        if (strikeAge < 0 || getPhase() != BasiliskPhase.STRIKE) return 0.0F;
        float left = 1.0F - Math.min(1.0F, (strikeAge - 1 + partialTick) / Math.max(1, this.entityData.get(DATA_STRIKE_TICKS)));
        return strikeDive * Math.min(1.0F, 3.0F * left); // levels out over the last third, as the head arrives
    }

    /** How far above the body's box the posed head reaches, in blocks: its box is about as tall as the body's. */
    public double headLift() {
        return headRaise(1.0F) * getScale();
    }

    /** Raw 0..1 rear progress, interpolated for rendering. */
    public float getRearAnim(float partialTick) {
        return Mth.lerp(partialTick, rearAnimO, rearAnim);
    }

    /** Raw 0..1 draw-back progress, interpolated for rendering. */
    public float getCurlAnim(float partialTick) {
        return Mth.lerp(partialTick, curlAnimO, curlAnim);
    }

    /** Head height above the origin in the attack pose and the sleeping coil, blocks at size 1. */
    public float headRaise(float partialTick) {
        return (float) BasiliskPose.raise(BasiliskPose.ease(getRearAnim(partialTick))) + coilRaise(partialTick);
    }

    /** How far the head is drawn back behind the origin, blocks at size 1. */
    public float headPull(float partialTick) {
        return (float) BasiliskPose.pull(BasiliskPose.ease(getCurlAnim(partialTick)));
    }

    public float getJawAnim(float partialTick) {
        return Mth.lerp(partialTick, jawAnimO, jawAnim);
    }

    /** Extra head height from the sleeping coil, interpolated for rendering. */
    public float coilRaise(float partialTick) {
        return COIL_HEAD_RAISE * BasiliskPose.ease(Mth.lerp(partialTick, chain.pcoil, chain.coil));
    }

    public BasiliskSegmentChain getChain() {
        return chain;
    }

    // ---------------------------------------------------------------- tick

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide) tickSleep();
        tickAnimations();
        updateChain();
        if (!this.level().isClientSide) ensureHitParts();
    }

    private void tickAnimations() {
        rearAnimO = rearAnim;
        curlAnimO = curlAnim;
        jawAnimO = jawAnim;
        BasiliskPhase phase = getPhase();
        if (phase == BasiliskPhase.STRIKE) {
            tickStrikePose();
        } else {
            strikeAge = -1;
            rearAnim += Math.clamp(phase.rearTarget() - rearAnim, -REAR_DROP, REAR_RISE);
            // Rearing, the head draws back as it rises: one movement, not a pull back and then a rise.
            float curlRise = phase == BasiliskPhase.REAR ? REAR_RISE : CURL_RISE;
            curlAnim += Math.clamp(phase.curlTarget() - curlAnim, -CURL_DROP, curlRise);
        }
        float jawDiff = (phase == BasiliskPhase.STRIKE ? 1.0F : 0.0F) - jawAnim;
        jawAnim += Math.clamp(jawDiff, -0.12F, 0.4F);
    }

    /**
     * The head's height and draw-back shrink evenly from the wind-up pose over the strike's synced ticks. With the body moving
     * at a steady speed, the head travels a straight line down onto the target.
     */
    private void tickStrikePose() {
        int ticks = Math.max(1, this.entityData.get(DATA_STRIKE_TICKS));
        if (strikeAge < 0) {
            strikeAge = 0;
            strikeRear = BasiliskPose.ease(rearAnim);
            strikeCurl = BasiliskPose.ease(curlAnim);
            double drop = BasiliskPose.raise(strikeRear) * getScale();
            double run = ticks * BasiliskAttackGoal.LUNGE_SPEED + BasiliskPose.pull(strikeCurl) * getScale();
            strikeDive = (float) Math.atan2(drop, run);
        }
        strikeAge++;
        float left = 1.0F - Math.min(1.0F, strikeAge / (float) ticks);
        rearAnim = BasiliskPose.unease(strikeRear * left);
        curlAnim = BasiliskPose.unease(strikeCurl * left);
    }

    private void updateChain() {
        if (!chainReady) {
            if (isAsleep() || spawnCoiled) chain.resetCoiled(getX(), getY(), getZ(), getYRot());
            else chain.reset(getX(), getY(), getZ(), getYRot());
            spawnCoiled = false;
            chainReady = true;
        }
        chain.update(getX(), getY(), getZ(), getYRot(), rearAnim, curlAnim, isAsleep(),
            new BasiliskSegmentChain.GroundSampler() {
                @Override
                public double groundY(double x, double y, double z) {
                    return TerrainProbe.groundY(Basilisk.this.level(), x, y, z, (int) Math.ceil(3.0D * getScale()));
                }

                @Override
                public boolean solidAt(double x, double y, double z) {
                    return TerrainProbe.isSolid(Basilisk.this.level(), x, y, z);
                }
            });
    }

    // ---------------------------------------------------------------- hitbox parts (plain entities)

    /** Called by each part every tick, on both sides, so hitboxes always match the rendered body. */
    void placePart(BasiliskSegment part) {
        int index = part.getIndex();
        if (index < 0) {
            Vec3 head = headOrigin(1.0F);
            part.setPos(head.x, head.y, head.z);
        } else if (index < chain.count) {
            part.setPos(chain.x[index], chain.y[index], chain.z[index]);
        }
    }

    private void ensureHitParts() {
        if (this.tickCount % 20 != 1) return;
        for (int slot = 0; slot < hitParts.length; slot++) {
            BasiliskSegment part = hitParts[slot];
            if (slot > chain.count) { // shorter body than the slot array: no hitbox here
                if (part != null && !part.isRemoved()) part.discard();
                hitParts[slot] = null;
                continue;
            }
            if (part != null && !part.isRemoved()) continue;
            BasiliskSegment fresh = new BasiliskSegment(BasiliskEntities.SEGMENT.get(), this.level());
            fresh.bind(this, slot - 1); // slot 0 -> index -1 (head hitbox), slot n -> chain index n-1
            placePart(fresh);
            this.level().addFreshEntity(fresh);
            hitParts[slot] = fresh;
        }
    }

    /**
     * Where the head is drawn: the origin moved up and back by the attack pose. The renderer draws the head model here and the
     * head's hitbox stands here, so the two agree at every size.
     */
    public Vec3 headOrigin(float partialTick) {
        double yaw = Math.toRadians(Mth.rotLerp(partialTick, this.yRotO, getYRot()));
        double back = headPull(partialTick) * getScale();
        return new Vec3(Mth.lerp(partialTick, this.xo, getX()) + Math.sin(yaw) * back,
            Mth.lerp(partialTick, this.yo, getY()) + headRaise(partialTick) * getScale(),
            Mth.lerp(partialTick, this.zo, getZ()) - Math.cos(yaw) * back);
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        for (BasiliskSegment part : hitParts) {
            if (part != null && !part.isRemoved()) part.discard();
        }
    }

    // ---------------------------------------------------------------- movement + terrain

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide) {
            clientEffects();
        } else {
            if (this.level() instanceof ServerLevel server) chooseVariantIfUnset(server);
            if (this.tickCount % 40 == 0) setLeafMalus(canChew());
            chewFoliage();
            trail.tick((ServerLevel) level(), this);
        }
    }

    /** NAGA parity: the naga breaks leaves it touches. Here it is gated by MobGriefing and also priced into pathing. */
    private boolean canChew() {
        return this.level() instanceof ServerLevel server && MobGriefing.get().mayGrief(server, this);
    }

    private void setLeafMalus(boolean mayChew) {
        // Chewing allowed: leaves are a small detour cost, so the path may cut through the canopy.
        // Chewing forbidden: leaves are walls, so the path routes around trunks and under the canopy instead.
        this.setPathfindingMalus(PathType.LEAVES, mayChew ? 2.0F : -1.0F);
    }

    /** While walking a path. A lunge breaks only what its body touches (breakFoliage, from BasiliskAttackGoal). */
    private void chewFoliage() {
        if (this.tickCount % 3 != 0 || this.getNavigation().isDone() || !canChew()) return;

        Vec3 ahead = Vec3.directionFromRotation(0.0F, getYRot()).scale(0.6D);
        AABB zone = getBoundingBox().inflate(0.4D, 0.0D, 0.4D).move(ahead.x, 0.1D, ahead.z);
        BlockPos min = BlockPos.containing(zone.minX, zone.minY, zone.minZ);
        BlockPos max = BlockPos.containing(zone.maxX, zone.maxY, zone.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = this.level().getBlockState(pos);
            if (state.is(LungeLane.FOLIAGE) && MobGriefing.get().mayBreak(this, pos.immutable(), state)) breakFoliage(pos.immutable());
        }
    }

    /** Breaks one block of basilisk foliage, with its sound and particles and no drops. The caller has checked MobGriefing. */
    public void breakFoliage(BlockPos pos) {
        this.level().destroyBlock(pos, false, this);
    }

    @Override
    public int getMaxFallDistance() {
        // The path planner reads this to decide how far down it may route a drop (and it rejects lava landings).
        // Fall damage is negligible (SAFE_FALL_DISTANCE), but the discs float over a void: plan only short drops.
        return Math.min((int) getAttributeValue(Attributes.SAFE_FALL_DISTANCE), TerrainProbe.EDGE_DROP);
    }

    @Override
    public boolean onClimbable() {
        if (super.onClimbable()) return true; // vines, ladders
        // Wall-climb like a spider (any wall, including the chasm's tilted ones) while pressed against it and
        // wanting to go up: the move target is above, the chased target is above, or the stuck fallback asked.
        // IDLE also covers stalking; attack telegraphs and the lunge never climb.
        if (this.level().isClientSide || isAsleep() || !this.horizontalCollision) return false;
        BasiliskPhase phase = getPhase();
        if (phase != BasiliskPhase.IDLE && phase != BasiliskPhase.RECOVER) return false;
        LivingEntity target = getTarget();
        return this.tickCount < climbUntil
            || this.getMoveControl().getWantedY() > getY() + CLIMB_WANTED_Y
            || (target != null && target.getY() > getY() + CLIMB_TARGET_Y && getSensing().hasLineOfSight(target));
    }

    /** Called by the stuck fallback: climb the wall in front for a moment even if the target is not above. */
    public void requestClimb() {
        climbUntil = this.tickCount + CLIMB_REQUEST_TICKS;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    // ---------------------------------------------------------------- combat

    /** The lunge's hit: a multiple of attack_damage plus horizontal knockback along the dash. False if blocked. */
    public boolean lungeHit(LivingEntity target, float damageMultiplier, double knockback, Vec3 direction) {
        float damage = (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * damageMultiplier;
        DamageSource source = this.damageSources().mobAttack(this);
        //? if <26.1 {
        if (!target.hurt(source, damage)) return false;
        target.knockback(knockback, -direction.x, -direction.z);
        //?} else {
        /*if (!(this.level() instanceof ServerLevel server) || !target.hurtServer(server, source, damage)) return false;
        target.knockback(knockback, -direction.x, -direction.z, source, damage);
        *///?}
        applyVenom(target);
        return true;
    }

    /** Poison I for VENOM_TICKS as a secondary effect; never replaces a stronger or longer poison. */
    public void applyVenom(LivingEntity victim) {
        MobEffectInstance current = victim.getEffect(MobEffects.POISON);
        if (current != null && (current.getAmplifier() > 0 || current.getDuration() >= VENOM_TICKS)) return;
        victim.addEffect(new MobEffectInstance(MobEffects.POISON, VENOM_TICKS, 0), this);

        if (this.level() instanceof ServerLevel server) {
            Vec3 mouth = mouthPosition();
            server.sendParticles(ParticleTypes.ITEM_SLIME, mouth.x, mouth.y, mouth.z, 12, 0.25D, 0.2D, 0.25D, 0.05D);
            server.sendParticles(ParticleTypes.SNEEZE, victim.getX(), victim.getEyeY(), victim.getZ(), 6, 0.3D, 0.3D, 0.3D, 0.02D);
        }
    }

    public Vec3 mouthPosition() {
        Vec3 look = Vec3.directionFromRotation(0.0F, getYRot());
        return headOrigin(1.0F).add(look.scale(0.7D * getScale())).add(0.0D, 0.55D * getScale(), 0.0D);
    }

    private void clientEffects() {
        BasiliskPhase phase = getPhase();
        if (phase.isTelegraph() && this.tickCount % 3 == 0) {
            Vec3 m = mouthPosition();
            this.level().addParticle(ParticleTypes.ITEM_SLIME, m.x, m.y - 0.1D, m.z, 0.0D, -0.02D, 0.0D); // venom drip
        } else if (phase == BasiliskPhase.STRIKE) {
            Vec3 m = mouthPosition();
            this.level().addParticle(ParticleTypes.SNEEZE, m.x, m.y, m.z, 0.0D, 0.02D, 0.0D);
        }
    }

    // ---------------------------------------------------------------- sounds

    @Override
    protected SoundEvent getAmbientSound() {
        if (isAsleep()) return null;
        return BasiliskEntities.SND_AMBIENT.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return BasiliskEntities.SND_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return BasiliskEntities.SND_DEATH.get();
    }
}
