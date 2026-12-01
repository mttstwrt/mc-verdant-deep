package dev.syrval.verdantdeep.neoforge;

import dev.syrval.verdantdeep.basilisk.MobGriefing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.EventHooks;

/** NeoForge: EntityMobGriefingEvent for the mob, LivingDestroyBlockEvent for each block. */
public final class NeoForgeMobGriefing implements MobGriefing {
    @Override
    public boolean mayGrief(ServerLevel level, LivingEntity mob) {
        return EventHooks.canEntityGrief(level, mob);
    }

    @Override
    public boolean mayBreak(LivingEntity mob, BlockPos pos, BlockState state) {
        return EventHooks.onEntityDestroyBlock(mob, pos, state);
    }
}
