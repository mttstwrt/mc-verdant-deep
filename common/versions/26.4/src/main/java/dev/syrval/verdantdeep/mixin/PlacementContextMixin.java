package dev.syrval.verdantdeep.mixin;

import dev.syrval.verdantdeep.compat.DiscPlacement;
import dev.syrval.verdantdeep.ravine.DiscPlot;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Placement on a disc: every placement rule finds the ground through this one method (see {@link DiscPlacement}). */
@Mixin(PlacementContext.class)
abstract class PlacementContextMixin implements DiscPlacement.OnPlot {
    @Shadow
    @Final
    private WorldGenLevel level;

    // Null for every context but the mod's own.
    @Unique
    private @Nullable DiscPlot verdantDeep$plot;

    @Override
    public void verdantDeep$placeOn(DiscPlot plot) {
        verdantDeep$plot = plot;
    }

    @Inject(method = "getHeight", at = @At("HEAD"), cancellable = true)
    private void verdantDeep$groundOfTheDisc(Heightmap.Types heightmap, int x, int z, CallbackInfoReturnable<Integer> cir) {
        if (verdantDeep$plot != null) {
            cir.setReturnValue(DiscPlacement.heightOn(verdantDeep$plot, level, heightmap, x, z));
        }
    }
}
