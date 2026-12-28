package dev.syrval.verdantdeep.ravine;

import java.util.List;

/**
 * The mist over one disc: its fog, and where it spills over the disc edge. The two are one placement, so whatever ends the
 * bank ends its spill.
 *
 * @param spills where the mist leaves, none unless the bank is dense
 */
public record DiscBank(GasFog fog, boolean dense, List<GasSpill> spills) {
    public DiscBank {
        spills = List.copyOf(spills);
        if (!dense && !spills.isEmpty()) {
            throw new IllegalArgumentException("Only a dense bank spills");
        }
    }
}
