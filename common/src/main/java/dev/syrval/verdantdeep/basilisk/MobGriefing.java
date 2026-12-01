package dev.syrval.verdantdeep.basilisk;

import java.util.ServiceLoader;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Whether a basilisk may break a block: the {@code mobGriefing} game rule and whatever veto the loader offers (NeoForge's
 * mob griefing and destroy-block events, which claim and protection mods cancel). Fabric has no such veto, so there only the
 * rule applies. One implementation per loader, found through {@link ServiceLoader}.
 */
public interface MobGriefing {
    /** Whether this mob may break blocks at all: the game rule, or the loader's answer that starts from it. */
    boolean mayGrief(ServerLevel level, LivingEntity mob);

    /** Whether this mob may break this one block; asked once {@link #mayGrief} allows griefing. */
    boolean mayBreak(LivingEntity mob, BlockPos pos, BlockState state);

    static MobGriefing get() {
        return Holder.INSTANCE;
    }

    final class Holder {
        private static final MobGriefing INSTANCE = ServiceLoader.load(MobGriefing.class, MobGriefing.class.getClassLoader())
            .findFirst().orElseThrow(() -> new IllegalStateException("No MobGriefing implementation for this loader"));

        private Holder() {}
    }
}
