package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.DataResult;
import dev.syrval.verdantdeep.ravine.Dials;
import dev.syrval.verdantdeep.ravine.RavineCarve;
import dev.syrval.verdantdeep.ravine.RavineSettings;
import dev.syrval.verdantdeep.ravine.RuinPieces;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.server.level.ServerLevel;

/**
 * The dials a running level was made with, for the one that can be turned while it runs: {@code beehives}. A hive is the last
 * thing planned in a hole, so other hives move nothing else there. Every other dial shapes what later chunks of a hole have to
 * fit, and is read when a level loads (see {@link DialsFile}). Used from the server thread.
 */
public final class LiveDials {
    private final RavineCarve carve;
    // As the level's files have them, before any dial: each turn starts from these.
    private final RavineSettings loaded;
    private final Map<String, Set<String>> growthGroups;
    private final Function<RavineSettings, RuinPieces> pieces;
    private Dials dials;

    LiveDials(RavineCarve carve, RavineSettings loaded, Map<String, Set<String>> growthGroups, Function<RavineSettings, RuinPieces> pieces, Dials dials) {
        this.carve = carve;
        this.loaded = loaded;
        this.growthGroups = growthGroups;
        this.pieces = pieces;
        this.dials = dials;
    }

    /** Those of a level: one for each of its carves, so none for a level without holes. */
    static List<LiveDials> of(ServerLevel level) {
        return ((RavineFootprintHolder) (Object) level.getChunkSource().randomState()).verdantDeep$liveDials();
    }

    Dials dials() {
        return dials;
    }

    /** Turns the beehives dial for the chunks made from now on. An error, if the settings it gives do not hold, changes nothing. */
    DataResult<RavineSettings> turnBeehives(float dial) {
        Dials turned = dials.withBeehives(dial);
        return turned.applyTo(loaded, growthGroups).ifSuccess(settings -> {
            carve.turnBeehives(settings, pieces.apply(settings));
            dials = turned;
        });
    }
}
