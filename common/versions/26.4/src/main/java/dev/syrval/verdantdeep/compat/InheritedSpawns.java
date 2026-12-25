package dev.syrval.verdantdeep.compat;

import java.util.Set;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.modifier.MobSpawnSettingsModifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

/**
 * The attributes of a disc biome that inherits from another: its own, but for its spawns, which are the parent's as changed by
 * the disc biome's own file. An entry in the disc biome's file is added; if the parent has an entry for the same mob in the
 * same category, the disc biome's takes its place. Mobs the theme names are left out of what is inherited. Spawn costs follow
 * the same rule, and the chance of creatures at chunk generation is the parent's.
 *
 * @param parent     the parent's attributes these were made from
 * @param own        the disc biome's own attributes they were made from
 * @param attributes the result
 */
public record InheritedSpawns(EnvironmentAttributeMap parent, EnvironmentAttributeMap own, EnvironmentAttributeMap attributes) {

    public static InheritedSpawns of(EnvironmentAttributeMap parent, EnvironmentAttributeMap own, Set<EntityType<?>> without) {
        MobSpawnSettings spawns = merge(spawnsOf(parent), spawnsOf(own), without);
        EnvironmentAttributeMap.Builder attributes = EnvironmentAttributeMap.builder().putAll(own)
                .modify(EnvironmentAttributes.NATURAL_MOB_SPAWNS, MobSpawnSettingsModifier.overlay(), spawns);
        if (parent.contains(EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY)) {
            attributes.set(EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY, parent.applyModifier(
                    EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY,
                    EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY.defaultValue()));
        }
        return new InheritedSpawns(parent, own, attributes.build());
    }

    /**
     * Whether these were made from exactly these two objects. A loader that changes a biome hands out new attributes for it, so
     * this is how such a change is noticed without merging on every read.
     */
    public boolean madeFrom(EnvironmentAttributeMap parent, EnvironmentAttributeMap own) {
        return this.parent == parent && this.own == own;
    }

    /** What a biome with these attributes spawns, before the level's own layers have their say. */
    static MobSpawnSettings spawnsOf(EnvironmentAttributeMap attributes) {
        return attributes.applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, MobSpawnSettings.EMPTY);
    }

    // A category neither of the two names stays unnamed, which leaves it to the dimension.
    static MobSpawnSettings merge(MobSpawnSettings parent, MobSpawnSettings own, Set<EntityType<?>> without) {
        var merged = new MobSpawnSettings.Builder();
        for (MobCategory category : MobCategory.values()) {
            WeightedList<MobSpawnSettings.SpawnerData> ours = own.getMobsToSpawn(category);
            if (parent.getMobsInCategory(category) == null && own.getMobsInCategory(category) == null) {
                continue;
            }
            WeightedList.Builder<MobSpawnSettings.SpawnerData> spawns = WeightedList.builder();
            for (Weighted<MobSpawnSettings.SpawnerData> inherited : parent.getMobsToSpawn(category).unwrap()) {
                EntityType<?> type = inherited.value().type();
                boolean replaced = ours.unwrap().stream().anyMatch(entry -> entry.value().type() == type);
                if (!replaced && !without.contains(type)) {
                    spawns.add(inherited.value(), inherited.weight());
                }
            }
            merged.addAllSpawns(category, spawns.addAll(ours).build());
        }
        return merged.addAllCosts(parent.allSpawnCosts()).addAllCosts(own.allSpawnCosts()).build();
    }
}
