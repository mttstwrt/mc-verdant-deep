package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import java.util.Optional;
import net.minecraft.util.StringRepresentable;

/**
 * Each list has a separate structure for /locate. Spider nests use the whole hole and wall ruins its alcoves. The others belong to disc themes.
 * They are stood in this order, each keeping clear of those before it, so a list added at the end moves nothing of the others.
 */
public enum DiscSites implements StringRepresentable {
    RUINS("ruins", 800_000),
    TROVES("troves", 900_000),
    BEEHIVES("beehives", 950_000),
    SPIDER_NESTS("spider_nests", 1_050_000),
    WALL_RUINS("wall_ruins", 1_060_000);

    public static final Codec<DiscSites> CODEC = StringRepresentable.fromEnum(DiscSites::values);
    private final String name;
    private final int hashBase;

    DiscSites(String name, int hashBase) {
        this.name = name;
        this.hashBase = hashBase;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** The first of the hash indices this list's draws are made from, kept apart from the others'. */
    int hashBase() {
        return hashBase;
    }

    /** This list as one theme has it. */
    public Optional<DiscRuins> of(DiscTheme theme) {
        return switch (this) {
            case RUINS -> theme.sites().ruins();
            case TROVES -> theme.sites().troves();
            case BEEHIVES -> theme.sites().beehives();
            case SPIDER_NESTS, WALL_RUINS -> Optional.empty();
        };
    }
}
