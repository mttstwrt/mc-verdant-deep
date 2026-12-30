package dev.syrval.verdantdeep.ravine;

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

/** The routes of one hole and the columns to build or keep clear, indexed once for decoration. */
record DiscLinks(List<DiscLink> routes, Map<Long, List<Column>> chunks, LongSet reserved) {
    static final DiscLinks NONE = new DiscLinks(List.of(), Map.of(), LongSets.EMPTY_SET);
    static final int HEADROOM = 3;

    // Existing wood or ground needs only clear air above it.
    record Column(BlockPos floor, int depth, Optional<BlockStateProvider> stone) {}

    static DiscLinks of(List<DiscLink> routes, List<Column> columns, LongSet reserved) {
        var chunks = new HashMap<Long, List<Column>>();
        for (Column column : columns) {
            chunks.computeIfAbsent(ChunkPos.asLong(column.floor()), ignored -> new ArrayList<>()).add(column);
        }
        chunks.replaceAll((key, list) -> List.copyOf(list));
        return new DiscLinks(List.copyOf(routes), Map.copyOf(chunks), LongSets.unmodifiable(reserved));
    }

    boolean contains(int x, int y, int z) {
        return reserved.contains(BlockPos.asLong(x, y, z));
    }

    boolean meets(RuinSite site, double radius, int top) {
        for (List<Column> strip : chunks.values()) {
            for (Column column : strip) {
                BlockPos p = column.floor();
                if (p.getY() - column.depth() < top && p.getY() + HEADROOM >= site.y() - 1
                        && Math.hypot(p.getX() - site.x(), p.getZ() - site.z()) <= radius) {
                    return true;
                }
            }
        }
        return false;
    }

    void visit(int minX, int minZ, RavineFootprint.LinkSink sink) {
        for (Column column : chunks.getOrDefault(ChunkPos.asLong(minX >> 4, minZ >> 4), List.of())) {
            sink.accept(column.floor(), column.depth(), column.stone(), HEADROOM);
        }
    }
}
