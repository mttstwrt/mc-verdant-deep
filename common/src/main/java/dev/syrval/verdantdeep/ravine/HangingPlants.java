package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.biome.Biome;

/**
 * Where plants are to hang from the wall of one hole, below its rim (see {@link HangingPlantSettings}). The rim is divided into
 * even stretches with one curtain in each, so that every side has some and bare wall lies between them, and each column of a
 * curtain draws its plant from the cell's hash. Only the blocks tell where in the column there is something to hang from, so
 * that is left to whoever places them.
 */
public final class HangingPlants {
    private static final int HASH = 2_700_000;
    private static final int WIDTH = HASH + 100;
    private static final int PLACE = HASH + 500;
    private static final int KIND = HASH + 1_000;
    private static final int DENSITY = HASH + 1_001;
    private static final int LENGTH = HASH + 1_002;
    // A curtain is drawn from this share of its room up to all of it.
    private static final double NARROWEST = 0.7;
    // Blocks round the rim to each reading of the biome outside, which has one value to every four.
    private static final double READING = 4;
    // Blocks outside the rim where it is read. The first is the biome a stretch goes by, and harsh ground at any counts.
    private static final double[] OUTSIDE = {4, 9, 14};
    // Surface shelves and overhangs carry plants this far in from the rim. Further in they no longer look like its edge.
    private static final double INWARD = 14;
    // Read from so far above the hole's top that no mountain beside it hides its ground, and this far over the ground, where
    // no cave biome is the nearer one.
    private static final int SKY = 160;
    private static final int OVER_GROUND = 8;
    // Plants of one kind hang together in clumps about this wide.
    private static final double CLUMP = 4;
    private static final double CHUNK_RADIUS = Math.hypot(7.5, 7.5);

    /** What a column is given to hang: from the first place at or below {@code top} that holds it, and no lower than {@code bottom}. */
    @FunctionalInterface
    public interface Sink {
        void accept(int x, int z, int top, int bottom, int headroom, HangingPlantSettings.Kind kind, int length);
    }

    /** A column under cold or dry ground, between the rim and as far down as plants hang from it. */
    @FunctionalInterface
    public interface ColumnSink {
        void accept(int x, int z, int top, int bottom);
    }

    private record Reading(int x, int y, int z, Optional<Holder<Biome>> biome, boolean harsh) {}

    private record Curtain(double middle, double half) {}

    private final HangingPlantSettings settings;
    private final RavineCell cell;
    private final double rim;
    private final double axisAir;
    private final double innermost;
    private final double outermost;
    private final List<Reading> readings;
    private final List<HangingPlantSettings.Palette> palettes;
    private final List<Curtain> curtains;

    private HangingPlants(HangingPlantSettings settings, RavineCell cell, double rim, double axisAir, double innermost, double outermost,
                          List<Reading> readings, List<HangingPlantSettings.Palette> palettes, List<Curtain> curtains) {
        this.settings = settings;
        this.cell = cell;
        this.rim = rim;
        this.axisAir = axisAir;
        this.innermost = innermost;
        this.outermost = outermost;
        this.readings = readings;
        this.palettes = palettes;
        this.curtains = curtains;
    }

