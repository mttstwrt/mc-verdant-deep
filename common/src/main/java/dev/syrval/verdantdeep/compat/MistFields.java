package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.GasFog;
import dev.syrval.volumetrics.api.Handle;
import dev.syrval.volumetrics.api.field.PlacedField;
import dev.syrval.volumetrics.api.medium.Variant;
import dev.syrval.volumetrics.api.placement.Attachment;
import dev.syrval.volumetrics.api.server.ServerInputs;
import java.util.BitSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * The fields of one level's banks. The library sends every field to everyone in the level and simulates only the first of
 * each kind of gas, wherever it is. So each simulated bank has a variant of its own while its field lives, and a bank that
 * finds none free is drawn until it next closes.
 */
final class MistFields {
    /** A look for the medium by index, from 0 to {@link HoleGasInputs#VARIANTS}, no two the same. */
    interface Looks {
        Variant of(ResourceLocation medium, int index);
    }

    private static final int STEPS = 10;
    // Without its field a simulated bank's gas settles, and thickens on the ground for over half a minute. The library thins
    // every cell of a medium toward the field, so a trace of it clears the gas first. The library takes 0 as no field.
    private static final float DRAIN_SCALE = 0.002F;
    static final int DRAIN_STEPS = 600; // a minute, since a slow client simulates several times slower than real time
    private static final int DRAWN = -1;

    private final ServerInputs inputs;
    private final Looks looks;
    private final BitSet variants = new BitSet(HoleGasInputs.VARIANTS);

    MistFields(ServerInputs inputs, Looks looks) {
        this.inputs = inputs;
        this.looks = looks;
    }

    BankField of(GasFog fog) {
        return new BankField(fog);
    }

    final class BankField {
        private final GasFog fog;
        private Handle<PlacedField> field;
        private int variant = DRAWN;
        private int strength;
        private int drain;

        private BankField(GasFog fog) {
            this.fog = fog;
        }

        /** One step towards the full bank if it is {@code open}, or towards none. */
        void tick(boolean open) {
            if (drain > 0 && !open) {
                if (--drain == 0) {
                    close();
                }
                return;
            }
            int target = open ? STEPS : 0;
            if (strength == target || fog.bottomDensity() == 0 && fog.topDensity() == 0) {
                return;
            }
            if (field == null && fog.simulated()) {
                claimVariant();
            }
            boolean simulated = variant != DRAWN;
            strength = simulated || field == null ? target : strength + Integer.compare(target, strength);
            drain = simulated && !open ? DRAIN_STEPS : 0;
            if (strength == 0 && drain == 0) {
                close();
                return;
            }
            float scale = drain > 0 ? DRAIN_SCALE : (float) strength / STEPS;
            PlacedField next = HoleGasInputs.fieldOf(new GasFog(fog.medium(), fog.x(), fog.y(), fog.z(),
                    fog.bottomRadius(), fog.topRadius(), fog.height(), fog.bottomDensity() * scale,
                    fog.topDensity() * scale, fog.edge(), simulated));
            if (simulated) {
                next = next.withVariant(looks.of(fog.medium(), variant));
            }
            if (field == null) {
                field = inputs.add(next, Attachment.at(Vec3.ZERO));
            } else {
                field.update(next);
            }
        }

        private void claimVariant() {
            int free = variants.nextClearBit(0);
            if (free < HoleGasInputs.VARIANTS) {
                variant = free;
                variants.set(free);
            } else {
                VerdantDeep.LOGGER.debug("Disc mist ({}, {}, {}) is drawn: {} simulated banks are loaded already", fog.x(), fog.y() + 1, fog.z(), free);
            }
        }

        /** Ends it at once. A later tick may open it again. */
        void close() {
            if (field != null) {
                field.close();
                field = null;
            }
            if (variant != DRAWN) {
                variants.clear(variant);
                variant = DRAWN;
            }
            strength = 0;
            drain = 0;
        }
    }
}
