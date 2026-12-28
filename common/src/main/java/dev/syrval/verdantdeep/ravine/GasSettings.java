package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * The gas a hole gives off besides what its discs' themes do (see {@link DiscTheme.Gas}): a fog through the whole of its air,
 * where each fall lands and along its drop, where each spring's water comes down, and over the cavern's floor. Gas is named by
 * its id among the gas library's media. Each source may give a {@code rise}, as a theme's gas may (see {@link DiscTheme.Gas}).
 *
 * @param pullSpeed inward drift in blocks per second
 * @param discFog random localized fog over underground discs
 * @param fog     the haze that fills the hole's air
 * @param falls   gas at each fall
 * @param springs gas where each spring's water comes down on its disc, resting on the pool there
 * @param cavern  gas spread over the cavern's floor, each list entry with draws of its own
 * @param surfaceRate what share of their rate the sources on a surface disc give (see {@link DiscLayout#isSurface}): its
 *                theme's, a fall's that leaves it and a spring's over it. The surface is in daylight, where a thinner
 *                gas reads as much as a thicker one does underground; 1 leaves them as they are
 */
public record GasSettings(Optional<Fog> fog, Optional<Falls> falls, Optional<Source> springs, List<Spread> cavern, float surfaceRate, float pullSpeed, Optional<DiscFog> discFog) {
    /** The most density a source may give each cell a second, as the gas library allows. */
    static final float MOST_RATE = 64;
    /** The most density a fog may have, which is thicker than anything worth seeing through. */
    static final float MOST_DENSITY = 4;
    /** A source's {@code rise}: blocks per second its gas leaves with, up or down, within what the gas library allows. */
    static final Codec<Float> RISE = Codec.floatRange(-16, 16);
    public static final Codec<GasSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Fog.CODEC.optionalFieldOf("fog").forGetter(GasSettings::fog),
            Falls.CODEC.optionalFieldOf("falls").forGetter(GasSettings::falls),
            Source.CODEC.optionalFieldOf("springs").forGetter(GasSettings::springs),
            Spread.CODEC.listOf().optionalFieldOf("cavern", List.of()).forGetter(GasSettings::cavern),
            Codec.floatRange(0, 1).optionalFieldOf("surface_rate", 1F).forGetter(GasSettings::surfaceRate),
            Codec.floatRange(0, 16).optionalFieldOf("pull_speed", 0.4F).forGetter(GasSettings::pullSpeed),
            DiscFog.CODEC.optionalFieldOf("disc_fog").forGetter(GasSettings::discFog)
    ).apply(i, GasSettings::new));

    public GasSettings {
        cavern = List.copyOf(cavern);
    }

    /** Random fog over underground discs; dense draws become more likely towards the hole's floor and may spill over the disc edge. */
    public record DiscFog(ResourceLocation medium, ResourceLocation denseMedium, float minDensity, float maxDensity,
                          float denseDensity, float shallowChance, float deepChance, float height, Optional<SharpFog> sharp, Optional<Spill> spill) {
        static final Codec<DiscFog> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(DiscFog::medium),
                ResourceLocation.CODEC.fieldOf("dense_medium").forGetter(DiscFog::denseMedium),
                Codec.floatRange(0, MOST_DENSITY).fieldOf("min_density").forGetter(DiscFog::minDensity),
                Codec.floatRange(0, MOST_DENSITY).fieldOf("max_density").forGetter(DiscFog::maxDensity),
                Codec.floatRange(0, MOST_DENSITY).fieldOf("dense_density").forGetter(DiscFog::denseDensity),
                Codec.floatRange(0, 1).fieldOf("shallow_chance").forGetter(DiscFog::shallowChance),
                Codec.floatRange(0, 1).fieldOf("deep_chance").forGetter(DiscFog::deepChance),
                Codec.floatRange(1, 32).fieldOf("height").forGetter(DiscFog::height),
                SharpFog.CODEC.optionalFieldOf("sharp").forGetter(DiscFog::sharp),
                Spill.CODEC.optionalFieldOf("spill").forGetter(DiscFog::spill)
        ).apply(i, DiscFog::new));
    }

    /** A share of the dense draws use a simulated bank with a separate medium and a narrower fringe. */
    public record SharpFog(ResourceLocation medium, float chance) {
        static final Codec<SharpFog> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(SharpFog::medium),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(SharpFog::chance)
        ).apply(i, SharpFog::new));
    }

    /**
     * How a dense bank rolls over its disc edge (see {@link DiscSpills}): in fingers about {@code spacing} blocks apart along the
     * edge and no more than {@code most} of them. Each is fed by a cylinder of its own medium, {@code radius} wide and
     * {@code height} tall give or take a third, that stands {@code inset} blocks inside the edge and is pushed out over it at
     * {@code push} blocks per second. The medium decides how the mist falls and how soon it thins out.
     */
    public record Spill(ResourceLocation medium, float spacing, int most, float inset, float radius, float height, float rate, float push) {
        static final Codec<Spill> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(Spill::medium),
                Codec.floatRange(4, 64).fieldOf("spacing").forGetter(Spill::spacing),
                Codec.intRange(1, 16).fieldOf("most").forGetter(Spill::most),
                Codec.floatRange(0, 16).fieldOf("inset").forGetter(Spill::inset),
                Codec.floatRange(0.5F, 8).fieldOf("radius").forGetter(Spill::radius),
                Codec.floatRange(0.5F, 8).fieldOf("height").forGetter(Spill::height),
                Codec.floatRange(0, MOST_RATE).fieldOf("rate").forGetter(Spill::rate),
                Codec.floatRange(0, 8).fieldOf("push").forGetter(Spill::push)
        ).apply(i, Spill::new));
    }

    /**
     * A haze through the whole of a hole's air: a field the gas library draws and never simulates, which costs next to
     * nothing and is drawn at any distance, so the discs above loom out of it and the floor is lost in it from the rim. It is
     * {@code bottom_density} thick at the hole's floor and thins by the same share each block up to {@code top_density} at its
     * top. Of a cone, it fills one from round the cavern and the cone's base at the floor to round its mouth at the top, which
     * holds the whole of the hole; what of it lies in the rock round the hole is never seen, since nothing is seen through
     * rock. Of a ravine, it fills the cavern alone. Over its outermost {@code edge} blocks it thins to nothing; it reaches that
     * far past the hole's walls and below its floor, so that it is at its full thickness where they are. A density is as the
     * library has it: light through {@code n} blocks of it is dimmed to {@code exp(-extinction * density * n)}, the extinction
     * being the medium's.
     *
     * <p>With {@code above_entrance}, a cone's fog stops that many blocks over where its entrance bowl meets the cone (see
     * {@link RimSettings.Collar#depth}) instead of at the lip, so that it thins out across the lowest of the bowl's shelves
     * and leaves the surface's air clear; {@code top_density} is then its density there. A cone without a bowl, or one
     * whose bowl starts nearer the lip than that, has it up to the lip.
     *
     * @param medium how it looks: one of the gas library's media, drawn and never simulated, so only its optics and detail count
     */
    public record Fog(ResourceLocation medium, float bottomDensity, float topDensity, float edge, Optional<Float> aboveEntrance) {
        static final Codec<Fog> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(Fog::medium),
                Codec.floatRange(0, MOST_DENSITY).fieldOf("bottom_density").forGetter(Fog::bottomDensity),
                Codec.floatRange(0, MOST_DENSITY).fieldOf("top_density").forGetter(Fog::topDensity),
                Codec.floatRange(0, 64).optionalFieldOf("edge", 16F).forGetter(Fog::edge),
                Codec.floatRange(0, 256).optionalFieldOf("above_entrance").forGetter(Fog::aboveEntrance)
        ).apply(i, Fog::new));
    }

    /** One source of a gas of a given shape and rate; where it stands is up to what uses it. */
    public record Source(ResourceLocation medium, GasShape shape, float rate, float rise) {
        static final Codec<Source> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(Source::medium),
                GasShape.CODEC.fieldOf("shape").forGetter(Source::shape),
                Codec.floatRange(0, MOST_RATE).fieldOf("rate").forGetter(Source::rate),
                RISE.optionalFieldOf("rise", 0F).forGetter(Source::rise)
        ).apply(i, Source::new));
    }

    /**
     * Gas at a fall: {@code spray} rests on the water it lands in, and {@code curtain} fills a cylinder up the whole drop, as
     * wide as the fall and {@code margin} blocks more on every side, since the falling water itself holds none.
     */
    public record Falls(Optional<Source> spray, Optional<Curtain> curtain) {
        static final Codec<Falls> CODEC = RecordCodecBuilder.create(i -> i.group(
                Source.CODEC.optionalFieldOf("spray").forGetter(Falls::spray),
                Curtain.CODEC.optionalFieldOf("curtain").forGetter(Falls::curtain)
        ).apply(i, Falls::new));
    }

    /** The gas round a fall's drop. */
    public record Curtain(ResourceLocation medium, float margin, float rate, float rise) {
        static final Codec<Curtain> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(Curtain::medium),
                Codec.floatRange(0.5F, 16).optionalFieldOf("margin", 1.5F).forGetter(Curtain::margin),
                Codec.floatRange(0, MOST_RATE).fieldOf("rate").forGetter(Curtain::rate),
                RISE.optionalFieldOf("rise", 0F).forGetter(Curtain::rise)
        ).apply(i, Curtain::new));
    }

    /** Sources resting on a floor, on average one for every {@code every} blocks of it. */
    public record Spread(ResourceLocation medium, int every, GasShape shape, float rate, float rise) {
        static final Codec<Spread> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("medium").forGetter(Spread::medium),
                Codec.intRange(1, DiscTheme.Growth.MOST_EVERY).fieldOf("every").forGetter(Spread::every),
                GasShape.CODEC.fieldOf("shape").forGetter(Spread::shape),
                Codec.floatRange(0, MOST_RATE).fieldOf("rate").forGetter(Spread::rate),
                RISE.optionalFieldOf("rise", 0F).forGetter(Spread::rise)
        ).apply(i, Spread::new));
    }
}
