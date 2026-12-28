package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.volumetrics.api.Handle;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.server.ServerInputs;
import dev.syrval.volumetrics.api.source.Source;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.ChunkPos;

/**
 * The spills of one level's dense banks. Each lasts as long as its bank, which belongs to the chunk of its disc's middle, but
 * is sent to the players who track the chunk the spill stands in: a disc edge can be several chunks from the middle. The
 * library sends a source scoped to a chunk only to that chunk's players, so these last for the level and are closed here when
 * the bank's chunk unloads. Server thread only.
 */
public final class BankSpills {
    public interface Holder {
        void verdantDeep$startSpills(BankSpills spills);

        BankSpills verdantDeep$spills();
    }

    record Placed(Source source, Attachment at) {}

    private final ServerInputs inputs;
    private final Long2ObjectOpenHashMap<List<Handle<Source>>> byBankChunk = new Long2ObjectOpenHashMap<>();

    BankSpills(ServerInputs inputs) {
        this.inputs = inputs;
    }

    /** The banks of a chunk were placed. */
    void load(ChunkPos bankChunk, List<Placed> spills) {
        if (spills.isEmpty()) {
            return;
        }
        List<Handle<Source>> handles = byBankChunk.computeIfAbsent(bankChunk.toLong(), key -> new ArrayList<>(spills.size()));
        try {
            for (Placed spill : spills) {
                handles.add(inputs.add(spill.source(), spill.at()));
            }
        } catch (IllegalArgumentException error) {
            VerdantDeep.LOGGER.error("Could not place the mist that spills from the disc banks of chunk {}", bankChunk, error);
        }
    }

    public void unload(ChunkPos bankChunk) {
        List<Handle<Source>> handles = byBankChunk.remove(bankChunk.toLong());
        if (handles != null) {
            handles.forEach(Handle::close);
        }
    }
}
