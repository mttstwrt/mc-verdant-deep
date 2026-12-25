package dev.syrval.verdantdeep.basilisk.entity;

import java.util.Optional;

/**
 * A basilisk's look, chosen once where it first appears (BasiliskSpawning.variantAt) and kept for life, also when it roams to
 * other discs. Saved by name, so the order here may change.
 */
public enum BasiliskVariant {
    COBRA("cobra"),
    CROWNED("crowned"),
    LANTERN("lantern"),
    VIPER("viper");

    private static final BasiliskVariant[] VALUES = values();

    private final String serializedName;

    BasiliskVariant(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static Optional<BasiliskVariant> byName(String name) {
        for (BasiliskVariant variant : VALUES) {
            if (variant.serializedName.equals(name)) return Optional.of(variant);
        }
        return Optional.empty();
    }

    /** The variant with this ordinal, or empty for one not chosen yet (a negative id). */
    static Optional<BasiliskVariant> byId(int id) {
        return id >= 0 && id < VALUES.length ? Optional.of(VALUES[id]) : Optional.empty();
    }
}
