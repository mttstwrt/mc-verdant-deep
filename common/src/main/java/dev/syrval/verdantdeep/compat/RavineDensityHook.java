package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.DataResult;
import dev.architectury.platform.Platform;
import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.ConeSettings;
import dev.syrval.verdantdeep.ravine.Dials;
import dev.syrval.verdantdeep.ravine.RavineBounds;
import dev.syrval.verdantdeep.ravine.RavineCarve;
import dev.syrval.verdantdeep.ravine.RavineCell;
import dev.syrval.verdantdeep.ravine.LandCheck;
import dev.syrval.verdantdeep.ravine.NaturalBiomes;
import dev.syrval.verdantdeep.ravine.RavineCells;
import dev.syrval.verdantdeep.ravine.DiscShape;
import dev.syrval.verdantdeep.ravine.DiscTheme;
import dev.syrval.verdantdeep.ravine.RavinePlacement;
import dev.syrval.verdantdeep.ravine.RavineEnvironment;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import dev.syrval.verdantdeep.ravine.RavineSettings;
import dev.syrval.verdantdeep.ravine.RavineShape;
import dev.syrval.verdantdeep.ravine.RimSettings;
import dev.syrval.verdantdeep.ravine.RuinPieces;
import dev.syrval.verdantdeep.ravine.SurfaceProbe;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Wraps the final density of every noise-settings in {@code #verdant_deep:carved} with
 * {@code min(original, verdant_deep:ravine/carve)} when a level's {@link RandomState} is created. The wrap happens
 * at runtime, so whichever terrain source owns the noise-settings (vanilla, Larion, ...) is kept as is.
 */
public final class RavineDensityHook {
    private static final TagKey<NoiseGeneratorSettings> CARVED = TagKey.create(Registries.NOISE_SETTINGS, VerdantDeep.id("carved"));
    private static final ResourceKey<DensityFunction> CARVE = ResourceKey.create(Registries.DENSITY_FUNCTION, VerdantDeep.id("ravine/carve"));
    // The world-load log covers this many cells from the origin, each way.
    private static final int LOGGED_CELLS = 3;
    // A tag of configured features under this folder of the mod's is a group of growth, with a dial of the rest of its name.
    private static final String DIAL_TAGS = "dial/";

    private RavineDensityHook() {}

    public static RandomState createRandomState(
            RegistryAccess registries,
            ChunkGenerator generator,
            LevelHeightAccessor level,
            StructureTemplateManager templates,
            NoiseGeneratorSettings settings,
            long seed,
            Function<NoiseGeneratorSettings, RandomState> factory) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise) || !noise.generatorSettings().is(CARVED)) {
            return factory.apply(settings);
        }
        var carve = registries.registryOrThrow(Registries.DENSITY_FUNCTION).getHolder(CARVE).map(Holder::value);
        if (carve.isEmpty()) {
            VerdantDeep.LOGGER.error("Density function {} is missing; ravines are disabled", CARVE.location());
            return factory.apply(settings);
        }
        List<RavineCarve> seeded = new ArrayList<>();
        List<LiveDials> live = new ArrayList<>();
        Function<RavineSettings, RuinPieces> pieces = turned -> DiscRuinPieces.of(
                registries, id -> templates.get(id).map(template -> template.save(new CompoundTag())), turned.discThemes());
        var context = new WorldGenerationContext(generator, level);
        boolean[] invalid = {false};
        DensityFunction seededCarve = carve.get().mapAll(function -> {
            if (!(function instanceof RavineCarve loaded)) {
                return function;
            }
            Map<String, Set<String>> groups = growthGroups(registries.registryOrThrow(Registries.CONFIGURED_FEATURE));
            Dialled dialled = turnedByDials(groups, loaded);
            RavineCarve ravine = dialled.carve();
            Optional<RavineBounds> bounds = ravine.settings().resolveBounds(context);
            if (bounds.isEmpty()) {
                invalid[0] = true;
                return function;
            }
            RavineCarve bound = ravine.bind(seed, bounds.get());
            seeded.add(bound);
            live.add(new LiveDials(bound, loaded.settings(), groups, pieces, dialled.dials()));
            return bound;
        });
        if (invalid[0]) {
            VerdantDeep.LOGGER.error("Ravine top is not above its floor in this level's height range; ravines are disabled");
            return factory.apply(settings);
        }
        DensityFunction carved = DensityFunctions.min(settings.noiseRouter().finalDensity(), seededCarve);
        // The discs' platforms and stems are rock the terrain may not have (a cave, or above the surface), so they are added with max.
        DensityFunction finalDensity = seededCarve instanceof RavineCarve single ? DensityFunctions.max(carved, single.rock()) : carved;
        RandomState state = factory.apply(withFinalDensity(settings, finalDensity));
        // A top that follows the ground needs the ground as it is without the carve, and so do the wall's large shapes, which
        // stand only where the terrain has rock. The level's own settings, wired once more with the same seed, give exactly that.
        SurfaceProbe ground = seeded.stream().anyMatch(ravine -> rimOf(ravine).isPresent() || ravine.settings().dressing().wallShapes().isPresent())
                ? TerrainSurface.of(settings.noiseSettings(), factory.apply(settings).router().finalDensity())
                : SurfaceProbe.SOLID;
        installLevelBindings(registries, generator, level, templates, settings, state, ground, seeded, pieces);
        ((RavineFootprintHolder) (Object) state).verdantDeep$setLiveDials(live);
        return state;
    }

    /** A carve as {@code dials} have turned it: all at 1 where what the file asked for could not be used. */
    private record Dialled(RavineCarve carve, Dials dials) {}

    /**
     * The carve with its settings as the owner's dials turn them (see {@link Dials}), before anything is made from them. The
     * registry keeps the settings as they were loaded, which is all the city's placement reads of them. What the dials give
     * that the settings' own rules refuse is not used at all, rather than in part.
     */
    private static Dialled turnedByDials(Map<String, Set<String>> groups, RavineCarve ravine) {
        Dials dials = DialsFile.read(Platform.getConfigFolder(), groups.keySet(), Dials.themeNames(ravine.settings()));
        if (dials.isNeutral()) {
            VerdantDeep.LOGGER.info("Dials: all at 1");
            return new Dialled(ravine, dials);
        }
        DataResult<RavineSettings> turned = dials.applyTo(ravine.settings(), groups);
        if (turned.isError()) {
            VerdantDeep.LOGGER.error(
                    "Dials {} give settings that do not hold ({}); the level loads with every dial at 1",
                    dials.turned(), turned.error().map(DataResult.Error::message).orElse(""));
            return new Dialled(ravine, Dials.NEUTRAL);
        }
        VerdantDeep.LOGGER.info("Dials: {}", dials.turned());
        return new Dialled(RavineCarve.of(turned.getOrThrow()), dials);
    }

    private static Map<String, Set<String>> growthGroups(Registry<ConfiguredFeature<?, ?>> features) {
        Map<String, Set<String>> groups = new HashMap<>();
        features.getTags().forEach(tag -> {
            ResourceLocation id = tag.getFirst().location();
            if (id.getNamespace().equals(VerdantDeep.MOD_ID) && id.getPath().startsWith(DIAL_TAGS)) {
                groups.put(id.getPath().substring(DIAL_TAGS.length()), tag.getSecond().stream()
                        .flatMap(feature -> feature.unwrapKey().stream())
                        .map(key -> key.location().toString())
                        .collect(Collectors.toUnmodifiableSet()));
            }
        });
        return groups;
    }

    private static Optional<RimSettings> rimOf(RavineCarve carve) {
        return carve.settings().cone().flatMap(ConeSettings::rim);
    }

    // The land check and the biomes need the finished RandomState (climate sampler) and the level's registries; the ruins and
    // the city need its templates as well.
    private static void installLevelBindings(
            RegistryAccess registries,
            ChunkGenerator generator,
            LevelHeightAccessor level,
            StructureTemplateManager templates,
            NoiseGeneratorSettings settings,
            RandomState state,
            SurfaceProbe ground,
            List<RavineCarve> carves,
            Function<RavineSettings, RuinPieces> pieces) {
        Registry<Biome> biomes = registries.registryOrThrow(Registries.BIOME);
        Registry<ConfiguredFeature<?, ?>> features = registries.registryOrThrow(Registries.CONFIGURED_FEATURE);
        List<RavineFootprint.Region> regions = new ArrayList<>();
        for (RavineCarve carve : carves) {
            RavineEnvironment environment = carve.settings().environment();
            carve.restrictToLand(landCheck(generator.getBiomeSource(), state.sampler(), settings.seaLevel(), environment.forbiddenBiomes()));
            carve.followGround(ground, settings.seaLevel());
            carve.readBiomes(naturalBiomes(generator.getBiomeSource(), state.sampler()));
            regions.add(new RavineFootprint.Region(carve, cavernBiome(biomes, environment), discBiomes(biomes, carve.settings().discThemes())));
            warnOfMissingGrowth(features, carve.settings().discThemes());
            carve.furnishRuins(pieces.apply(carve.settings()));
            carve.keepClearOf(new CityPlan(registries, generator, state, templates, carve.seed(), level));
            bindInheritance(biomes, carve.settings().discThemes());
            logSettings(carve.settings());
            logRavinesNearOrigin(carve, settings.seaLevel());
        }
        ((RavineFootprintHolder) (Object) state).verdantDeep$setFootprint(RavineFootprint.of(regions));
    }

    // Sampled at sea level: over ocean that is an ocean biome, over land it is a surface or cave biome.
    private static LandCheck landCheck(BiomeSource source, Climate.Sampler sampler, int sampleY, TagKey<Biome> forbidden) {
        return (x, z) -> !source.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(sampleY), QuartPos.fromBlock(z), sampler).is(forbidden);
    }

    // The biome source itself, which the footprint's biomes are painted over only as chunks fill theirs.
    private static NaturalBiomes naturalBiomes(BiomeSource source, Climate.Sampler sampler) {
        return (x, y, z) -> Optional.of(source.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), sampler));
    }

    private static Optional<Holder<Biome>> cavernBiome(Registry<Biome> biomes, RavineEnvironment environment) {
        return environment.cavernBiome().flatMap(key -> {
            Optional<Holder<Biome>> biome = biomes.getHolder(key).map(holder -> holder);
            if (biome.isEmpty()) {
                VerdantDeep.LOGGER.warn("Cavern biome {} does not exist; the cavern keeps its natural biome", key.location());
            }
            return biome;
        });
    }

    // A theme whose biome is missing still gives its discs their material and growth; they keep the biome they lie in.
    private static Map<ResourceKey<Biome>, Holder<Biome>> discBiomes(Registry<Biome> biomes, List<DiscTheme> themes) {
        Map<ResourceKey<Biome>, Holder<Biome>> found = new HashMap<>();
        for (DiscTheme theme : themes) {
            theme.biome().ifPresent(key -> biomes.getHolder(key).ifPresentOrElse(
                    holder -> found.put(key, holder),
                    () -> VerdantDeep.LOGGER.warn("Disc biome {} does not exist; discs of that theme keep the biome they lie in", key.location())));
        }
        return found;
    }

    /**
     * Points each inheriting disc biome at its parent. Only vanilla-style biomes are parents: a disc biome is never one, which
     * also rules out two of them inheriting from each other.
     */
    private static void bindInheritance(Registry<Biome> biomes, List<DiscTheme> themes) {
        for (DiscTheme theme : themes) {
            if (theme.inherits().isEmpty() || theme.biome().isEmpty()) {
                continue;
            }
            DiscTheme.Inherits inherits = theme.inherits().get();
            Optional<Holder.Reference<Biome>> child = biomes.getHolder(theme.biome().get());
            Optional<Holder.Reference<Biome>> parent = biomes.getHolder(inherits.biome());
            boolean parentIsADiscBiome = themes.stream().anyMatch(other -> other.biome().filter(inherits.biome()::equals).isPresent());
            if (child.isEmpty() || parent.isEmpty() || parentIsADiscBiome) {
                VerdantDeep.LOGGER.warn(
                        "Disc biome {} cannot inherit from {}: {}", theme.biome().get().location(), inherits.biome().location(),
                        parentIsADiscBiome ? "that is a disc biome itself" : "one of the two does not exist");
                continue;
            }
            Set<EntityType<?>> withoutSpawns = new HashSet<>();
            for (ResourceLocation id : inherits.withoutSpawns()) {
                BuiltInRegistries.ENTITY_TYPE.getOptional(id).ifPresentOrElse(
                        withoutSpawns::add,
                        () -> VerdantDeep.LOGGER.warn("Mob {} does not exist; a disc theme's leaving it out changes nothing", id));
            }
            ((InheritingBiome) (Object) child.get().value()).verdantDeep$inheritFrom(parent.get(), withoutSpawns);
            var inherited = parent.get().value().getGenerationSettings().features();
            long grown = inherits.stages().stream().filter(stage -> stage.ordinal() < inherited.size())
                    .mapToLong(stage -> inherited.get(stage.ordinal()).stream().filter(f -> f.unwrapKey().filter(inherits.withoutFeatures()::contains).isEmpty()).count())
                    .sum();
            // Read back through the child, which shows what its spawn lists have become.
            VerdantDeep.LOGGER.info(
                    "Disc biome {} inherits from {}: {} features in {}, and {} spawn entries where the parent has {}{}",
                    theme.biome().get().location(), inherits.biome().location(), grown, inherits.stages(),
                    spawnEntries(child.get().value()), spawnEntries(parent.get().value()),
                    inherits.withoutSpawns().isEmpty() ? "" : " (left out: " + inherits.withoutSpawns() + ")");
        }
    }

    private static long spawnEntries(Biome biome) {
        return Arrays.stream(MobCategory.values()).mapToLong(category -> biome.getMobSettings().getMobs(category).unwrap().size()).sum();
    }

    private static void warnOfMissingGrowth(Registry<ConfiguredFeature<?, ?>> features, List<DiscTheme> themes) {
        for (DiscTheme theme : themes) {
            for (DiscTheme.Growth growth : theme.growth()) {
                if (features.getHolder(growth.feature()).isEmpty()) {
                    VerdantDeep.LOGGER.warn("Configured feature {} does not exist; a disc theme's growth of it is skipped", growth.feature().location());
                }
            }
        }
    }

    // disableMobGeneration() is deprecated by Mojang but still a record component, so copying the record needs it.
    @SuppressWarnings("deprecation")
    private static NoiseGeneratorSettings withFinalDensity(NoiseGeneratorSettings settings, DensityFunction finalDensity) {
        NoiseRouter r = settings.noiseRouter();
        NoiseRouter router = new NoiseRouter(
                r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), finalDensity, r.veinToggle(), r.veinRidged(), r.veinGap());
        return new NoiseGeneratorSettings(
                settings.noiseSettings(), settings.defaultBlock(), settings.defaultFluid(), router,
                settings.surfaceRule(), settings.spawnTarget(), settings.seaLevel(), settings.disableMobGeneration(),
                settings.aquifersEnabled(), settings.oreVeinsEnabled(), settings.useLegacyRandomSource());
    }

    // Shows which values the world actually loaded: a datapack's carve.json replaces the mod's, and this is how to tell.
    private static void logSettings(RavineSettings s) {
        DiscShape discs = s.discs();
        VerdantDeep.LOGGER.info(
                "Ravine settings: size_bias {}, edge falloff {}, discs (radius {}-{}, height ratio {}, floor thickness {}, stem fraction {}, stem radius {}-{}, funnel scale {}, root spread {}, root scale {}, bowl depth {}-{})",
                s.sizeBias(), s.edgeFalloff(), discs.minRadius(), discs.maxRadius(), discs.heightRatio(), discs.floorThickness(),
                discs.stemFraction(), discs.minStemRadius(), discs.maxStemRadius(), discs.funnelScale(), discs.rootSpread(), discs.rootScale(),
                discs.minBowlDepth(), discs.maxBowlDepth());
        VerdantDeep.LOGGER.info(
                "Disc themes: {}{}", s.discThemes().size(),
                s.discThemes().isEmpty() ? " (every disc is the terrain's own rock)" : " " + s.discThemes().stream()
                        .map(theme -> theme.biome().map(key -> key.location().toString()).orElse("no biome")).toList());
        s.ravine().ifPresent(ravine -> {
            RavinePlacement p = ravine.placement();
            VerdantDeep.LOGGER.info(
                    "Ravine: spacing {}, row spacing {}, row jitter {}, large offset bonus {}, max overshoot {}, side stagger {}, curvature (bend {}, wiggle {}, lean {}, bow {})",
                    p.spacing(), p.rowSpacing(), p.rowJitter(), p.largeOffsetBonus(), p.maxOvershoot(), p.sideStagger(),
                    ravine.curvature().maxBend(), ravine.curvature().maxWiggle(), ravine.curvature().maxLean(), ravine.curvature().maxBow());
        });
        s.cone().ifPresent(cone -> VerdantDeep.LOGGER.info("Cone: {}, wall noise {}", cone, s.wallNoise().layers()));
        s.dressing().wallShapes().ifPresentOrElse(
                shapes -> VerdantDeep.LOGGER.info("Wall shapes: {}", shapes), () -> VerdantDeep.LOGGER.info("Wall shapes: none"));
        s.dressing().hangingPlants().ifPresentOrElse(
                plants -> VerdantDeep.LOGGER.info("Hanging plants: {}", plants), () -> VerdantDeep.LOGGER.info("Hanging plants: none"));
        s.roots().ifPresentOrElse(
                roots -> VerdantDeep.LOGGER.info(
                        "Roots: {}, {}, {}, {}, floor run {}, winding {}, min radius {}, wood reach {}, wood blend {}",
                        roots.great(), roots.crossing(), roots.branches(), roots.links(), roots.floorRun(), roots.winding(), roots.minRadius(),
                        roots.woodReach(), roots.woodBlend()),
                () -> VerdantDeep.LOGGER.info("Roots: none"));
        s.falls().ifPresentOrElse(falls -> VerdantDeep.LOGGER.info("Falls: {}", falls), () -> VerdantDeep.LOGGER.info("Falls: none"));
        s.curse().ifPresentOrElse(curse -> VerdantDeep.LOGGER.info("Curse: {}", curse), () -> VerdantDeep.LOGGER.info("Curse: none"));
    }

    /**
     * Lists the ravines in the cells nearest the origin, and counts the cells there whose hash holds one that the level does not
     * allow: how many of those there are is what {@code min_above_sea}, {@code chance} and {@code cell_size} are tuned by.
     */
    private static void logRavinesNearOrigin(RavineCarve carve, int seaLevel) {
        // The ground is not read above the top, so ground that has to stand higher than that is never found.
        rimOf(carve).filter(rim -> seaLevel + rim.minAboveSea() > carve.bounds().topY()).ifPresent(rim -> VerdantDeep.LOGGER.error(
                "The rim's min_above_sea {} over a sea at {} is above the ravine's top {}; no ravine can generate",
                rim.minAboveSea(), seaLevel, carve.bounds().topY()));
        int drawn = 0;
        int held = 0;
        for (int cellX = -LOGGED_CELLS; cellX < LOGGED_CELLS; cellX++) {
            for (int cellZ = -LOGGED_CELLS; cellZ < LOGGED_CELLS; cellZ++) {
                Optional<RavineCell> cell = RavineCells.at(carve.seed(), carve.settings(), cellX, cellZ);
                Optional<RavineBounds> bounds = cell.flatMap(carve::boundsOf);
                drawn += cell.isPresent() ? 1 : 0;
                if (bounds.isEmpty()) {
                    continue;
                }
                held++;
                VerdantDeep.LOGGER.info(
                        "Ravine centre at x={} z={} (floor y={}, top y={}, mouth's edge up to y={}, {} long, {} wide, {} rows of discs or layers of structures)",
                        Math.round(cell.get().centreX()), Math.round(cell.get().centreZ()), bounds.get().floorY(), bounds.get().topY(),
                        bounds.get().highestEdge(), Math.round(cell.get().halfLength() * 2), Math.round(cell.get().halfWidth() * 2),
                        RavineShape.discRows(carve.settings(), bounds.get()));
            }
        }
        VerdantDeep.LOGGER.info(
                "Ravines within {} blocks of the origin each way: {}, in {} cells drawn for one (the rest are ocean, river or beach, or ground too near sea level for the rim's min_above_sea)",
                LOGGED_CELLS * carve.settings().cellSize(), held, drawn);
    }
}
