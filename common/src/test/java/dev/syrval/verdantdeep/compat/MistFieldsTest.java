package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.volumetrics.api.Handle;
import dev.syrval.volumetrics.api.Owner;
import dev.syrval.volumetrics.api.Scope;
import dev.syrval.volumetrics.api.event.Event;
import dev.syrval.volumetrics.api.field.Field;
import dev.syrval.volumetrics.api.field.PlacedField;
import dev.syrval.volumetrics.api.force.Force;
import dev.syrval.volumetrics.api.medium.Variant;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.server.ServerInputs;
import dev.syrval.volumetrics.api.source.Source;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** The library simulates one field of each kind of gas in a level, so no two live simulated banks may share a variant. */
class MistFieldsTest {
    private static final int MANY = HoleGasInputs.VARIANTS + 5;
    private static final int ALBEDO = 0xDDE6E2;

    private final Placed placed = new Placed();
    private final MistFields fields = new MistFields(placed, (medium, index) -> index == 0 ? Variant.NONE : HoleGasInputs.variantOf(ALBEDO, index));
    private final Map<MistFields.BankField, GasFog> banks = new LinkedHashMap<>();
    private final Set<MistFields.BankField> open = new HashSet<>();

    @Test
    void everyVariantIsAKindOfItsOwn() {
        for (int albedo : new int[] {ALBEDO, 0xFFFFFF, 0, 0x08F710}) {
            Set<Object> kinds = new HashSet<>();
            for (int i = 1; i < HoleGasInputs.VARIANTS; i++) {
                int tint = HoleGasInputs.variantOf(albedo, i).tint().orElseThrow();
                kinds.add(List.of(step(tint >> 16), step(tint >> 8), step(tint)));
            }
            assertTrue(!kinds.contains(List.of(step(albedo >> 16), step(albedo >> 8), step(albedo))), "one looks like the medium");
            assertEquals(HoleGasInputs.VARIANTS - 1, kinds.size(), "for " + Integer.toHexString(albedo));
        }
    }

    // As the library rounds a channel.
    private static int step(int channel) {
        return Math.round((channel & 0xFF) * 31 / 255F);
    }

    /** A bank whose kind finds no place in the library has no mist near a player, and it does not fall back to a drawn one. */
    @Test
    void everyBankAndEveryShippedGasFitInTheLibrary() throws Exception {
        try (var media = Files.list(Path.of(HoleGasInputs.class.getResource("/data/verdant_deep/volumetrics/medium").toURI()))) {
            long shipped = media.filter(file -> file.toString().endsWith(".json")).count();
            assertTrue(shipped > 0);
            assertTrue(HoleGasInputs.VARIANTS + shipped <= HoleGasInputs.LIBRARY_KINDS, shipped + " media leave too few kinds for the banks");
        }
    }

    @Test
    void banksOfDifferentMediaShareOneLimit() {
        List<MistFields.BankField> all = new ArrayList<>();
        for (int i = 0; i < MANY; i++) {
            all.add(load(fog(i % 2 == 0 ? "sharp_mist" : "dense_mist", i)));
        }
        tick(1);
        assertEquals(HoleGasInputs.VARIANTS, all.stream().filter(this::isSimulated).count());
    }

    @Test
    void banksBeyondTheVariantsAreDrawn() {
        List<MistFields.BankField> all = openMany();
        for (int i = 0; i < MANY; i++) {
            assertEquals(i < HoleGasInputs.VARIANTS, isSimulated(all.get(i)), "bank " + i);
        }
    }

    @Test
    void closedAndReopenedBanksNeverShareAVariant() {
        List<MistFields.BankField> all = openMany();
        MistFields.BankField extra = all.getLast();
        // The gas of a closed bank drains under its own variant, so nobody else gets it yet.
        open.remove(all.getFirst());
        open.remove(extra);
        tick(20);
        assertEquals(MANY - 1, placed.live.size(), "a drawn bank fades out");
        open.add(extra);
        tick(1);
        assertTrue(!isSimulated(extra), "took the variant of a bank that still drains");
        // Reopened part way through, the first has its variant and mist back.
        open.add(all.getFirst());
        tick(1);
        assertTrue(isSimulated(all.getFirst()));
        // Drained, its variant is free for the next bank that opens.
        open.remove(all.getFirst());
        tick(MistFields.DRAIN_STEPS + 1);
        assertTrue(!isSimulated(extra), "an open bank keeps its look");
        open.remove(extra);
        tick(20);
        open.add(extra);
        tick(1);
        assertTrue(isSimulated(extra));
        open.add(all.getFirst());
        tick(1);
        assertTrue(!isSimulated(all.getFirst()));
    }

