package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.volumetrics.api.Handle;
import dev.syrval.volumetrics.api.Scope;
import dev.syrval.volumetrics.api.field.PlacedField;
import dev.syrval.volumetrics.api.force.Force;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.server.ServerInputs;
import dev.syrval.volumetrics.api.source.Source;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/** One level, server thread only. All open pools on a disc feed the same bank, even across chunk boundaries. */
public final class DiscMist {
    public interface Holder {
        void verdantDeep$startMist(DiscMist mist);
        DiscMist verdantDeep$mist();
    }

    private static final int STEPS = 10;
    // Without its field a simulated bank's gas settles, and thickens on the ground for over half a minute. The library thins
    // every cell of a medium toward the field, so a trace of it clears the gas first. The library takes 0 as no field.
    private static final float DRAIN_SCALE = 0.002F;
    private static final int DRAIN_STEPS = 600; // a minute, since a slow client simulates several times slower than real time
    private static final int RECOVER_TICKS = 20;
    private final ServerLevel level;
    private final ServerInputs inputs;
    private final Map<MistPlan, Bank> active = new IdentityHashMap<>();
    private final Long2ObjectOpenHashMap<List<Part>> loaded = new Long2ObjectOpenHashMap<>();
    private final BitSet variants = new BitSet();
    private final LongLinkedOpenHashSet dirty = new LongLinkedOpenHashSet();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    DiscMist(ServerLevel level, ServerInputs inputs) {
        this.level = level;
        this.inputs = inputs;
    }

    void load(ChunkPos chunk, List<MistPlan> plans) {
        if (plans.isEmpty()) {
            return;
        }
        List<Part> here = loaded.computeIfAbsent(chunk.toLong(), ignored -> new ArrayList<>());
        for (MistPlan plan : plans) {
            if (here.stream().anyMatch(part -> part.bank.plan == plan)) {
                continue;
            }
            Bank bank = active.computeIfAbsent(plan, Bank::new);
            Part part = new Part(chunk, bank, new LongArrayList(0));
            here.add(part);
            bank.parts.add(part);
            if (chunk.equals(bank.plan.centre)) {
                bank.centreLoaded = true;
            }
        }
        dirty.add(chunk.toLong());
    }

    public void unload(ChunkPos chunk) {
        long key = chunk.toLong();
        List<Part> here = loaded.remove(key);
        if (here == null) {
            return;
        }
        dirty.remove(key);
        for (Part part : here) {
            Bank bank = part.bank;
            bank.parts.remove(part);
            if (chunk.equals(bank.plan.centre)) {
                bank.centreLoaded = false;
                bank.stopPull();
            }
            if (bank.parts.isEmpty()) {
                bank.close();
                active.remove(bank.plan);
            }
        }
    }

    public void edit(BlockPos pos, BlockState before, BlockState after) {
        if (before.isAir() == after.isAir() && before.is(Blocks.MOSS_BLOCK) == after.is(Blocks.MOSS_BLOCK)
                && before.is(Blocks.WATER) == after.is(Blocks.WATER)) {
            return;
        }
        long key = ChunkPos.asLong(pos);
        if (!loaded.containsKey(key) || dirty.contains(key)) {
            return;
        }
        // Only changes to the moss, the water just above it or its outlet can change a bank.
        if (before.is(Blocks.MOSS_BLOCK) || after.is(Blocks.MOSS_BLOCK)) {
            dirty.add(key);
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(cursor.setWithOffset(pos, 0, -1, 0)).is(Blocks.MOSS_BLOCK)
                || chunk.getBlockState(cursor.setWithOffset(pos, 0, -2, 0)).is(Blocks.MOSS_BLOCK)) {
            dirty.add(key);
        }
    }

