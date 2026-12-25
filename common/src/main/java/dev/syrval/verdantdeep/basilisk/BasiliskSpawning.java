package dev.syrval.verdantdeep.basilisk;

import java.util.OptionalDouble;

import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskVariant;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.phys.AABB;

/**
 * Natural spawn rule of the basilisk: only in a hole's open air from just under the mouth's edge down, more likely toward the
 * floor, never near another. The surface shelves stay clear even where they extend below the mouth's edge. Whether the
 * whole body fits is checked afterwards by {@code Basilisk.checkSpawnObstruction}, once its size is known.
 */
public final class BasiliskSpawning {
    /** Blocks outside the hole's open air that still count as in it: the spawn block is the air over a disc's ground. */
    private static final double MARGIN = 1.0;

    private BasiliskSpawning() {}

    public static boolean canSpawn(EntityType<Basilisk> type, ServerLevelAccessor accessor, MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        if (accessor.getDifficulty() == Difficulty.PEACEFUL) {
            return false;
        }
        if (!Mob.checkMobSpawnRules(type, accessor, spawnType, pos, random)) {
            return false;
        }
        if (spawnType != MobSpawnType.NATURAL && spawnType != MobSpawnType.CHUNK_GENERATION) {
            return true;
        }
        BasiliskTuning tuning = BasiliskTuning.get();
        ServerLevel level = accessor.getLevel();
        OptionalDouble depth = RavineFootprintHolder.of(level).interiorRimDepthShareIn(
                pos.getX(), pos.getY(), pos.getZ(), tuning.get(Dial.SPAWN_BELOW_RIM), MARGIN);
        if (depth.isEmpty() || keepRoll(level, pos) >= chance(tuning, depth.getAsDouble())) {
            return false;
        }
        double spacing = tuning.get(Dial.SPAWN_SPACING);
        return spacing <= 0 || level.getEntitiesOfClass(Basilisk.class, new AABB(pos).inflate(spacing)).isEmpty();
    }

    /**
     * The look of a basilisk first appearing here (owner, 2026-12-24). In the city's cavern and on the hole's lowest layer of discs
     * it is the lantern. Above that, most take the main look of the disc's theme (cobra for jungle, lush and anything else,
     * viper for mangrove, crowned for lava and crystal, lantern for Deep Dark) and the rest take one of the others at even odds,
     * the lantern only where it is the main look. The biome is read through {@code accessor}, which during chunk generation is
     * the generating region, not the level.
     */
    public static BasiliskVariant variantAt(ServerLevelAccessor accessor, BlockPos pos, RandomSource random) {
        if (RavineFootprintHolder.of(accessor.getLevel()).atOrBelowLowestLayer(pos.getX(), pos.getY(), pos.getZ())) {
            return BasiliskVariant.LANTERN;
        }
        BasiliskVariant main = accessor.getBiome(pos).unwrapKey().map(key -> mainVariant(key.location())).orElse(BasiliskVariant.COBRA);
        if (random.nextDouble() < BasiliskTuning.get().get(Dial.VARIANT_MAIN_SHARE)) {
            return main;
        }
        BasiliskVariant[] others = switch (main) {
            case VIPER -> new BasiliskVariant[] {BasiliskVariant.COBRA, BasiliskVariant.CROWNED};
            case CROWNED -> new BasiliskVariant[] {BasiliskVariant.COBRA, BasiliskVariant.VIPER};
            case LANTERN -> new BasiliskVariant[] {BasiliskVariant.COBRA, BasiliskVariant.CROWNED, BasiliskVariant.VIPER};
            default -> new BasiliskVariant[] {BasiliskVariant.CROWNED, BasiliskVariant.VIPER};
        };
        return others[random.nextInt(others.length)];
    }

    private static BasiliskVariant mainVariant(ResourceLocation biome) {
        return switch (biome.toString()) {
            case "verdant_deep:disc_mangrove" -> BasiliskVariant.VIPER;
            case "verdant_deep:disc_lava", "verdant_deep:disc_crystal" -> BasiliskVariant.CROWNED;
            case "verdant_deep:disc_deep_dark" -> BasiliskVariant.LANTERN;
            default -> BasiliskVariant.COBRA;
        };
    }

    /**
     * A natural spawn asks this rule twice for one attempt at one block in one tick (NaturalSpawner.isValidSpawnPostitionForType,
     * then Mob.checkSpawnRules), each time with a different random. Two rolls would keep an attempt with the square of the chance,
     * so the roll comes from the block and the tick instead: both asks get the same answer.
     */
    private static double keepRoll(ServerLevel level, BlockPos pos) {
        long bits = RandomSupport.mixStafford13(BlockPos.asLong(pos.getX(), pos.getY(), pos.getZ()) ^ RandomSupport.mixStafford13(level.getGameTime()));
        return (bits >>> 11) * 0x1.0p-53;
    }

    /** Chance of keeping a spawn attempt at a depth share under the rim: the rim's chance at 0, easing to the floor's at 1. */
    static double chance(BasiliskTuning tuning, double depth) {
        double t = Math.clamp(depth, 0.0, 1.0);
        double eased = t * t * (3.0 - 2.0 * t);
        return tuning.get(Dial.SPAWN_CHANCE_RIM) + (tuning.get(Dial.SPAWN_CHANCE_FLOOR) - tuning.get(Dial.SPAWN_CHANCE_RIM)) * eased;
    }
}
