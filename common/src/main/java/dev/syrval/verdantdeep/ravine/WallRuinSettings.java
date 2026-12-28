package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * How many of the alcoves in a cone's wall hold a ruin (see {@link WallRuins}). An alcove that is too small for one, stands
 * askew to the blocks or cannot be seen from a disc across the hole is passed over, so a hole may have fewer.
 *
 * @param share the share of a hole's alcoves to hold a ruin, rounded down
 * @param least the fewest a hole is to have, whatever its share comes to
 */
public record WallRuinSettings(float share, int least) {
    static final int MOST = 64;

    public static final Codec<WallRuinSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1).fieldOf("share").forGetter(WallRuinSettings::share),
            Codec.intRange(0, MOST).fieldOf("least").forGetter(WallRuinSettings::least)
    ).apply(i, WallRuinSettings::new));

    int countOf(int alcoves) {
        return Math.min(alcoves, Math.max(least, (int) (share * alcoves)));
    }
}