    // The library runs a chunk's rule on the tick after its load event, and skips the chunk for good if it is not full at
    // that moment. That happens beside a player who teleports: the teleport's ticket can run out before the player's own.
    private void recoverMissed() {
        Set<Long2ObjectMap<List<MistPlan>>> holes = Collections.newSetFromMap(new IdentityHashMap<>());
        active.keySet().forEach(plan -> holes.add(plan.holeChunks()));
        for (Long2ObjectMap<List<MistPlan>> hole : holes) {
            for (Long2ObjectMap.Entry<List<MistPlan>> entry : hole.long2ObjectEntrySet()) {
                long key = entry.getLongKey();
                if (!loaded.containsKey(key) && level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) != null) {
                    ChunkPos chunk = new ChunkPos(key);
                    VerdantDeep.LOGGER.debug("Disc mist recovered chunk {}", chunk);
                    load(chunk, entry.getValue());
                }
            }
        }
    }

    public void tick() {
        if (!active.isEmpty() && level.getGameTime() % RECOVER_TICKS == 0) {
            recoverMissed();
        }
        // Bound /fill work. Check each affected chunk once, after all neighbour updates.
        int budget = Math.min(8, dirty.size());
        while (budget-- > 0) {
            long key = dirty.removeFirstLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk != null) {
                read(chunk, loaded.get(key));
            } else {
                dirty.add(key);
            }
        }
        if ((level.getGameTime() & 1) == 0 && !active.isEmpty()) {
            for (Bank bank : active.values()) {
                bank.tick();
            }
        }
    }

    private record Part(ChunkPos chunk, Bank bank, LongArrayList sites) {}

    private void read(LevelChunk chunk, List<Part> here) {
        for (Part part : here) {
            part.sites.clear();
        }
        // Vanilla skips whole sections whose palette lacks moss. All three blocks are in the same chunk.
        chunk.findBlocks(state -> state.is(Blocks.MOSS_BLOCK), (moss, state) -> {
            int x = moss.getX();
            int y = moss.getY() + 1;
            int z = moss.getZ();
            if (!chunk.getBlockState(cursor.set(x, y, z)).is(Blocks.WATER)
                    || !chunk.getBlockState(cursor.set(x, y + 1, z)).isAir()) {
                return;
            }
            // A single water block belongs to the closest ground, breaking ties in layout order.
            int best = Integer.MAX_VALUE;
            Part owner = null;
            for (int i = 0; i < here.size(); i++) {
                Part candidate = here.get(i);
                int distance = candidate.bank.plan.distance(x, y, z);
                if (distance < best) {
                    best = distance;
                    owner = candidate;
                }
            }
            if (owner != null) {
                owner.sites.add(BlockPos.asLong(x, y, z));
            }
        });
    }

    private final class Bank {
        final MistPlan plan;
        final List<Part> parts = new ArrayList<>();
        final List<Handle<Source>> supplies = new ArrayList<>();
        boolean centreLoaded;
        boolean open;
        boolean invalid;
        Handle<Force> pull;
        Handle<PlacedField> field;
        int strength;
        int drain;
        int variant;

        Bank(MistPlan plan) {
            this.plan = plan;
        }

        void tick() {
            if (invalid) {
                return;
            }
            int count = 0;
            for (int i = 0; i < parts.size(); i++) {
                count += parts.get(i).sites.size();
            }
            try {
                if (open != (count > 0)) {
                    open = count > 0;
                    if (open) {
                        // Level scope sends each supply to watchers of its own anchor, including distant disc edges.
                        for (MistPlan.Supply supply : plan.supplies) {
                            supplies.add(inputs.add(supply.source(), supply.at()));
                        }
                    } else {
                        stopSupply();
                    }
                    if (VerdantDeep.LOGGER.isDebugEnabled()) {
                        GasFog fog = plan.bank.fog();
                        VerdantDeep.LOGGER.debug("Disc mist ({}, {}, {}) {}: {} outlets, {} supplies, {} spills, pull {}, first outlet {}",
                                fog.x(), fog.y() + 1, fog.z(), open ? "opened" : "closed", count, supplies.size(),
                                open ? plan.bank.spills().size() : 0, open && centreLoaded && plan.pull != null,
                                open ? BlockPos.of(site(0)) : null);
                    }
                }
                if (open && centreLoaded && pull == null && plan.pull != null) {
                    pull = inputs.add(plan.pull.force(), plan.pull.at(), Scope.chunk(plan.centre));
                }
                if (open && level.getGameTime() % 10 == 0) {
                    long pos = site((int) (level.getGameTime() / 10 % count));
                    level.sendParticles(ParticleTypes.SPLASH, BlockPos.getX(pos) + 0.5, BlockPos.getY(pos) + 1.1,
                            BlockPos.getZ(pos) + 0.5, 3, 0.15, 0.05, 0.15, 0.1);
                }
                fade();
            } catch (IllegalArgumentException failure) {
                invalid = true;
                close();
                VerdantDeep.LOGGER.error("Could not place disc mist at {}", plan.centre, failure);
            }
        }

        long site(int index) {
            for (Part part : parts) {
                if (index < part.sites.size()) {
                    return part.sites.getLong(index);
                }
                index -= part.sites.size();
            }
            throw new IndexOutOfBoundsException(index);
        }

        void fade() {
            if (drain > 0 && !open) {
                if (--drain == 0) {
                    closeField();
                }
                return;
            }
            int target = open ? STEPS : 0;
            if (strength == target) {
                return;
            }
            GasFog fog = plan.bank.fog();
            if (fog.bottomDensity() == 0 && fog.topDensity() == 0) {
                return;
            }
            strength = fog.simulated() || field == null ? target : strength + Integer.compare(target, strength);
            drain = fog.simulated() && !open ? DRAIN_STEPS : 0;
            if (strength == 0 && drain == 0) {
                closeField();
                return;
            }
            float scale = drain > 0 ? DRAIN_SCALE : (float) strength / STEPS;
            PlacedField next = HoleGasInputs.fieldOf(new GasFog(fog.medium(), fog.x(), fog.y(), fog.z(),
                    fog.bottomRadius(), fog.topRadius(), fog.height(), fog.bottomDensity() * scale,
                    fog.topDensity() * scale, fog.edge(), fog.simulated()));
            if (field == null && fog.simulated()) {
                variant = variants.nextClearBit(0);
                variants.set(variant);
            }
            next = next.withVariant(HoleGasInputs.variantOf(level.registryAccess(), fog.medium(), variant % HoleGasInputs.VARIANTS));
            if (field == null) {
                field = inputs.add(next, Attachment.at(Vec3.ZERO));
            } else {
                field.update(next);
            }
        }

        void stopPull() {
            if (pull != null) {
                pull.close();
                pull = null;
            }
        }

        void stopSupply() {
            supplies.forEach(Handle::close);
            supplies.clear();
            stopPull();
        }

        void close() {
            stopSupply();
            closeField();
            strength = 0;
            drain = 0;
        }

        void closeField() {
            if (field != null) {
                field.close();
                field = null;
                if (plan.bank.fog().simulated()) {
                    variants.clear(variant);
                }
            }
        }
    }
}
