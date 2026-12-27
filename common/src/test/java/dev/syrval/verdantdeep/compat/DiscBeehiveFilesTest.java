package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.syrval.verdantdeep.VerdantDeep;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;

/** The wild beehives' templates: that the shipped files are what the generator makes, and that each is a hive a player can rob. */
class DiscBeehiveFilesTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static CompoundTag shipped(BeehiveTemplates.Tree tree, BeehiveTemplates.Form form) {
        String name = "beehive/" + BeehiveTemplates.name(tree, form);
        return JarRuinPieces.template(VerdantDeep.id(name)).orElseThrow(() -> new AssertionError(name + " is missing"));
    }

    @Test
    void theShippedTemplatesAreWhatTheGeneratorMakes() {
        for (BeehiveTemplates.Tree tree : BeehiveTemplates.Tree.values()) {
            for (BeehiveTemplates.Form form : BeehiveTemplates.Form.values()) {
                assertEquals(BeehiveTemplates.build(tree, form), shipped(tree, form), BeehiveTemplates.name(tree, form));
            }
        }
    }

    @Test
    void everyHiveHasFullNestsWithOpenFrontsAndAChestAPlayerCanWalkTo() {
        for (BeehiveTemplates.Tree tree : BeehiveTemplates.Tree.values()) {
            for (BeehiveTemplates.Form form : BeehiveTemplates.Form.values()) {
                assertIsAHive(shipped(tree, form), BeehiveTemplates.name(tree, form));
            }
        }
    }

    private static void assertIsAHive(CompoundTag template, String name) {
        ListTag palette = template.getList("palette", Tag.TAG_COMPOUND);
        Map<BlockPos, BlockState> states = new HashMap<>();
        Map<BlockPos, CompoundTag> data = new HashMap<>();
        for (Tag each : template.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) each;
            CompoundTag saved = palette.getCompound(block.getInt("state"));
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved);
            // A name the game does not know is read as air.
            assertFalse(state.isAir(), name + " names a block the game has not, or air: " + saved);
            assertEquals(saved.getCompound("Properties").size(), state.getProperties().size(), name + " writes every property of " + saved);
            ListTag at = block.getList("pos", Tag.TAG_INT);
            BlockPos pos = new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2));
            states.put(pos, state);
            if (block.contains("nbt")) {
                data.put(pos, block.getCompound("nbt"));
            }
        }
        int nests = 0;
        for (var entry : states.entrySet()) {
            if (!entry.getValue().is(Blocks.BEE_NEST)) {
                continue;
            }
            nests++;
            BlockPos front = entry.getKey().relative(entry.getValue().getValue(BeehiveBlock.FACING));
            assertFalse(states.containsKey(front), name + ": bees cannot leave the nest at " + entry.getKey());
            List<BeehiveBlockEntity.Occupant> bees =
                    BeehiveBlockEntity.Occupant.LIST_CODEC.parse(NbtOps.INSTANCE, data.get(entry.getKey()).get("bees")).getOrThrow();
            assertEquals(BeehiveBlockEntity.MAX_OCCUPANTS, bees.size(), "bees in a nest of " + name);
            assertTrue(bees.stream().allMatch(bee -> bee.entityData().copyTag().getString("id").equals("minecraft:bee")), name);
        }
        assertTrue(nests >= 4, nests + " nests in " + name);
        assertTrue(states.values().stream().filter(state -> state.is(Blocks.HONEYCOMB_BLOCK)).count() > 50, "the shell of " + name);
        assertTrue(states.values().stream().filter(state -> state.is(Blocks.HONEY_BLOCK)).count() > 8, "honey in " + name);
        List<BlockPos> chests = states.entrySet().stream().filter(entry -> entry.getValue().is(Blocks.CHEST)).map(Map.Entry::getKey).toList();
        assertEquals(1, chests.size(), "chests in " + name);
        assertFalse(states.containsKey(chests.getFirst().above()), "the chest of " + name + " can be opened");
        assertTrue(canWalkTo(states.keySet(), chests.getFirst()), "no way in to the chest of " + name + " without breaking anything");
    }

    // On foot from open ground in front of the breach: a block up or down at a time, two blocks of room to stand in and a third to jump.
    private static boolean canWalkTo(Set<BlockPos> solid, BlockPos chest) {
        var start = new BlockPos(BeehiveTemplates.MIDDLE_X + 7, 0, BeehiveTemplates.MIDDLE_Z);
        var queue = new ArrayDeque<BlockPos>(List.of(start));
        var seen = new HashSet<BlockPos>(queue);
        while (!queue.isEmpty()) {
            BlockPos at = queue.remove();
            if (at.getY() == chest.getY() && at.distManhattan(chest) == 1) {
                return true;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int up = -1; up <= 1; up++) {
                    BlockPos next = at.relative(side).above(up);
                    boolean stands = next.getY() == 0 || next.getY() > 0 && solid.contains(next.below());
                    boolean jumps = up <= 0 || !solid.contains(at.above(2));
                    boolean drops = up >= 0 || !solid.contains(next.above(2));
                    if (stands && jumps && drops && !solid.contains(next) && !solid.contains(next.above()) && next.distManhattan(chest) < 16 && seen.add(next)) {
                        queue.add(next);
                    }
                }
            }
        }
        return false;
    }
}
