package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;
import org.junit.jupiter.api.Test;

/** A disc biome's own spawns as a change to the ones it inherits. */
class InheritedSpawnsTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    static final MobSpawnSettings PARENT = new MobSpawnSettings.Builder()
            .addSpawn(EntityTypes.PIG, 10, 4, 4)
            .addSpawn(EntityTypes.PARROT, 40, 1, 2)
            .addSpawn(EntityTypes.COW, 8, 4, 4)
            .addSpawn(EntityTypes.ZOMBIE, 95, 4, 4)
            .addSpawn(EntityTypes.WITCH, 5, 1, 1)
            .addMobSpawnCost(EntityTypes.ENDERMAN, 1.0, 0.12)
            .addMobSpawnCost(EntityTypes.SKELETON, 0.7, 0.15)
            .build();

    private static List<String> mobs(MobSpawnSettings settings, MobCategory category) {
        return settings.getMobsToSpawn(category).unwrap().stream()
                .map(entry -> EntityType.getKey(entry.value().type()).getPath() + ":" + entry.weight() + ":"
                        + entry.value().count().minInclusive() + "-" + entry.value().count().maxInclusive()).toList();
    }

    @Test
    void aBiomeWithNothingOfItsOwnSpawnsExactlyWhatItsParentDoes() {
        MobSpawnSettings merged = InheritedSpawns.merge(PARENT, MobSpawnSettings.EMPTY, Set.of());
        for (MobCategory category : MobCategory.values()) {
            assertEquals(mobs(PARENT, category), mobs(merged, category), category.getName());
        }
        assertEquals(PARENT.getMobSpawnCost(EntityTypes.ENDERMAN), merged.getMobSpawnCost(EntityTypes.ENDERMAN));
        assertNull(merged.getMobSpawnCost(EntityTypes.PIG), "no cost where the parent has none");
    }

    @Test
    void aCategoryNeitherNamesIsLeftToTheDimensionAndAnEmptyOneIsNot() {
        MobSpawnSettings own = new MobSpawnSettings.Builder().noSpawns(MobCategory.AMBIENT).build();
        MobSpawnSettings merged = InheritedSpawns.merge(PARENT, own, Set.of());
        assertEquals(Set.of(MobCategory.CREATURE, MobCategory.MONSTER, MobCategory.AMBIENT), merged.definedCategories());
    }

    @Test
    void itsOwnEntriesAreAddedAndReplaceTheParentsForTheSameMob() {
        MobSpawnSettings own = new MobSpawnSettings.Builder()
                .addSpawn(EntityTypes.FOX, 6, 1, 2)
                .addSpawn(EntityTypes.PARROT, 3, 1, 1)
                .addMobSpawnCost(EntityTypes.SKELETON, 2.0, 0.5)
                .addMobSpawnCost(EntityTypes.FOX, 0.5, 0.1)
                .build();
        MobSpawnSettings merged = InheritedSpawns.merge(PARENT, own, Set.of());
        assertEquals(List.of("pig:10:4-4", "cow:8:4-4", "fox:6:1-2", "parrot:3:1-1"), mobs(merged, MobCategory.CREATURE),
                "the parent's others, then ours: the fox is new and the parrot is ours in place of the parent's");
        assertEquals(mobs(PARENT, MobCategory.MONSTER), mobs(merged, MobCategory.MONSTER), "a category we say nothing about is untouched");
        assertEquals(own.getMobSpawnCost(EntityTypes.SKELETON), merged.getMobSpawnCost(EntityTypes.SKELETON), "our cost in place of the parent's");
        assertEquals(own.getMobSpawnCost(EntityTypes.FOX), merged.getMobSpawnCost(EntityTypes.FOX));
        assertEquals(PARENT.getMobSpawnCost(EntityTypes.ENDERMAN), merged.getMobSpawnCost(EntityTypes.ENDERMAN));
    }

    @Test
    void mobsLeftOutAreTakenFromWhatIsInheritedButNotFromOurOwn() {
        MobSpawnSettings own = new MobSpawnSettings.Builder()
                .addSpawn(EntityTypes.WITCH, 1, 1, 1)
                .build();
        MobSpawnSettings merged = InheritedSpawns.merge(PARENT, own, Set.of(EntityTypes.PIG, EntityTypes.COW, EntityTypes.WITCH, EntityTypes.ALLAY));
        assertEquals(List.of("parrot:40:1-2"), mobs(merged, MobCategory.CREATURE), "pig and cow are gone, in whatever category they were");
        assertEquals(List.of("zombie:95:4-4", "witch:1:1-1"), mobs(merged, MobCategory.MONSTER), "the witch we list ourselves stays");
    }

}
