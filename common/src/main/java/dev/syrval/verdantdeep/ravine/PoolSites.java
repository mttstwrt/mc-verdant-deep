package dev.syrval.verdantdeep.ravine;

import net.minecraft.world.level.ChunkPos;

/** Which chunk of a disc generates its mist pool. */
final class PoolSites {
    // Columns free of ruins, falls and other discs that a chunk needs, of its 196 inner ones, for a good chance of a suitable site.
    private static final int ENOUGH_ROOM = 64;
    // A platform is 4 thick by default. One that rises further leaves at least a block of air over the disc under it.
    private static final int COVER = 4;

    private PoolSites() {}

    /**
     * The chunk nearest the disc's middle with enough room, or the roomiest. Chunks generate alone and in any order, so it is
     * chosen from the plan, before any blocks are there. {@code fog} is the disc's bank.
     */
    static ChunkPos chunkOf(CellDiscs discs, int disc, GasFog fog) {
        ChunkPos centre = new ChunkPos((int) Math.floor(fog.x()) >> 4, (int) Math.floor(fog.z()) >> 4);
        if (room(discs, disc, fog, centre) >= ENOUGH_ROOM) {
            return centre;
        }
        int reach = (int) Math.ceil(fog.bottomRadius() / 16);
        ChunkPos best = centre;
        int most = 0;
        double nearest = Double.MAX_VALUE;
        for (int x = centre.x - reach; x <= centre.x + reach; x++) {
            for (int z = centre.z - reach; z <= centre.z + reach; z++) {
                ChunkPos chunk = new ChunkPos(x, z);
                int room = Math.min(ENOUGH_ROOM, room(discs, disc, fog, chunk));
                double distance = Math.hypot(chunk.getMiddleBlockX() - fog.x(), chunk.getMiddleBlockZ() - fog.z());
                if (room > most || room == most && room > 0 && distance < nearest) {
                    best = chunk;
                    most = room;
                    nearest = distance;
                }
            }
        }
        return best;
    }

    private static int room(CellDiscs discs, int disc, GasFog fog, ChunkPos chunk) {
        int room = 0;
        for (int x = chunk.getMinBlockX() + 1; x < chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ() + 1; z < chunk.getMaxBlockZ(); z++) {
                if (Math.hypot(x - fog.x(), z - fog.z()) < fog.bottomRadius() - 1 && isFree(discs, disc, x, z)) {
                    room++;
                }
            }
        }
        return room;
    }

    /** Whether the column is clear of the disc's ruins, troves and falling water, and of the rock of other discs. */
    static boolean isFree(CellDiscs discs, int disc, int x, int z) {
        for (DiscGround.Flat flat : discs.grounds().get(disc).flats()) {
            if (Math.hypot(x - flat.x(), z - flat.z()) <= flat.radius()) {
                return false;
            }
        }
        Disc own = discs.layout().discs().get(disc);
        int top = own.topBlockAt(Math.hypot(x - own.x(), z - own.z()));
        for (Disc other : discs.layout().near(x, z)) {
            double fromAxis = Math.hypot(x - other.x(), z - other.z());
            int above = other.topBlockAt(fromAxis) - top;
            if (fromAxis < other.radius() && above > 0 && above <= COVER) {
                return false;
            }
        }
        return true;
    }
}