    static HangingPlants of(HangingPlantSettings plants, RavineSettings settings, ConeSettings cone, RavineBounds bounds, RavineCell cell,
                            SurfaceProbe ground, NaturalBiomes biomes) {
        double rim = ConeShape.entranceFloor(cone, bounds, cell);
        double radius = ConeShape.radiusAt(settings, cone, bounds, rim);
        double noise = settings.wallNoise().maxDisplacement();
        double around = 2 * Math.PI * radius;
        int count = Math.max(4, (int) Math.ceil(around / READING));
        List<Reading> readings = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            readings.add(read(bounds, cell, radius, (i + 0.5) / count, ground, biomes));
        }
        List<HangingPlantSettings.Palette> palettes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Reading here = readings.get(i);
            // The readings to either side count too, so that no vine hangs under the very edge of the snow.
            boolean harsh = here.harsh() || readings.get((i + 1) % count).harsh() || readings.get((i + count - 1) % count).harsh();
            palettes.add(harsh ? plants.harsh() : here.biome().map(plants::paletteBy).orElse(plants.otherwise()));
        }
        int stretches = Math.max(1, (int) Math.round(around / plants.stretch()));
        List<Curtain> curtains = new ArrayList<>(stretches);
        for (int i = 0; i < stretches; i++) {
            double width = plants.cover() * (NARROWEST + (1 - NARROWEST) * RavineCells.unit(cell.hash(), WIDTH + i));
            double start = i + (1 - width) * RavineCells.unit(cell.hash(), PLACE + i);
            curtains.add(new Curtain((start + width / 2) / stretches, width / 2 / stretches));
        }
        double lowest = ConeShape.radiusAt(settings, cone, bounds, rim - plants.reach());
        return new HangingPlants(plants, cell, rim, ConeShape.clearAt(cone, bounds, rim), radius - INWARD, lowest + noise,
                List.copyOf(readings), List.copyOf(palettes), List.copyOf(curtains));
    }

    private static Reading read(RavineBounds bounds, RavineCell cell, double radius, double turn, SurfaceProbe ground, NaturalBiomes biomes) {
        Reading first = null;
        boolean harsh = false;
        for (double out : OUTSIDE) {
            int x = (int) Math.floor(cell.centreX() + (radius + out) * Math.cos(2 * Math.PI * turn));
            int z = (int) Math.floor(cell.centreZ() + (radius + out) * Math.sin(2 * Math.PI * turn));
            int y = ground.heightAt(x, z, bounds.topY() + SKY);
            Optional<Holder<Biome>> biome = biomes.at(x, y + OVER_GROUND, z);
            harsh |= biome.isPresent() && HangingPlantSettings.isHarsh(biome.get().value());
            if (first == null) {
                first = new Reading(x, y, z, biome, false);
            }
        }
        return new Reading(first.x(), first.y(), first.z(), first.biome(), harsh);
    }

    void forEach(int minX, int minZ, Sink sink) {
        forEachColumn(innermost, minX, minZ, (x, z, top, bottom) -> {
            double turn = ConeShape.turnOf(cell, x + 0.5, z + 0.5);
            double within = withinCurtain(turn);
            HangingPlantSettings.Palette palette = paletteAt(turn);
            if (within <= 0 || RavineCells.unitAt(cell.hash(), DENSITY, x, z) >= palette.density() * Math.min(1, 2 * within)) {
                return;
            }
            double kind = RavineCells.shareBelow(RavineCells.smoothOver(cell.hash(), KIND, x, z, CLUMP));
            palette.pick(Math.min(kind, Math.nextDown(1.0))).ifPresent(plant -> sink.accept(x, z, top, bottom, settings.headroom(), plant.kind(),
                    lengthOf(plant.length(), within, RavineCells.unitAt(cell.hash(), LENGTH, x, z))));
        });
    }

    void forEachHarsh(int minX, int minZ, ColumnSink sink) {
        // The whole underside of a shelf, as far in as rock reaches: what hangs there is in plain sight against the snow.
        forEachColumn(axisAir, minX, minZ, (x, z, top, bottom) -> {
            if (paletteAt(ConeShape.turnOf(cell, x + 0.5, z + 0.5)) == settings.harsh()) {
                sink.accept(x, z, top, bottom);
            }
        });
    }

    private void forEachColumn(double inner, int minX, int minZ, ColumnSink sink) {
        double centre = cell.distanceToCentre(minX + 7.5, minZ + 7.5);
        if (centre < inner - CHUNK_RADIUS || centre > outermost + CHUNK_RADIUS) {
            return;
        }
        // A block's own height is its underside, so the first under the rim starts below it and the last ends within reach.
        int top = (int) Math.ceil(rim) - 1;
        int bottom = (int) Math.ceil(rim - settings.reach());
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                double radial = cell.distanceToCentre(x, z);
                if (radial >= inner && radial <= outermost) {
                    sink.accept(x, z, top, bottom);
                }
            }
        }
    }

    private HangingPlantSettings.Palette paletteAt(double turn) {
        return palettes.get(Math.min((int) (turn * palettes.size()), palettes.size() - 1));
    }

    // Longest towards the middle of a curtain, so that its lower edge is ragged and rises to the sides.
    private static int lengthOf(InclusiveRange<Integer> length, double within, double unit) {
        int more = length.maxInclusive() - length.minInclusive() + 1;
        return length.minInclusive() + (int) (more * unit * (0.4 + 0.6 * within));
    }

    // 1 at the middle of the curtain on that side, falling to 0 at its edge and outside every curtain.
    private double withinCurtain(double turn) {
        // Each stretch keeps its curtain inside itself.
        Curtain curtain = curtains.get(Math.min((int) (turn * curtains.size()), curtains.size() - 1));
        return curtain.half() == 0 ? 0 : 1 - Math.abs(turn - curtain.middle()) / curtain.half();
    }

    /** One entry for each reading of the biome outside the rim, in order round it. */
    List<RimPlantSummary> summaries() {
        List<RimPlantSummary> summaries = new ArrayList<>(readings.size());
        for (int i = 0; i < readings.size(); i++) {
            Reading reading = readings.get(i);
            HangingPlantSettings.Palette palette = palettes.get(i);
            double from = (double) i / readings.size();
            double to = (double) (i + 1) / readings.size();
            summaries.add(new RimPlantSummary(cell.centreX(), cell.centreZ(), rim, from, to, reading.x(), reading.y(), reading.z(),
                    reading.biome().flatMap(Holder::unwrapKey).map(key -> key.location().toString()).orElse("unknown"),
                    reading.biome().map(biome -> biome.value().getBaseTemperature()).orElse(0F),
                    reading.biome().map(biome -> biome.value().hasPrecipitation()).orElse(false),
                    palette == settings.harsh(), palette.plants().stream().map(plant -> plant.kind().getSerializedName()).toList(),
                    curtains.stream().anyMatch(curtain -> curtain.half() > 0 && curtain.middle() + curtain.half() > from && curtain.middle() - curtain.half() < to)));
        }
        return List.copyOf(summaries);
    }
}
