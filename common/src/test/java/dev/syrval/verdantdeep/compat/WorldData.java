package dev.syrval.verdantdeep.compat;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

/** Worldgen registries as the game's own loader makes them for a world, without a world. */
final class WorldData {
    private WorldData() {}

    /** Vanilla's data with that of a folder over it. Throws if any file fails, having logged which and why. */
    static RegistryAccess.Frozen load(Path folder) {
        PackResources pack = new PathPackResources(new PackLocationInfo("tests", Component.literal("tests"), PackSource.BUILT_IN, Optional.empty()), folder);
        //? if <26.1 {
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource(), pack))) {
            return RegistryDataLoader.load(
                    manager, RegistryLayer.createRegistryAccess().getAccessForLoading(RegistryLayer.WORLDGEN), RegistryDataLoader.WORLDGEN_REGISTRIES);
        }
        //?} else {
        /*try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource().fullResources(), pack))) {
            var layers = RegistryLayer.createRegistryAccess();
            var tags = net.minecraft.tags.TagLoader.loadTagsForExistingRegistries(manager, layers.getLayer(RegistryLayer.STATIC));
            var context = net.minecraft.tags.TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), tags);
            return RegistryDataLoader.load(manager, context, RegistryDataLoader.WORLD_REGISTRIES, java.util.concurrent.ForkJoinPool.commonPool()).join();
        }
        *///?}
    }
}
