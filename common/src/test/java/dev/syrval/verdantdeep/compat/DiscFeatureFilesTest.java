package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The features the disc themes grow, read the way the game reads them. A feature file the game cannot read stops every world
 * from loading, and nothing but the game's own loader knows all the rules: the fields of each feature and placement, the
 * limits on their numbers, the names of blocks and their properties.
 */
class DiscFeatureFilesTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final String FEATURES = "data/verdant_deep/worldgen/configured_feature";

    @Test
    void theGameLoadsEveryFeatureFileOfTheMod(@TempDir Path pack) throws IOException, URISyntaxException {
        // The mod's other worldgen files need types that only the running mod registers, so the pack is its features and the
        // block tags they name.
        Set<String> files = copy(FEATURES, pack);
        copy("data/verdant_deep/tags/block", pack);
        // Throws if any file fails, having logged which and why.
        RegistryAccess.Frozen loaded = WorldData.load(pack);
        Set<String> registered = loaded.lookupOrThrow(Registries.CONFIGURED_FEATURE).listElementIds().map(ResourceKey::location)
                .filter(id -> id.getNamespace().equals("verdant_deep"))
                .map(id -> id.getPath())
                .collect(Collectors.toSet());
        assertEquals(files, registered);
        assertTrue(files.size() >= 36, files.size() + " feature files");
    }

    /** Copies a folder of the mod's data to the pack and returns the ids of its files. */
    private static Set<String> copy(String folder, Path pack) throws IOException, URISyntaxException {
        Path source = Path.of(DiscFeatureFilesTest.class.getResource("/" + folder).toURI());
        Set<String> files;
        try (var found = Files.walk(source)) {
            files = found.filter(Files::isRegularFile)
                    .map(file -> source.relativize(file).toString().replace('\\', '/').replaceFirst("\\.json$", ""))
                    .collect(Collectors.toSet());
        }
        for (String file : files) {
            Path to = pack.resolve(folder).resolve(file + ".json");
            Files.createDirectories(to.getParent());
            Files.copy(source.resolve(file + ".json"), to);
        }
        return files;
    }
}
