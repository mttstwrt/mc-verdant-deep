package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.ravine.DiscBank;
import dev.syrval.verdantdeep.ravine.GasFlow;
import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.verdantdeep.ravine.GasShape;
import dev.syrval.verdantdeep.ravine.GasSource;
import dev.syrval.verdantdeep.ravine.GasSpill;
import dev.syrval.verdantdeep.ravine.HoleGas;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import dev.syrval.volumetrics.api.VolumetricsRegistries;
import dev.syrval.volumetrics.api.extend.ChunkPlacements;
import dev.syrval.volumetrics.api.field.Altitude;
import dev.syrval.volumetrics.api.field.Constant;
import dev.syrval.volumetrics.api.field.Cylinder;
import dev.syrval.volumetrics.api.field.Exponential;
import dev.syrval.volumetrics.api.field.Field;
import dev.syrval.volumetrics.api.field.Inside;
import dev.syrval.volumetrics.api.field.Linear;
import dev.syrval.volumetrics.api.field.Mul;
import dev.syrval.volumetrics.api.field.PlacedField;
import dev.syrval.volumetrics.api.field.Sphere;
import dev.syrval.volumetrics.api.force.Force;
import dev.syrval.volumetrics.api.force.Toward;
import dev.syrval.volumetrics.api.medium.Medium;
import dev.syrval.volumetrics.api.medium.Variant;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.source.Source;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Independent chunk placements, disc mist plans, plus the survey plan for the independently updated chasm field. */
final class HoleGasInputs {
    static final HoleGasInputs NONE = new HoleGasInputs(new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>(), 0, 0, 0, 0, 0, null);
    private static final float PULL_REACH = 6F;
    /** The most kinds of gas the library simulates for one player. A further kind has no gas until one of them is gone. */
    static final int LIBRARY_KINDS = 32;
    /**
     * How many simulated banks a level has at once, of whatever medium, each a kind of its own to every player there. The other
     * kinds stay free for the 11 media in {@code data/verdant_deep/volumetrics/medium}, with 5 to spare for other mods and
     * datapacks. {@link #variantOf} has no more than 27 looks.
     */
    static final int VARIANTS = 16;
    private static final int COLOUR_STEPS = 31;
    private static final float PULL_TAPER = 4F;

    // By ChunkPos.asLong. A hash map: a hole's inputs touch a few hundred of the thousands of chunks round it, and each chunk
    // that loads asks once.
    private final Long2ObjectMap<ChunkInputs> byChunk;
    // Every chunk crossed by the disc, including ones with no gas inputs of their own.
    private final Long2ObjectMap<List<MistPlan>> banks;
    final int sources;
    final int pulls;
    final int fogs;
    final int spills;
    final int dropped;
    final HazePlan haze;

    private HoleGasInputs(Long2ObjectMap<ChunkInputs> byChunk, Long2ObjectMap<List<MistPlan>> banks,
                          int sources, int pulls, int fogs, int spills, int dropped, HazePlan haze) {
        this.haze = haze;
        this.byChunk = byChunk;
        this.banks = banks;
        this.sources = sources;
        this.pulls = pulls;
        this.fogs = fogs;
        this.spills = spills;
        this.dropped = dropped;
    }

    /** Any thread. */
    static HoleGasInputs of(RavineFootprint.HoleGasAt hole) {
        HoleGas gas = hole.gas();
        Map<Long, Building> chunks = new HashMap<>();
        Map<Source, Source> shared = new HashMap<>();
        Long2ObjectOpenHashMap<List<MistPlan>> banks = new Long2ObjectOpenHashMap<>();
        Map<Integer, MistPlan> plans = new HashMap<>();
        int spills = 0;
        for (DiscBank bank : gas.banks()) {
            MistPlan plan = new MistPlan(hole, bank);
            plans.put(bank.disc(), plan);
            plan.index(banks);
            if (bank.fog().bottomDensity() == 0 && bank.fog().topDensity() == 0) {
                continue;
            }
            for (GasSpill spill : bank.spills()) {
                plan.supplies.add(new MistPlan.Supply(sourceOf(spill), Attachment.at(new Vec3(spill.x(), spill.y(), spill.z()))));
                spills++;
            }
        }
        for (GasSource each : gas.sources()) {
            Source source = shared.computeIfAbsent(sourceOf(each), made -> made);
            Attachment at = Attachment.at(new Vec3(each.x(), each.y(), each.z()));
            MistPlan plan = plans.get(each.disc());
            if (plan != null && plan.feeds(each.medium())) {
                plan.supplies.add(new MistPlan.Supply(source, at));
            } else {
                chunks.computeIfAbsent(chunkOf(each.x(), each.z()), key -> new Building()).add(source, at);
            }
        }
        for (GasFlow flow : gas.flows()) {
            // The pull points at the hole axis but belongs to the disc. Split mixed themes by lifetime.
            Cylinder region = new Cylinder(new Vec3(flow.x() - hole.x(), 0, flow.z() - hole.z()), flow.height(), flow.radius());
            Toward toward = new Toward(flow.speed(), region, PULL_REACH, PULL_TAPER);
            Attachment at = Attachment.at(new Vec3(hole.x(), flow.y(), hole.z()));
            MistPlan plan = plans.get(flow.disc());
            List<ResourceKey<Medium>> mist = new ArrayList<>();
            List<ResourceKey<Medium>> other = new ArrayList<>();
            for (ResourceLocation id : flow.media()) {
                (plan != null && plan.feeds(id) ? mist : other).add(medium(id));
            }
            if (!mist.isEmpty()) {
                plan.pull = new MistPlan.Pull(new Force(toward, mist), at);
            }
            if (!other.isEmpty()) {
                chunks.computeIfAbsent(chunkOf(flow.x(), flow.z()), key -> new Building()).add(new Force(toward, other), at);
            }
        }
        Long2ObjectOpenHashMap<ChunkInputs> byChunk = new Long2ObjectOpenHashMap<>(chunks.size());
        chunks.forEach((key, building) -> byChunk.put((long) key, building.build()));
        return new HoleGasInputs(byChunk, banks, gas.sources().size(), gas.flows().size(), plans.size(), spills, gas.dropped(),
                gas.haze().map(HazePlan::new).orElse(null));
    }

