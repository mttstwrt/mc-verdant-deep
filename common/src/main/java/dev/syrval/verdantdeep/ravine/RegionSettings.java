package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * One region per roughly {@code size} discs. Vertical distances count as horizontal distances divided by {@code reach}.
 * {@code strength} is the chance that a disc follows a region's preference, and {@code contrast} the share of those discs
 * that turn it round.
 */
public record RegionSettings(float size, float reach, float strength, float contrast, float linkShare) {
    RegionSettings(float size, float reach, float strength, float contrast) {
        this(size, reach, strength, contrast, 0);
    }

    static final Codec<RegionSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(1, 512).fieldOf("size").forGetter(RegionSettings::size),
            Codec.floatRange(0.01F, 10).fieldOf("reach").forGetter(RegionSettings::reach),
            Codec.floatRange(0, 1).fieldOf("strength").forGetter(RegionSettings::strength),
            Codec.floatRange(0, 1).fieldOf("contrast").forGetter(RegionSettings::contrast),
            Codec.floatRange(0, 1).optionalFieldOf("link_share", 0F).forGetter(RegionSettings::linkShare)
    ).apply(i, RegionSettings::new));
}
