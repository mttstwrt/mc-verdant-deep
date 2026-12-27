package dev.syrval.verdantdeep.ravine;

import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A structure site in a hole: the block in the middle of its lowest layer, the pool its piece is from and which of
 * the pool's elements it is (see {@link RuinPieces.Piece}), its seed and an optional loot override. A spider nest fixes its rotation
 * so the entrance opens into the hole. Other pieces draw their rotation from the seed.
 */
public record RuinSite(int x, int y, int z, ResourceKey<StructureTemplatePool> pool, int element, long seed, Optional<ResourceKey<LootTable>> loot,
                       Optional<Rotation> rotation) {
    RuinSite(int x, int y, int z, ResourceKey<StructureTemplatePool> pool, int element, long seed, Optional<ResourceKey<LootTable>> loot) {
        this(x, y, z, pool, element, seed, loot, Optional.empty());
    }
}
