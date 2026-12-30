package dev.syrval.verdantdeep.compat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.Dials;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The file the owner's dials are kept in: {@code verdant_deep.json} in the game's config folder. It is read each time a
 * level loads. Changes to terrain affect only chunks made after that. The
 * {@code beehives}, {@code spider_nests} and {@code shelter} dials can also be turned, saved and read again while a level runs (see {@link DialCommand}).
 *
 * <p>The file lists every dial there is: one it lacks is written in at 1, with the values already there kept. A file that
 * cannot be read is left as it is, for the owner to mend, and the level loads with every dial at 1.
 */
final class DialsFile {
    static final String NAME = VerdantDeep.MOD_ID + ".json";
    /** The file's name before the mod was renamed; it is copied to {@link #NAME} once. */
    private static final String LEGACY_NAME = "overgrown_abyss.json";
    private static final String ABOUT = "0 is none, 1 is as the mod ships, 2 is twice as much (holes: 0 to 1). "
            + "Read when a world loads; terrain changes affect only new chunks. In a running world, /abyss dial turns beehives, spider_nests and shelter.";
    // The codec writes its fields in an order of its own. The file has the dials in the order they are described in.
    private static final List<String> ORDER = List.of(
            "holes", "roots", "falls", "springs", "ruins", "troves", "beehives", "spider_nests", "hoards", "nests", "rough_ground", "haze", "shelter", "sun",
            "region_size", "region_reach", "region_strength", "region_contrast", "region_links", "growth", "themes");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private DialsFile() {}

    /**
     * The dials in {@code folder}'s file, which is written if it is not there and filled in if it lacks a name.
     *
     * @param growthNames the groups of growth the level has, each of which has a dial
     * @param themeNames  the same of its themes
     */
    static Dials read(Path folder, Set<String> growthNames, Set<String> themeNames) {
        Path file = folder.resolve(NAME);
        migrateLegacy(folder, file);
        boolean there = Files.exists(file);
        Dials given = Dials.NEUTRAL;
        // A dial left out reads as 1, so one the file lacks, a new one say, is told by the names the file has.
        boolean lacksADial = !there;
        if (there) {
            Optional<JsonElement> json = readJson(file);
            Optional<Dials> parsed = json.flatMap(found -> parse(file, found));
            if (parsed.isEmpty()) {
                return Dials.NEUTRAL;
            }
            given = parsed.get();
            lacksADial = !ORDER.stream().allMatch(json.get().getAsJsonObject()::has);
        }
        warnOfNamesThatTurnNothing(given, growthNames, themeNames);
        Dials full = given.withNames(growthNames, themeNames);
        if (lacksADial || !full.equals(given)) {
            write(file, full);
        }
        return given;
    }

    /** The dials in {@code folder}'s file, or empty if there is no file that can be read. */
    static Optional<Dials> readLive(Path folder) {
        Path file = folder.resolve(NAME);
        return Files.exists(file) ? readJson(file).flatMap(json -> parse(file, json)) : Optional.empty();
    }

    /**
     * Writes the live dials to {@code folder}'s file and leaves the rest of it as it is, which may have been changed since a
     * level read it. Whether that was done: a file that cannot be read is left for the owner to mend.
     */
    static boolean saveLive(Path folder, Dials dials) {
        Path file = folder.resolve(NAME);
        if (!Files.exists(file)) {
            return write(file, Dials.NEUTRAL.withLive(dials.beehives(), dials.spiderNests(), dials.shelter()));
        }
        Optional<JsonElement> json = readJson(file).filter(found -> parse(file, found).isPresent());
        if (json.isEmpty()) {
            return false;
        }
        json.get().getAsJsonObject().addProperty("beehives", dials.beehives());
        json.get().getAsJsonObject().addProperty("spider_nests", dials.spiderNests());
        json.get().getAsJsonObject().addProperty("shelter", dials.shelter());
        return write(file, json.get().getAsJsonObject());
    }

    private static void migrateLegacy(Path folder, Path file) {
        Path legacy = folder.resolve(LEGACY_NAME);
        if (Files.exists(file) || !Files.exists(legacy)) {
            return;
        }
        try {
            Files.copy(legacy, file);
            VerdantDeep.LOGGER.info("Copied {} to {} (the mod was renamed); the old file is left in place", legacy, file);
        } catch (IOException e) {
            VerdantDeep.LOGGER.error("{} could not be copied to {} ({})", legacy, file, e.getMessage());
        }
    }

    private static Optional<JsonElement> readJson(Path file) {
        try {
            return Optional.of(JsonParser.parseString(Files.readString(file)));
        } catch (IOException | JsonParseException e) {
            VerdantDeep.LOGGER.error("{} could not be read ({}); it turns no dial and is left as it is", file, e.getMessage());
            return Optional.empty();
        }
    }

    private static Optional<Dials> parse(Path file, JsonElement json) {
        DataResult<Dials> parsed = Dials.CODEC.parse(JsonOps.INSTANCE, json);
        if (parsed.isError()) {
            VerdantDeep.LOGGER.error(
                    "{} is not what the dials can read ({}); it turns no dial and is left as it is",
                    file, parsed.error().map(DataResult.Error::message).orElse(""));
        }
        return parsed.result();
    }

    // A name is kept in the file whatever it is: it may be for a pack or a mod that is not there this time.
    private static void warnOfNamesThatTurnNothing(Dials given, Set<String> growthNames, Set<String> themeNames) {
        for (String name : given.growth().keySet()) {
            if (!growthNames.contains(name)) {
                VerdantDeep.LOGGER.warn("Dial growth.{} turns nothing: this level has no tag #{}:dial/{}", name, VerdantDeep.MOD_ID, name);
            }
        }
        for (String name : given.themes().keySet()) {
            if (!themeNames.contains(name)) {
                VerdantDeep.LOGGER.warn("Dial themes.{} turns nothing: no disc theme of this level has that biome", name);
            }
        }
    }

    private static boolean write(Path file, Dials dials) {
        var json = new JsonObject();
        json.addProperty("about", ABOUT);
        JsonObject written = Dials.CODEC.encodeStart(JsonOps.INSTANCE, dials).getOrThrow().getAsJsonObject();
        for (String name : ORDER) {
            if (written.has(name)) {
                json.add(name, written.remove(name));
            }
        }
        // A dial this list has not been told of is still written, after the rest.
        for (var entry : written.entrySet()) {
            json.add(entry.getKey(), entry.getValue());
        }
        return write(file, json);
    }

    private static boolean write(Path file, JsonObject json) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json) + "\n");
            return true;
        } catch (IOException e) {
            VerdantDeep.LOGGER.warn("{} could not be written ({}); the dials are as they were read", file, e.getMessage());
            return false;
        }
    }
}
