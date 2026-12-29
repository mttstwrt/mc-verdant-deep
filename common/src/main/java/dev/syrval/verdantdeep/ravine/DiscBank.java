package dev.syrval.verdantdeep.ravine;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.level.ChunkPos;

/**
 * The mist over one disc: its fog, and where it spills over the disc edge. The two are one placement, so whatever ends the
 * bank ends its spill.
 *
 * @param pool   the chunk that tries to generate a pool for it, empty for none. Players can open an outlet on any disc.
 * @param spills where the mist leaves, none unless the bank is dense
 */
public record DiscBank(int disc, GasFog fog, Optional<ChunkPos> pool, boolean dense, List<GasSpill> spills) {
    public DiscBank {
        spills = List.copyOf(spills);
        if (!dense && !spills.isEmpty()) {
            throw new IllegalArgumentException("Only a dense bank spills");
        }
    }

    public boolean natural() {
        return pool.isPresent();
    }
}
