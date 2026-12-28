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
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.source.Source;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Chunk-scoped sources, pulls and disc banks, plus the survey plan for the independently updated chasm field. */
final class HoleGasInputs {
    static final HoleGasInputs NONE = new HoleGasInputs(new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>(), 0, 0, 0, 0, 0, null);
    private static final float PULL_REACH = 6F;
    private static final float PULL_TAPER = 4F;

    // By ChunkPos.asLong. A hash map: a hole's inputs touch a few hundred of the thousands of chunks round it, and each chunk
    // that loads asks once.
    private final Long2ObjectMap<ChunkInputs> byChunk;
    // By the chunk of the bank they spill from.
    private final Long2ObjectMap<List<BankSpills.Placed>> spillsByBankChunk;
    final int sources;
    final int pulls;
    final int fogs;
    final int spills;
    final int dropped;
    final HazePlan haze;

    private HoleGasInputs(Long2ObjectMap<ChunkInputs> byChunk, Long2ObjectMap<List<BankSpills.Placed>> spillsByBankChunk,
                          int sources, int pulls, int fogs, int spills, int dropped, HazePlan haze) {
        this.haze = haze;
        this.byChunk = byChunk;
        this.spillsByBankChunk = spillsByBankChunk;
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
        for (GasSource each : gas.sources()) {
            Source source = shared.computeIfAbsent(sourceOf(each), made -> made);
            chunks.computeIfAbsent(chunkOf(each.x(), each.z()), key -> new Building()).add(source, Attachment.at(new Vec3(each.x(), each.y(), each.z())));
        }
        for (GasFlow flow : gas.flows()) {
            // Measured from the anchor on the axis, at the height of the region's foot.
            Cylinder region = new Cylinder(new Vec3(flow.x() - hole.x(), 0, flow.z() - hole.z()), flow.height(), flow.radius());
            List<ResourceKey<Medium>> media = flow.media().stream().map(HoleGasInputs::medium).toList();
            Force pull = new Force(new Toward(flow.speed(), region, PULL_REACH, PULL_TAPER), media);
            chunks.computeIfAbsent(chunkOf(flow.x(), flow.z()), key -> new Building()).add(pull, Attachment.at(new Vec3(hole.x(), flow.y(), hole.z())));
        }
        int fogs = 0;
        int spills = 0;
        Long2ObjectOpenHashMap<List<BankSpills.Placed>> spillsByBankChunk = new Long2ObjectOpenHashMap<>();
        for (DiscBank bank : gas.banks()) {
            GasFog fog = bank.fog();
            if (fog.bottomDensity() > 0 || fog.topDensity() > 0) {
                // The field uses world coordinates; its lifetime belongs to its centre chunk, and its spills last as long as it does.
                long centre = chunkOf(fog.x(), fog.z());
                chunks.computeIfAbsent(centre, key -> new Building()).add(fieldOf(fog), Attachment.at(Vec3.ZERO));
                fogs++;
                for (GasSpill spill : bank.spills()) {
                    spillsByBankChunk.computeIfAbsent(centre, key -> new ArrayList<>())
                            .add(new BankSpills.Placed(sourceOf(spill), Attachment.at(new Vec3(spill.x(), spill.y(), spill.z()))));
                    spills++;
                }
            }
        }
        Long2ObjectOpenHashMap<ChunkInputs> byChunk = new Long2ObjectOpenHashMap<>(chunks.size());
        chunks.forEach((key, building) -> byChunk.put((long) key, building.build()));
        return new HoleGasInputs(byChunk, spillsByBankChunk, gas.sources().size(), gas.flows().size(), fogs, spills, gas.dropped(),
                gas.haze().map(HazePlan::new).orElse(null));
    }

    /** How many chunks hold some of it. */
    int chunks() {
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
                case PlacedField field -> out.add(field, here.attachments[i]);
                default -> throw new IllegalStateException("Not an input: " + here.definitions[i]);
            }
        }
    }

    /** The spills of the banks {@link #placeIn} adds for the chunk. */
    List<BankSpills.Placed> spillsOf(ChunkPos bankChunk) {
        return spillsByBankChunk.getOrDefault(bankChunk.toLong(), List.of());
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