    /** How many chunks hold sources and pulls that are independent of the disc banks. */
    int independentChunks() {
        return byChunk.size();
    }

    /**
     * Adds what belongs to the chunk, if anything does, for the library to scope to it. One the library cannot place (a medium
     * the server's data lacks, say) is left out and logged by the library; the rest of the hole still has its gas. Server
     * thread.
     */
    void placeIn(ChunkPlacements out, ChunkPos chunk) {
        ChunkInputs here = byChunk.get(chunk.toLong());
        if (here == null) {
            return;
        }
        for (int i = 0; i < here.definitions.length; i++) {
            switch (here.definitions[i]) {
                case Source source -> out.add(source, here.attachments[i]);
                case Force force -> out.add(force, here.attachments[i]);
                default -> throw new IllegalStateException("Not an input: " + here.definitions[i]);
            }
        }
    }

    List<MistPlan> banksIn(ChunkPos chunk) {
        return banks.getOrDefault(chunk.toLong(), List.of());
    }

    private static Source sourceOf(GasSource source) {
        Field shape = switch (source.shape()) {
            case GasShape.Cylinder cylinder -> new Cylinder(Vec3.ZERO, cylinder.height(), cylinder.radius());
            case GasShape.Sphere sphere -> new Sphere(Vec3.ZERO, sphere.radius());
        };
        Source made = Source.of(medium(source.medium()), shape, new Source.Rate(source.rate()));
        return source.rise() == 0 ? made : made.withVelocity(new Vec3(0, source.rise(), 0));
    }

    private static Source sourceOf(GasSpill spill) {
        Field shape = new Cylinder(Vec3.ZERO, spill.height(), spill.radius());
        return Source.of(medium(spill.medium()), shape, new Source.Rate(spill.rate())).withVelocity(new Vec3(spill.pushX(), 0, spill.pushZ()));
    }

    // inside(the round shape, thinning over its edge) times its profile up the height, which the library draws in one step: by
    // the same share each block from the bottom density to the top one, or evenly where either is 0.
    static PlacedField fieldOf(GasFog fog) {
        float bottom = (float) fog.y();
        float top = bottom + fog.height();
        Field profile;
        if (fog.bottomDensity() == fog.topDensity()) {
            profile = new Constant(fog.bottomDensity());
        } else if (fog.bottomDensity() > 0 && fog.topDensity() > 0) {
            float scaleHeight = (float) (fog.height() / Math.log(fog.bottomDensity() / fog.topDensity()));
            profile = new Exponential(Altitude.INSTANCE, bottom, top, fog.bottomDensity(), scaleHeight);
        } else {
            profile = new Linear(Altitude.INSTANCE, bottom, top, fog.bottomDensity(), fog.topDensity());
        }
        Cylinder shape = new Cylinder(new Vec3(fog.x(), fog.y(), fog.z()), fog.height(), fog.bottomRadius(), fog.topRadius());
        Field density = new Mul(List.of(new Inside(shape, fog.edge()), profile));
        // Match the ground fog lineup sample's refill and dissipation rates.
        return fog.simulated() ? PlacedField.simulated(medium(fog.medium()), density, 1F, 0.5F)
                : PlacedField.drawn(medium(fog.medium()), density);
    }

    /**
     * A look for one of several simulated banks. The library simulates the first field of each kind of gas and no other, and a
     * variant is a kind of its own that forces and queries still count as its medium. Shifts of one or two of the 32 steps a
     * channel is rounded to are too small to see. Index 0 is the medium itself.
     */
    static Variant variantOf(RegistryAccess registries, ResourceLocation medium, int index) {
        Medium found = registries.registryOrThrow(VolumetricsRegistries.MEDIUM).get(medium);
        if (index == 0 || found == null) {
            return Variant.NONE;
        }
        return variantOf(found.optics().albedo(), index);
    }

    static Variant variantOf(int albedo, int index) {
        return Variant.tint(shifted(albedo >> 16, index / 9 % 3) << 16 | shifted(albedo >> 8, index / 3 % 3) << 8 | shifted(albedo, index % 3));
    }

    // Darker, or lighter where there is no room to be darker.
    private static int shifted(int channel, int steps) {
        int step = Math.round((channel & 0xFF) * COLOUR_STEPS / 255F);
        return Math.round((step < 2 ? step + steps : step - steps) * 255F / COLOUR_STEPS);
    }

    private static ResourceKey<Medium> medium(ResourceLocation id) {
        return ResourceKey.create(VolumetricsRegistries.MEDIUM, id);
    }

    private static long chunkOf(double x, double z) {
        return ChunkPos.asLong((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    /** What belongs to one chunk, in arrays: walked once each time the chunk loads. */
    private record ChunkInputs(Object[] definitions, Attachment[] attachments) {}

    private static final class Building {
        private final List<Object> definitions = new ArrayList<>();
        private final List<Attachment> attachments = new ArrayList<>();

        void add(Object definition, Attachment attachment) {
            definitions.add(definition);
            attachments.add(attachment);
        }

        ChunkInputs build() {
            return new ChunkInputs(definitions.toArray(), attachments.toArray(Attachment[]::new));
        }
    }
}
