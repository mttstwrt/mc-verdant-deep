package dev.syrval.verdantdeep.compat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** The blocks of one template made by a generator here, saved in the form of vanilla's own templates. No coordinate may be negative. */
final class TemplateLayout {
    private static final String CHEST = "minecraft:chest";
    private static final String BEE_NEST = "minecraft:bee_nest";

    private final Map<String, Integer> palette = new LinkedHashMap<>();
    private final List<CompoundTag> states = new ArrayList<>();
    private final Map<String, CompoundTag> blocks = new LinkedHashMap<>();

    private int state(String name, Map<String, String> properties) {
        return palette.computeIfAbsent(name + new TreeMap<>(properties), key -> {
            var state = new CompoundTag();
            state.putString("Name", name);
            if (!properties.isEmpty()) {
                var saved = new CompoundTag();
                properties.forEach(saved::putString);
                state.put("Properties", saved);
            }
            states.add(state);
            return states.size() - 1;
        });
    }

    private void put(int x, int y, int z, int state, CompoundTag nbt) {
        var block = new CompoundTag();
        var pos = new ListTag();
        pos.add(IntTag.valueOf(x));
        pos.add(IntTag.valueOf(y));
        pos.add(IntTag.valueOf(z));
        block.put("pos", pos);
        block.putInt("state", state);
        if (nbt != null) {
            block.put("nbt", nbt);
        }
        // A later block takes the place of an earlier one.
        blocks.put(x + "," + y + "," + z, block);
    }

    void block(int x, int y, int z, String name) {
        block(x, y, z, name, Map.of());
    }

    void block(int x, int y, int z, String name, Map<String, String> properties) {
        put(x, y, z, state(name, properties), null);
    }

    void chest(int x, int y, int z, String facing, String lootTable) {
        var nbt = new CompoundTag();
        nbt.putString("id", CHEST);
        nbt.putString("LootTable", lootTable);
        put(x, y, z, state(CHEST, Map.of("facing", facing, "type", "single", "waterlogged", "false")), nbt);
    }

    /** A nest full of honey, with a bee in it for each of {@code ticksInHive}: how long that bee has been inside already. */
    void beeNest(int x, int y, int z, String facing, int... ticksInHive) {
        var bees = new ListTag();
        for (int ticks : ticksInHive) {
            var entity = new CompoundTag();
            entity.putString("id", "minecraft:bee");
            var bee = new CompoundTag();
            bee.put("entity_data", entity);
            bee.putInt("ticks_in_hive", ticks);
            bee.putInt("min_ticks_in_hive", 600);
            bees.add(bee);
        }
        var nbt = new CompoundTag();
        nbt.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(BlockEntityType.BEEHIVE).toString());
        nbt.put("bees", bees);
        put(x, y, z, state(BEE_NEST, Map.of("facing", facing, "honey_level", "5")), nbt);
    }

    void spawner(int x, int y, int z, String mob) {
        var nbt = new CompoundTag();
        nbt.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(BlockEntityType.MOB_SPAWNER).toString());
        var entity = new CompoundTag();
        entity.putString("id", mob);
        var data = new CompoundTag();
        data.put("entity", entity);
        nbt.put("SpawnData", data);
        nbt.putShort("RequiredPlayerRange", (short) 16);
        nbt.putShort("Delay", (short) 20);
        nbt.putShort("MinSpawnDelay", (short) 200);
        nbt.putShort("MaxSpawnDelay", (short) 800);
        nbt.putShort("SpawnCount", (short) 4);
        nbt.putShort("MaxNearbyEntities", (short) 6);
        nbt.putShort("SpawnRange", (short) 4);
        put(x, y, z, state(BuiltInRegistries.BLOCK.getKey(Blocks.SPAWNER).toString(), Map.of()), nbt);
    }

    /** A joint where another piece of a structure can attach this one. It leaves nothing behind. */
    void jigsaw(int x, int y, int z, String orientation, String name) {
        var nbt = new CompoundTag();
        nbt.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(BlockEntityType.JIGSAW).toString());
        nbt.putString("name", name);
        nbt.putString("target", "minecraft:empty");
        nbt.putString("pool", "minecraft:empty");
        nbt.putString("joint", "rollable");
        nbt.putString("final_state", "minecraft:structure_void");
        nbt.putInt("placement_priority", 0);
        nbt.putInt("selection_priority", 0);
        put(x, y, z, state(BuiltInRegistries.BLOCK.getKey(Blocks.JIGSAW).toString(), Map.of("orientation", orientation)), nbt);
    }

    CompoundTag save() {
        return save(Vec3i.ZERO);
    }

    /** Saves a template that is at least as large as {@code least}, for one with empty space round its blocks. */
    CompoundTag save(Vec3i least) {
        int[] size = {least.getX(), least.getY(), least.getZ()};
        for (CompoundTag block : blocks.values()) {
            ListTag pos = block.getList("pos", 3);
            for (int i = 0; i < 3; i++) {
                if (pos.getInt(i) < 0) {
                    throw new IllegalStateException("a block outside the template at " + pos);
                }
                size[i] = Math.max(size[i], pos.getInt(i) + 1);
            }
        }
        var template = new CompoundTag();
        var sizes = new ListTag();
        for (int each : size) {
            sizes.add(IntTag.valueOf(each));
        }
        template.put("size", sizes);
        template.put("entities", new ListTag());
        var all = new ListTag();
        all.addAll(blocks.values());
        template.put("blocks", all);
        var saved = new ListTag();
        saved.addAll(states);
        template.put("palette", saved);
        template.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        return template;
    }
}
