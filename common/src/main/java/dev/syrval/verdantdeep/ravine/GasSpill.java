package dev.syrval.verdantdeep.ravine;

import net.minecraft.resources.ResourceLocation;

/**
 * One place where a dense bank's mist rolls over its disc's edge: a low cylinder of gas standing on the ground just inside the
 * edge and pushed out over it, in blocks per second along x and z. Its medium then falls by itself.
 */
public record GasSpill(ResourceLocation medium, double x, double y, double z, float radius, float height, float rate, float pushX, float pushZ) {}
