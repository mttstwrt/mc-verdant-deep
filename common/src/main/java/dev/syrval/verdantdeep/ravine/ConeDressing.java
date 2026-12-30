package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;

/**
 * What a cone holds besides its discs, each part optional: the roots that wind down it (see {@link RootSettings}), the
 * water that falls from disc to disc (see {@link FallSettings}), the curse on going up or down it too fast (see
 * {@link CurseSettings}), the gas of its falls, springs and cavern (see {@link GasSettings}), how far the sun reaches its
 * discs (see {@link SunSettings}), the bowls that catch what its wall lets out of the terrain (see {@link WallBowlSettings}), the
 * large shapes and rock bands in that wall (see {@link WallShapeSettings} and {@link RockBand}), the ruins in its alcoves (see
 * {@link WallRuinSettings}) and the shapes in the slope of
 * its entrance bowl (see {@link EntranceShapeSettings}), and the plants that hang from the wall below its rim (see
 * {@link HangingPlantSettings}). The spider nest count applies separately to the wall and the undersides of discs.
 *
 * In a file they are written beside a hole's other settings, as {@code roots}, {@code falls}, {@code curse}, {@code gas},
 * {@code sun}, {@code wall_bowls}, {@code wall_shapes}, {@code rock_bands}, {@code spider_nests}, {@code wall_ruins},
 * {@code entrance_shapes}, {@code hanging_plants} and {@code regions}. The settings' codec takes at most sixteen fields, so this groups the optional parts together.
 */
public record ConeDressing(
        Optional<RootSettings> roots, Optional<FallSettings> falls, Optional<CurseSettings> curse, Optional<GasSettings> gas, Optional<SunSettings> sun,
        Optional<WallBowlSettings> wallBowls, Optional<WallShapeSettings> wallShapes, List<RockBand> rockBands, float spiderNests, Optional<WallRuinSettings> wallRuins,
        Optional<EntranceShapeSettings> entranceShapes, Optional<HangingPlantSettings> hangingPlants, Optional<RegionSettings> regions) {
    public static final ConeDressing NONE = new ConeDressing(Optional.empty(), Optional.empty());

    static final MapCodec<ConeDressing> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            RootSettings.CODEC.optionalFieldOf("roots").forGetter(ConeDressing::roots),
            FallSettings.CODEC.optionalFieldOf("falls").forGetter(ConeDressing::falls),
            CurseSettings.CODEC.optionalFieldOf("curse").forGetter(ConeDressing::curse),
            GasSettings.CODEC.optionalFieldOf("gas").forGetter(ConeDressing::gas),
            SunSettings.CODEC.optionalFieldOf("sun").forGetter(ConeDressing::sun),
            WallBowlSettings.CODEC.optionalFieldOf("wall_bowls").forGetter(ConeDressing::wallBowls),
            WallShapeSettings.CODEC.optionalFieldOf("wall_shapes").forGetter(ConeDressing::wallShapes),
            RockBand.CODEC.listOf().optionalFieldOf("rock_bands", List.of()).forGetter(ConeDressing::rockBands),
            Codec.floatRange(0, 40).optionalFieldOf("spider_nests", 0F).forGetter(ConeDressing::spiderNests),
            WallRuinSettings.CODEC.optionalFieldOf("wall_ruins").forGetter(ConeDressing::wallRuins),
            EntranceShapeSettings.CODEC.optionalFieldOf("entrance_shapes").forGetter(ConeDressing::entranceShapes),
            HangingPlantSettings.CODEC.optionalFieldOf("hanging_plants").forGetter(ConeDressing::hangingPlants),
            RegionSettings.CODEC.optionalFieldOf("regions").forGetter(ConeDressing::regions)
    ).apply(i, ConeDressing::new));

    public ConeDressing {
        rockBands = List.copyOf(rockBands);
    }

    public ConeDressing(Optional<RootSettings> roots, Optional<FallSettings> falls) {
        this(roots, falls, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), List.of(), 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }
}
