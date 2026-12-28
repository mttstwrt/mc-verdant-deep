package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.volumetrics.api.Handle;
import dev.syrval.volumetrics.api.extend.ChunkView;
import dev.syrval.volumetrics.api.field.PlacedField;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.server.ServerInputs;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Server thread only. Keep the last counts for unloaded rock, never a reference to its chunk. */
public final class HazeSurvey {
    public interface Holder {
        HazeSurvey verdantDeep$survey();
        void verdantDeep$startSurvey(HazeSurvey survey);
    }

    private final ServerLevel level;
    private final ServerInputs inputs;
    private final History history;
    private final Map<HazePlan, Hole> active = new HashMap<>();
    private final Long2ObjectOpenHashMap<List<Hole>> loaded = new Long2ObjectOpenHashMap<>();
    private final LongLinkedOpenHashSet dirty = new LongLinkedOpenHashSet();
    private final Set<Hole> changed = new HashSet<>();
    private int surveyed;
    private int sites;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    HazeSurvey(ServerLevel level, ServerInputs inputs) {
        this.level = level;
        this.inputs = inputs;
        history = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(History::new, History::read, null), "verdant_deep_shelter");
    }

    void load(HazePlan plan, ChunkView chunk) {
        long key = chunk.pos().toLong();
        if (!plan.inView(chunk.pos()) && !plan.expected.containsKey(key)) {
            return;
        }
        Hole hole = active.computeIfAbsent(plan, Hole::new);
        List<Hole> here = loaded.computeIfAbsent(key, ignored -> new ArrayList<>(1));
        if (!here.contains(hole)) {
            here.add(hole);
            hole.chunks++;
        }
        if (plan.expected.containsKey(key)) {
            hole.read(chunk.pos(), chunk::blockState);
        }
    }

    public void edit(BlockPos pos) {
        if ((pos.getX() & 3) != 2 || (pos.getZ() & 3) != 2) {
            return;
        }
        long key = ChunkPos.asLong(pos);
        if (loaded.containsKey(key)) {
            dirty.add(key);
        }
    }

    public void unload(LevelChunk chunk) {
        long key = chunk.getPos().toLong();
        List<Hole> here = loaded.remove(key);
        if (here == null) {
            return;
        }
        if (dirty.remove(key)) {
            refresh(chunk, here);
        }
        for (Hole hole : here) {
            if (--hole.chunks == 0) {
                active.remove(hole.plan);
                changed.remove(hole);
                hole.close();
            }
        }
    }

    public void retune() {
        changed.addAll(active.values());
    }

    public void tick(int budget) {
        if (dirty.isEmpty() && changed.isEmpty() && surveyed == 0) {
            return;
        }
        int remaining = Math.min(budget, dirty.size());
        while (remaining-- > 0) {
            long key = dirty.removeFirstLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk != null) {
                refresh(chunk, loaded.get(key));
            } else {
                // No longer accessible through the cache. Let unload read it one last time.
                dirty.add(key);
            }
        }
        for (Hole hole : changed) {
            hole.publish();
        }
        if (VerdantDeep.LOGGER.isDebugEnabled()) {
            VerdantDeep.LOGGER.debug("Haze tick {} surveyed {} chunks, {} sites, {} queued", level.getGameTime(), surveyed, sites, dirty.size());
        }
        surveyed = 0;
        sites = 0;
        changed.clear();
    }

    private void refresh(LevelChunk chunk, List<Hole> here) {
        for (Hole hole : here) {
            if (hole.plan.expected.containsKey(chunk.getPos().toLong())) {
                hole.read(chunk.getPos(), (x, y, z) -> chunk.getBlockState(cursor.set(x, y, z)));
            }
        }
    }

    private final class Hole {
        final HazePlan plan;
        final Long2ObjectOpenHashMap<Cover> known;
        final int[] counts = new int[HazePlan.REGIONS];
        final int[] natural = new int[HazePlan.REGIONS];
        int chunks;
        long densities;
        Handle<PlacedField> lower;
        Handle<PlacedField> upper;

        Hole(HazePlan plan) {
            this.plan = plan;
            known = history.holes.computeIfAbsent(plan.key, ignored -> new Long2ObjectOpenHashMap<>());
            plan.expected.long2ObjectEntrySet().fastForEach(entry -> {
                Cover initial = coverOf(entry.getLongKey());
                for (int i = 0; i < counts.length; i++) {
                    counts[i] += initial.now[i];
                    natural[i] += initial.natural[i];
                }
            });
            changed.add(this);
        }

        // A chunk never seen counts as the planned wall, both now and naturally.
        private Cover coverOf(long chunk) {
            Cover seen = known.get(chunk);
            if (seen != null) {
                return seen;
            }
            int[] planned = plan.expected.get(chunk);
            return new Cover(planned, planned);
        }

        void read(ChunkPos pos, HazePlan.Blocks blocks) {
            long key = pos.toLong();
            boolean first = !known.containsKey(key);
            Cover previous = coverOf(key);
            int[] observed = new int[counts.length];
            sites += plan.sample(pos, blocks, observed);
            surveyed++;
            if (!first && Arrays.equals(previous.now, observed)) {
                return;
            }
            Cover cover = new Cover(observed, first ? observed : previous.natural);
            for (int i = 0; i < counts.length; i++) {
                counts[i] += cover.now[i] - previous.now[i];
                natural[i] += cover.natural[i] - previous.natural[i];
            }
            known.put(key, cover);
            history.setDirty();
            changed.add(this);
        }

        void publish() {
            long next = plan.densities(counts, natural, LiveDials.of(level).getFirst().dials().shelter());
            if (next == densities) {
                return;
            }
            try {
                lower = replace(lower, plan.field(next, false));
                upper = replace(upper, plan.field(next, true));
                densities = next;
                if (VerdantDeep.LOGGER.isDebugEnabled()) {
                    VerdantDeep.LOGGER.debug("Haze {} densities {} counts {} natural {}", plan.key, Long.toHexString(next), counts, natural);
                }
            } catch (IllegalArgumentException error) {
                close();
                VerdantDeep.LOGGER.error("Could not place chasm haze {}", plan.key, error);
            }
        }

        private @Nullable Handle<PlacedField> replace(@Nullable Handle<PlacedField> handle, @Nullable PlacedField field) {
            if (field == null) {
                if (handle != null) {
                    handle.close();
                }
                return null;
            }
            if (handle == null) {
                return inputs.add(field, Attachment.at(Vec3.ZERO));
            }
            handle.update(field);
            return handle;
        }

        void close() {
            lower = replace(lower, null);
            upper = replace(upper, null);
            densities = 0;
        }
    }

    /** A chunk's columns per region now and when it was first seen, before players dug there. */
    private record Cover(int[] now, int[] natural) {}

    private static final class History extends SavedData {
        final Map<String, Long2ObjectOpenHashMap<Cover>> holes = new HashMap<>();

        static History read(CompoundTag tag, HolderLookup.Provider registries) {
            History result = new History();
            for (String key : tag.getAllKeys()) {
                var chunks = new Long2ObjectOpenHashMap<Cover>();
                ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    int[] counts = entry.getIntArray("counts");
                    int[] natural = entry.getIntArray("natural");
                    if (counts.length == HazePlan.REGIONS && natural.length == HazePlan.REGIONS) {
                        chunks.put(entry.getLong("chunk"), new Cover(counts, natural));
                    }
                }
                result.holes.put(key, chunks);
            }
            return result;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            holes.forEach((key, chunks) -> {
                ListTag list = new ListTag();
                chunks.long2ObjectEntrySet().fastForEach(entry -> {
                    CompoundTag chunk = new CompoundTag();
                    chunk.putLong("chunk", entry.getLongKey());
                    chunk.putIntArray("counts", entry.getValue().now);
                    chunk.putIntArray("natural", entry.getValue().natural);
                    list.add(chunk);
                });
                tag.put(key, list);
            });
            return tag;
        }
    }
}
