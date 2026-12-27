package dev.syrval.verdantdeep.compat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Makes the wild beehives' templates, which are binary, from the layout here: run with {@code WRITE_BEEHIVE_TEMPLATES=1} to write
 * them into the mod's resources. {@code DiscBeehiveFilesTest} holds what is written to this.
 *
 * <p>A beehive is an egg of honeycomb hung from the bough of an old tree. Bee nests sit in its shell with their fronts in the
 * open, and honey runs out under it. On one side the shell has broken open, and the comb that fell out makes steps up to the
 * chamber inside, where the chest stands. Layer 0 stands on the ground. A template holds no air.
 *
 * <p>Coordinates in this class are from the middle of the hive, with the breach to the east and the trunk to the west.
 */
class BeehiveTemplates {
    /** The tree a hive hangs from, one for each theme that has hives; its leaves are taken in turn. */
    enum Tree {
        LUSH("minecraft:oak_log", List.of("minecraft:azalea_leaves", "minecraft:azalea_leaves", "minecraft:flowering_azalea_leaves")),
        JUNGLE("minecraft:jungle_log", List.of("minecraft:jungle_leaves")),
        BIRCH("minecraft:birch_log", List.of("minecraft:birch_leaves"));

        private final String log;
        private final List<String> leaves;

        Tree(String log, List<String> leaves) {
            this.log = log;
            this.leaves = leaves;
        }
    }

    /**
     * The hive's form: the layer its floor is at and its radius at each layer from there up. The low one is for discs with little
     * room over them.
     */
    enum Form {
        GREAT(2, 2.3, 2.9, 3.65, 3.85, 3.65, 3.2, 2.3, 1.3),
        LOW(1, 2.3, 2.9, 3.65, 3.65, 2.9, 1.5);

        final int floor;
        private final double[] radii;

        Form(int floor, double... radii) {
            this.floor = floor;
            this.radii = radii;
        }

        /** The layer of the bough, right over the hive. */
        private int bough() {
            return floor + radii.length;
        }

        private boolean holds(int x, int y, int z) {
            int layer = y - floor;
            return layer >= 0 && layer < radii.length && Math.hypot(x, z) <= radii[layer];
        }

        private boolean isShell(int x, int y, int z) {
            return holds(x, y, z) && !(holds(x - 1, y, z) && holds(x + 1, y, z) && holds(x, y - 1, z) && holds(x, y + 1, z)
                    && holds(x, y, z - 1) && holds(x, y, z + 1));
        }

        // Three blocks wide and three high over the floor, but for one block left at its top corner.
        private boolean isBreach(int x, int y, int z) {
            int over = y - floor;
            return x >= 2 && Math.abs(z) <= 1 && over >= 1 && over <= 3 && !(over == 3 && z == 1);
        }
    }

    static final String LOOT_TABLE = "verdant_deep:chests/disc/beehive_1";
    // What is added to a coordinate from the middle of the hive to keep the whole piece out of the negatives.
    static final int MIDDLE_X = 6;
    static final int MIDDLE_Z = 4;
    private static final String COMB = "minecraft:honeycomb_block";
    private static final String HONEY = "minecraft:honey_block";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    static String name(Tree tree, Form form) {
        return tree.name().toLowerCase() + "_" + form.name().toLowerCase();
    }

    static CompoundTag build(Tree tree, Form form) {
        var hive = new Hive(tree, form);
        // Leaves first: everything else takes their place where they meet.
        hive.leaves();
        hive.wood();
        hive.shell();
        hive.honey();
        hive.fallenComb();
        hive.nests();
        hive.layout.chest(-1 + MIDDLE_X, form.floor + 1, MIDDLE_Z, "east", LOOT_TABLE);
        return hive.layout.save();
    }

    // An even scatter that is the same every time.
    private static int scatter(int x, int y, int z, int of) {
        return Math.floorMod(x * 7 + y * 5 + z * 3, of);
    }

    @Test
    void writesTheTemplatesWhenAsked() throws IOException {
        Assumptions.assumeTrue("1".equals(System.getenv("WRITE_BEEHIVE_TEMPLATES")), "set WRITE_BEEHIVE_TEMPLATES=1 to write the templates");
        Path folder = Path.of("src/main/resources/data/verdant_deep/structure/beehive");
        Files.createDirectories(folder);
        for (Tree tree : Tree.values()) {
            for (Form form : Form.values()) {
                NbtIo.writeCompressed(build(tree, form), folder.resolve(name(tree, form) + ".nbt"));
            }
        }
    }

    /** One template in the making. */
    private static final class Hive {
        private final TemplateLayout layout = new TemplateLayout();
        private final Tree tree;
        private final Form form;

        Hive(Tree tree, Form form) {
            this.tree = tree;
            this.form = form;
        }

