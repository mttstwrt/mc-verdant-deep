package dev.syrval.verdantdeep.mixin;

import dev.syrval.verdantdeep.compat.LiveDials;
import dev.syrval.verdantdeep.compat.RavineFootprintHolder;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import java.util.List;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Carries the level's ravine footprint from the density hook to the noise fill (see NoiseChunkMixin), and its dials to the command that turns them. */
@Mixin(RandomState.class)
abstract class RandomStateMixin implements RavineFootprintHolder {
    // Set once on the server thread before any chunk task runs; volatile keeps the hand-off to worker threads safe.
    @Unique
    private volatile RavineFootprint verdantDeep$footprint;

    // Asked for by a command alone, on the server thread.
    @Unique
    private List<LiveDials> verdantDeep$liveDials = List.of();

    @Override
    public RavineFootprint verdantDeep$footprint() {
        // Superflat skips the density hook, and Mixin can omit the field initializer from RandomState's constructor.
        RavineFootprint footprint = verdantDeep$footprint;
        return footprint == null ? RavineFootprint.NONE : footprint;
    }

    @Override
    public void verdantDeep$setFootprint(RavineFootprint footprint) {
        verdantDeep$footprint = footprint;
    }

    @Override
    public List<LiveDials> verdantDeep$liveDials() {
        return verdantDeep$liveDials;
    }

    @Override
    public void verdantDeep$setLiveDials(List<LiveDials> dials) {
        verdantDeep$liveDials = List.copyOf(dials);
    }
}
