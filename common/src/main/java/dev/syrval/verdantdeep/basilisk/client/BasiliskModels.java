package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskVariant;

import net.minecraft.client.model.geom.ModelLayerLocation;

/** Model layer ids of each look, shared by both loaders' client entrypoints. */
public final class BasiliskModels {
    private BasiliskModels() {}

    public static ModelLayerLocation head(BasiliskVariant variant) {
        return new ModelLayerLocation(VerdantDeep.id("basilisk/" + variant.serializedName()), "main");
    }

    public static ModelLayerLocation segment(BasiliskVariant variant) {
        return new ModelLayerLocation(VerdantDeep.id("basilisk/" + variant.serializedName() + "_segment"), "main");
    }
}
