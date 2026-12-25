package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.RavineFootprint;
import net.minecraft.server.level.ServerLevel;
//? if >=26.1 {
/*import net.minecraft.world.level.levelgen.DensityFunction;
import org.jspecify.annotations.Nullable;
*///?}

/** Added to {@code RandomState} by mixin so each level's noise fill can see that level's ravines. */
public interface RavineFootprintHolder {
    RavineFootprint verdantDeep$footprint();

    void verdantDeep$setFootprint(RavineFootprint footprint);

    //? if >=26.1 {
    /*/^* The final density with the ravines in it, for the noise fill to use in place of its settings' own; null without any. ^/
    @Nullable DensityFunction verdantDeep$finalDensity();

    void verdantDeep$setFinalDensity(DensityFunction finalDensity);
    *///?}

    /** The ravines of a level, for what runs once the level does: the curse, and the gas sent to players. */
    static RavineFootprint of(ServerLevel level) {
        return ((RavineFootprintHolder) (Object) level.getChunkSource().randomState()).verdantDeep$footprint();
    }
}