    /** The player leaves one bank and comes back while the rest stay loaded, and meanwhile another takes its variant. */
    @Test
    void aBankThatLoadsAgainHasMist() {
        List<MistFields.BankField> all = openMany();
        MistFields.BankField left = all.get(3);
        GasFog fog = unload(left);
        MistFields.BankField other = load(fog(MANY));
        tick(1);
        assertTrue(isSimulated(other));
        MistFields.BankField returned = load(fog);
        tick(1);
        assertTrue(!isSimulated(returned));
        // With only as many loaded as there are variants, it is simulated when it loads again.
        for (int i = HoleGasInputs.VARIANTS; i < MANY; i++) {
            unload(all.get(i));
        }
        unload(other);
        unload(returned);
        returned = load(fog);
        tick(1);
        assertTrue(isSimulated(returned));
        assertEquals(HoleGasInputs.VARIANTS, open.size());
    }

    private List<MistFields.BankField> openMany() {
        List<MistFields.BankField> all = new ArrayList<>();
        for (int i = 0; i < MANY; i++) {
            all.add(load(fog(i)));
            tick(1);
        }
        return all;
    }

    private static GasFog fog(int index) {
        return fog("sharp_mist", index);
    }

    private static GasFog fog(String medium, int index) {
        return new GasFog(ResourceLocation.fromNamespaceAndPath("verdant_deep", medium), 100 * index, 20, 0, 40, 40, 6, 0.5F, 0, 0.75F, true);
    }

    private MistFields.BankField load(GasFog fog) {
        MistFields.BankField bank = fields.of(fog);
        banks.put(bank, fog);
        open.add(bank);
        return bank;
    }

    private GasFog unload(MistFields.BankField bank) {
        bank.close();
        open.remove(bank);
        return banks.remove(bank);
    }

    private void tick(int times) {
        for (int i = 0; i < times; i++) {
            banks.keySet().forEach(bank -> bank.tick(open.contains(bank)));
            check();
        }
    }

    private void check() {
        Set<Variant> simulated = new HashSet<>();
        for (PlacedField field : placed.live.values()) {
            if (field.mode() == PlacedField.Mode.SIMULATED) {
                assertTrue(simulated.add(field.variant()), () -> "two live simulated banks share " + field.variant());
            }
        }
        for (MistFields.BankField bank : open) {
            fieldOf(bank);
        }
    }

    private boolean isSimulated(MistFields.BankField bank) {
        return fieldOf(bank).mode() == PlacedField.Mode.SIMULATED;
    }

    /** The live field of an open bank, which is at its full density. */
    private PlacedField fieldOf(MistFields.BankField bank) {
        Field full = HoleGasInputs.fieldOf(banks.get(bank)).field();
        List<PlacedField> found = placed.live.values().stream().filter(field -> field.field().equals(full)).toList();
        assertEquals(1, found.size(), "fields at full density for the open bank " + banks.get(bank));
        return found.getFirst();
    }

    /** Holds what is placed, as the library would. */
    private static final class Placed implements ServerInputs {
        final Map<Object, PlacedField> live = new LinkedHashMap<>();

        @Override
        public Handle<PlacedField> add(PlacedField field, Attachment attachment, Scope scope) {
            var handle = new Handle<PlacedField>() {
                @Override
                public void update(PlacedField definition) {
                    live.computeIfPresent(this, (self, old) -> definition);
                }

                @Override
                public void moveTo(Attachment attachment) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void close() {
                    live.remove(this);
                }

                @Override
                public boolean alive() {
                    return live.containsKey(this);
                }
            };
            live.put(handle, field);
            return handle;
        }

        @Override
        public Handle<Source> add(Source source, Attachment attachment, Scope scope) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Handle<Force> add(Force force, Attachment attachment, Scope scope) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void fire(Event event, Attachment attachment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Owner owner() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Level level() {
            throw new UnsupportedOperationException();
        }
    }
}
