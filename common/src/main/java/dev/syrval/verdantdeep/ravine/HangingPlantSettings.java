package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.biome.Biome;

/**
 * The plants that hang from the wall of a cone at its rim and below it, in curtains with bare wall between them (see
 * {@link HangingPlants}). What a curtain is made of follows the natural biome of the ground just outside its part of the rim.
 *
 * @param reach     blocks below the rim that the lowest plant may hang
 * @param headroom  air kept between a plant and whatever is under it, so that nothing hangs in the way of someone walking there
 * @param stretch   blocks of the rim to each curtain
 * @param cover     the share of the rim that curtains may take at most. Each is drawn narrower than its part of that
 * @param harsh     what hangs where the ground outside is cold or gets no rain or snow
 * @param near      what hangs by the biomes of a tag. The first entry that holds the biome counts
 * @param otherwise what hangs everywhere else
 */
public record HangingPlantSettings(int reach, int headroom, float stretch, float cover, Palette harsh, List<Near> near, Palette otherwise) {
    // Below this vanilla's plains, forests and jungles end and its taigas and snowy lands begin.
    private static final float COLD = 0.3F;

    public enum Kind implements StringRepresentable {
        VINE("vine", false),
        GLOW_BERRIES("glow_berries", false),
        HANGING_ROOTS("hanging_roots", true),
        LICHEN("lichen", true);

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        private final String name;
        private final boolean hardy;

        Kind(String name, boolean hardy) {
            this.name = name;
            this.hardy = hardy;
        }

        /** Whether it may hang under cold or dry ground. */
        public boolean isHardy() {
            return hardy;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** One plant of a palette: how often it is picked against the others, and how many blocks it hangs down, which roots do not use. */
    public record Plant(Kind kind, float weight, InclusiveRange<Integer> length) {
        static final Codec<Plant> CODEC = RecordCodecBuilder.create(i -> i.group(
                Kind.CODEC.fieldOf("kind").forGetter(Plant::kind),
                Codec.floatRange(0, 1000).fieldOf("weight").forGetter(Plant::weight),
                InclusiveRange.codec(Codec.intRange(1, 64)).optionalFieldOf("length", new InclusiveRange<>(1, 1)).forGetter(Plant::length)
        ).apply(i, Plant::new));
    }

    /** What a curtain is made of. {@code density} is the share of its columns that hold a plant at its middle; it thins out to the sides. */
    public record Palette(float density, List<Plant> plants) {
        static final MapCodec<Palette> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, 1).fieldOf("density").forGetter(Palette::density),
                Plant.CODEC.listOf().fieldOf("plants").forGetter(Palette::plants)
        ).apply(i, Palette::new));
        static final Codec<Palette> CODEC = MAP_CODEC.codec();

        public Palette {
            plants = List.copyOf(plants);
        }

        /** The plant a uniform draw in [0, 1) picks, or none from a palette without any. */
        Optional<Plant> pick(double unit) {
            double left = 0;
            for (Plant plant : plants) {
                left += plant.weight();
            }
            left *= unit;
            for (Plant plant : plants) {
                left -= plant.weight();
                if (left < 0) {
                    return Optional.of(plant);
                }
            }
            return Optional.empty();
        }
    }

    public record Near(TagKey<Biome> biomes, Palette palette) {
        static final Codec<Near> CODEC = RecordCodecBuilder.create(i -> i.group(
                TagKey.hashedCodec(Registries.BIOME).fieldOf("biomes").forGetter(Near::biomes),
                Palette.MAP_CODEC.forGetter(Near::palette)
        ).apply(i, Near::new));
    }

    public static final Codec<HangingPlantSettings> CODEC = RecordCodecBuilder.<HangingPlantSettings>create(i -> i.group(
            Codec.intRange(1, 64).fieldOf("reach").forGetter(HangingPlantSettings::reach),
            Codec.intRange(0, 16).fieldOf("headroom").forGetter(HangingPlantSettings::headroom),
            Codec.floatRange(4, 256).fieldOf("stretch").forGetter(HangingPlantSettings::stretch),
            Codec.floatRange(0, 1).fieldOf("cover").forGetter(HangingPlantSettings::cover),
            Palette.CODEC.fieldOf("harsh").forGetter(HangingPlantSettings::harsh),
            Near.CODEC.listOf().optionalFieldOf("near", List.of()).forGetter(HangingPlantSettings::near),
            Palette.CODEC.fieldOf("otherwise").forGetter(HangingPlantSettings::otherwise)
    ).apply(i, HangingPlantSettings::new)).validate(HangingPlantSettings::validate);

    public HangingPlantSettings {
        near = List.copyOf(near);
    }

    private static DataResult<HangingPlantSettings> validate(HangingPlantSettings s) {
        return s.harsh.plants().stream().allMatch(plant -> plant.kind().isHardy()) ? DataResult.success(s)
                : DataResult.error(() -> "hanging_plants.harsh may hold only hanging_roots and lichen");
    }

    /** Whether ground of this biome is too cold or too dry for anything but the hardy plants to hang under it. */
    static boolean isHarsh(Biome biome) {
        return biome.getBaseTemperature() < COLD || !biome.hasPrecipitation();
    }

    Palette paletteBy(Holder<Biome> biome) {
        for (Near entry : near) {
            if (biome.is(entry.biomes())) {
                return entry.palette();
            }
        }
        return otherwise;
    }
}
