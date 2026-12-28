package dev.syrval.verdantdeep.mixin;

import dev.syrval.verdantdeep.compat.BankSpills;
import dev.syrval.verdantdeep.compat.HazeSurvey;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The placement rule sees loads only. Observe committed edits (including /fill) and flush before the last chunk read. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin implements HazeSurvey.Holder, BankSpills.Holder {
    @Unique
    private HazeSurvey verdantDeep$survey;
    @Unique
    private BankSpills verdantDeep$spills;

    public HazeSurvey verdantDeep$survey() {
        return verdantDeep$survey;
    }

    public void verdantDeep$startSurvey(HazeSurvey survey) {
        verdantDeep$survey = survey;
    }

    public BankSpills verdantDeep$spills() {
        return verdantDeep$spills;
    }

    public void verdantDeep$startSpills(BankSpills spills) {
        verdantDeep$spills = spills;
    }

    @Inject(method = "onBlockStateChange", at = @At("HEAD"))
    private void verdantDeep$edit(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        if (verdantDeep$survey != null && before.canOcclude() != after.canOcclude()) {
            verdantDeep$survey.edit(pos);
        }
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private void verdantDeep$unload(LevelChunk chunk, CallbackInfo ci) {
        if (verdantDeep$survey != null) {
            verdantDeep$survey.unload(chunk);
        }
        if (verdantDeep$spills != null) {
            verdantDeep$spills.unload(chunk.getPos());
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void verdantDeep$update(CallbackInfo ci) {
        if (verdantDeep$survey != null) {
            verdantDeep$survey.tick(32);
        }
    }

    @Inject(method = "saveLevelData", at = @At("HEAD"))
    private void verdantDeep$flush(CallbackInfo ci) {
        if (verdantDeep$survey != null) {
            verdantDeep$survey.tick(Integer.MAX_VALUE);
        }
    }
}
