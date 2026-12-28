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

/** Hive, spider nest and shelter dials can change on the server thread while a level runs. */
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

    DataResult<Dials> turn(Dials desired) {
        Dials turned = dials.withLive(desired.beehives(), desired.spiderNests(), desired.shelter());
        // A haze adjustment needs neither a settings round trip nor a rebuild of cached disc layouts.
        if (turned.beehives() == dials.beehives() && turned.spiderNests() == dials.spiderNests()) {
            dials = turned;
            return DataResult.success(turned);
        }
        return turned.applyTo(loaded, growthGroups).map(settings -> {
            carve.turnLiveDials(settings, pieces.apply(settings));
            dials = turned;
            return turned;
        });
    }
}
