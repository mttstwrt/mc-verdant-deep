package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscBank;
import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import dev.syrval.volumetrics.api.force.Force;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.source.Source;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/** Built with the hole off the server thread. Only the thin layer round the actual ground can host outlets. */
final class MistPlan {
    record Supply(Source source, Attachment at) {}
    record Pull(Force force, Attachment at) {}
    private final RavineFootprint.HoleGasAt hole;
    final DiscBank bank;
    final ChunkPos centre;
    final List<Supply> supplies = new ArrayList<>();
    Pull pull;
    /** The plans of every disc of this one's hole, by the chunks they cross. */
    private Long2ObjectMap<List<MistPlan>> holeChunks;

    MistPlan(RavineFootprint.HoleGasAt hole, DiscBank bank) {
        this.hole = hole;
        this.bank = bank;
        GasFog fog = bank.fog();
        centre = new ChunkPos((int) Math.floor(fog.x()) >> 4, (int) Math.floor(fog.z()) >> 4);
    }

    // Jungle steam turns into mist. Leave the bog gas and unrelated theme media alone.
    boolean feeds(ResourceLocation medium) {
        return medium.equals(bank.fog().medium()) || medium.equals(MIST) || medium.equals(STEAM);
    }

    private static final ResourceLocation MIST = ResourceLocation.fromNamespaceAndPath("verdant_deep", "mist");
    private static final ResourceLocation STEAM = ResourceLocation.fromNamespaceAndPath("verdant_deep", "steam");

    int distance(int x, int y, int z) {
        return hole.outletDistance(bank, x, y, z);
    }

    Long2ObjectMap<List<MistPlan>> holeChunks() {
        return holeChunks;
    }

    void index(Long2ObjectMap<List<MistPlan>> chunks) {
        holeChunks = chunks;
        GasFog fog = bank.fog();
        double radius = fog.bottomRadius();
        int lastX = (int) Math.floor(fog.x() + radius) >> 4;
        int lastZ = (int) Math.floor(fog.z() + radius) >> 4;
        for (int cx = (int) Math.floor(fog.x() - radius) >> 4; cx <= lastX; cx++) {
            for (int cz = (int) Math.floor(fog.z() - radius) >> 4; cz <= lastZ; cz++) {
                chunks.computeIfAbsent(ChunkPos.asLong(cx, cz), ignored -> new ArrayList<>()).add(this);
            }
        }
    }
}