        private void put(int x, int y, int z, String block) {
            layout.block(x + MIDDLE_X, y, z + MIDDLE_Z, block);
        }

        private void log(int x, int y, int z, String axis) {
            layout.block(x + MIDDLE_X, y, z + MIDDLE_Z, tree.log, Map.of("axis", axis));
        }

        private void nest(int x, int y, int z, String facing, int... ticksInHive) {
            layout.beeNest(x + MIDDLE_X, y, z + MIDDLE_Z, facing, ticksInHive);
        }

        private void shell() {
            for (int y = form.floor; y < form.bough(); y++) {
                for (int x = -4; x <= 4; x++) {
                    for (int z = -4; z <= 4; z++) {
                        if (form.isShell(x, y, z) && !form.isBreach(x, y, z)) {
                            // No honey in the floor: it holds a player's feet.
                            put(x, y, z, y > form.floor && scatter(x, y, z, 8) == 0 ? HONEY : COMB);
                        }
                    }
                }
            }
        }

        private void honey() {
            // Beside the chest inside, and running out under the hive down to the ground.
            put(-1, form.floor + 1, -1, HONEY);
            put(-1, form.floor + 1, 1, HONEY);
            hang(-1, form.floor - 1, 1, form.floor);
            hang(1, form.floor - 1, -1, 1);
            hang(-2, form.floor, 2, form.floor);
            hang(-2, form.floor, -2, 1);
        }

        private void hang(int x, int top, int z, int length) {
            for (int y = top; y > top - length; y--) {
                put(x, y, z, HONEY);
            }
        }

        // Steps of one block each from the ground to the hive's floor.
        private void fallenComb() {
            for (int z = -1; z <= 0; z++) {
                for (int step = 0; step < form.floor; step++) {
                    for (int y = 0; y < form.floor - step; y++) {
                        put(3 + step, y, z, COMB);
                    }
                }
            }
            put(3, 0, 1, COMB);
            put(5, 0, 1, COMB);
        }

        // Bees come out one after another from half a minute after the chunk wakes, as each has been inside for a different time.
        private void nests() {
            int low = form.floor + 2;
            int high = form.floor + 4;
            nest(-1, low, 3, "south", 0, 250, 450);
            nest(1, low, -3, "north", 50, 200, 500);
            if (form == Form.GREAT) {
                nest(3, high, 0, "east", 100, 300, 550);
                nest(2, high, 3, "south", 150, 350, 400);
                nest(-2, high, -3, "north", 25, 225, 475);
            } else {
                nest(2, high, 0, "east", 100, 300, 550);
                nest(-2, low + 1, -3, "north", 25, 225, 475);
            }
        }

        private void wood() {
            int bough = form.bough();
            for (int y = 0; y <= bough; y++) {
                for (int x = -5; x <= -4; x++) {
                    for (int z = -1; z <= 0; z++) {
                        log(x, y, z, "y");
                    }
                }
            }
            // Roots at the trunk's foot.
            log(-6, 0, 0, "x");
            log(-5, 0, 1, "z");
            log(-5, 1, 1, "y");
            log(-4, 0, -2, "z");
            log(-6, 0, -1, "x");
            log(-4, 0, 1, "z");
            // The bough the hive hangs from, thicker by the trunk, and two short ones.
            for (int x = -3; x <= 3; x++) {
                log(x, bough, 0, "x");
            }
            log(-3, bough - 1, 0, "x");
            log(-3, bough, -1, "x");
            log(-2, bough, -1, "x");
            log(-4, bough, 1, "z");
            log(-4, bough, 2, "z");
            log(-5, bough, -2, "z");
        }

        private void leaves() {
            int bough = form.bough();
            int top = bough + (form == Form.GREAT ? 2 : 1);
            crown(-4, bough + 1, 1, 2.9, top);
            crown(-5, bough, -2, 2.2, top);
            crown(3, bough, 0, 2.3, top);
            crown(0, bough + 1, -1, 1.8, top);
        }

        private void crown(int x, int y, int z, double radius, int top) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = -1; dy <= 2; dy++) {
                        int px = x + dx;
                        int pz = z + dz;
                        boolean inside = Math.hypot(Math.hypot(dx, dz), 1.4 * dy) <= radius;
                        boolean kept = px >= -MIDDLE_X && px <= 5 && Math.abs(pz) <= MIDDLE_Z && y + dy >= form.bough() - 1 && y + dy <= top;
                        if (inside && kept && !form.holds(px, y + dy, pz) && scatter(px, y + dy, pz, 11) != 0) {
                            String leaf = tree.leaves.get(scatter(px, y + dy, pz, tree.leaves.size()));
                            layout.block(px + MIDDLE_X, y + dy, pz + MIDDLE_Z, leaf, Map.of("distance", "1", "persistent", "true", "waterlogged", "false"));
                        }
                    }
                }
            }
        }
    }
}
