package dev.syrval.verdantdeep.fabric;

import dev.syrval.verdantdeep.basilisk.MobGriefing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
//? if <26.1 {
import net.minecraft.world.level.GameRules;
//?} else
/*import net.minecraft.world.level.gamerules.GameRules;*/
import net.minecraft.world.level.block.state.BlockState;

/** Fabric API has no mob griefing veto, so only the game rule decides. */
public final class FabricMobGriefing implements MobGriefing {
    @Override
    public boolean mayGrief(ServerLevel level, LivingEntity mob) {
        //? if <26.1 {
        return level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        //?} else
        /*return level.getGameRules().get(GameRules.MOB_GRIEFING);*/
    }

    @Override
    public boolean mayBreak(LivingEntity mob, BlockPos pos, BlockState state) {
        return true;
    }
}
