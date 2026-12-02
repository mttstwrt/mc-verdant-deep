package dev.syrval.verdantdeep.basilisk.entity.ai;

/**
 * What a basilisk notices, as plain rules with no Minecraft types so tests need no game. BasiliskSenses gathers the inputs
 * from the world: distances, whether two creatures stand on the same disc, sight, and the noise a player made since the last
 * look.
 */
public final class NoticeRules {
    private NoticeRules() {}

    /** The noise a player made since the basilisk last listened. */
    public enum Noise {
        SILENT,
        /** Walking, swimming or climbing: heard only close by. */
        WALKING,
        /** Sprinting, jumping, breaking or placing blocks, or fighting. */
        LOUD
    }

    /** How a basilisk knows where a creature is. */
    public enum Sense {
        NONE,
        SIGHT,
        SOUND,
        /** It was hit by the creature. */
        HURT
    }

    /**
     * The noise from what a player did: a sneaking player makes none, whatever else it does. {@code moved} is any walking,
     * swimming or climbing; {@code loud} is sprinting, a jump, a swing of the arm (breaking or placing a block, or a blow) or a
     * fight.
     */
    public static Noise noise(boolean sneaking, boolean moved, boolean loud) {
        if (sneaking) return Noise.SILENT;
        if (loud) return Noise.LOUD;
        return moved ? Noise.WALKING : Noise.SILENT;
    }

    /**
     * Whether a basilisk perceives a creature {@code distance} blocks away (straight-line, up and down included), and by what.
     * Anywhere on the disc the basilisk stands on counts as in range for sight and loud noise; elsewhere {@code sightRange} and
     * {@code loudRange} apply. Walking is heard only within {@code walkRange}, on the disc or not. Sight wins over sound.
     */
    public static Sense perceive(double distance, boolean onSameDisc, boolean seen, Noise noise,
                                 double sightRange, double loudRange, double walkRange) {
        if (seen && (onSameDisc || distance <= sightRange)) return Sense.SIGHT;
        if (noise == Noise.LOUD && (onSameDisc || distance <= loudRange)) return Sense.SOUND;
        if (noise == Noise.WALKING && distance <= walkRange) return Sense.SOUND;
        return Sense.NONE;
    }
}
