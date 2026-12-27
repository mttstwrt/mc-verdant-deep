package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

/** Run with WRITE_SPIDER_NESTS=1 to regenerate the two pieces. Both face north and have the same landing and room. */
class SpiderNestTemplates {
    private final TemplateLayout layout = new TemplateLayout();

    @Test
    void templates() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path folder = Path.of("src/main/resources/data/verdant_deep/structure/spider_nests");
        for (String name : new String[]{"hanging", "wall"}) {
            Path path = folder.resolve(name + ".nbt");
            CompoundTag built = new SpiderNestTemplates().build(name.equals("hanging"));
            if ("1".equals(System.getenv("WRITE_SPIDER_NESTS"))) {
                Files.createDirectories(folder);
                NbtIo.writeCompressed(built, path);
            }
            assertEquals(built, NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()));
        }
    }

    private CompoundTag build(boolean hanging) {
        shell(hanging);
        // Silk gathered on the lip. Leave the middle clear from the landing to the chest.
        for (int side : new int[]{-1, 1}) {
            for (int z = 0; z <= 3; z++) {
                put(6 + side * 2, 1, z, "cobweb");
            }
            put(6 + side, 3, 1, "cobweb");
            put(6 + side * 3, 2, 1, "cobweb");
            put(6 + side * 3, 3, 2, "cobweb");
            put(6 + side * 2, 4, 2, "cobweb");
        }
        cocoon(3, 5, 2);
        cocoon(9, 7, 3);
        cocoon(5, 10, 2);
        for (int z : new int[]{2, 3, 6, 9}) {
            put(6, 1, z, "tripwire");
        }
        layout.block(8, 1, 5, "minecraft:bone_block", Map.of("axis", "z"));
        layout.block(8, 1, 6, "minecraft:bone_block", Map.of("axis", "z"));
        layout.block(3, 1, 7, "minecraft:skeleton_skull", Map.of("rotation", "11"));
        layout.block(7, 1, 8, "minecraft:skeleton_skull", Map.of("rotation", "6"));
        layout.spawner(4, 1, 8, "minecraft:cave_spider");
        layout.chest(7, 1, 10, "north", "verdant_deep:chests/spider_nest");
        put(7, 2, 10, "air");
        return layout.save();
    }

    private void put(int x, int y, int z, String name) {
        layout.block(x, y, z, "minecraft:" + name);
    }

    private void cocoon(int x, int z, int bottom) {
        put(x, bottom - 1, z, "cobweb");
        put(x, bottom, z, "white_wool");
        put(x, bottom + 1, z, "light_gray_wool");
        for (int y = bottom + 2; y <= 5; y++) {
            put(x, y, z, "cobweb");
        }
        put(x + 1, bottom, z, "cobweb");
        put(x - 1, bottom + 1, z, "cobweb");
        put(x, bottom + 1, z - 1, "cobweb");
    }

    private void shell(boolean hanging) {
        for (int x = 0; x <= 12; x++) {
            for (int z = 0; z <= 12; z++) {
                double radius = Math.hypot(x - 6, z - 6);
                int side = Math.abs(x - 6);
                for (int y = 0; y <= 7; y++) {
                    // Place air explicitly to cut into the wall. Keep the outside corners in their original terrain.
                    boolean door = z <= 3 && side <= 1 && y >= 1 && y <= 3;
                    boolean room = y >= 1 && y <= 5 && radius <= (y == 5 ? 3.8 : 4.7);
                    int speck = Math.floorMod(x * 13 + y * 17 + z * 7 + x * z, 11);
                    if (door || room) {
                        boolean web = !door && (y == 5 || radius > 3.4 && side > 1 || y >= 4 && side > 0) && speck < 6;
                        put(x, y, z, web ? "cobweb" : "air");
                    } else if (radius <= (y == 7 ? 3 : y == 0 || y == 6 ? 5.2 : 6.2) || z <= 2 && side <= 2 && y <= 4) {
                        boolean silk = hanging && y > 0 && (y + side + z) % 5 <= 1 || z < 3 && y > 0 && speck < 4;
                        String stone = speck < 4 ? "tuff" : speck < 7 ? "cobbled_deepslate" : "deepslate";
                        put(x, y, z, silk ? (speck < 5 ? "white_wool" : "light_gray_wool") : stone);
                    }
                }
            }
        }
    }
}
