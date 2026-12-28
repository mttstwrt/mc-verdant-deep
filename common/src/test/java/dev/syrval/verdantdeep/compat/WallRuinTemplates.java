package dev.syrval.verdantdeep.compat;

import static dev.syrval.verdantdeep.compat.CityRuinTemplates.AIR;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.ARCH;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.BAY;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.BRICK;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.CARVED;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.MOSS;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.RUBBLE;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.TRIM;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.noise;
import static dev.syrval.verdantdeep.compat.CityRuinTemplates.stair;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.Test;

/**
 * Makes the ruins in the wall's alcoves: run with {@code WRITE_WALL_RUINS=1} to write them into the mod's resources.
 *
 * <p>They have the arch and the column of the city's ruins ({@link CityRuinTemplates}), and the city's processors turn them into
 * its stone. All face north. Each is wider, taller and deeper than an alcove, and {@link WithinAlcoveProcessor} cuts it to the
 * alcove it stands in. Layer 0 takes the place of the alcove's floor.
 */
class WallRuinTemplates {
    private static final int WIDTH = 41;
    private static final int MIDDLE = 20;
    private static final int HEIGHT = 20;
    /** Of the front: from the step before it, along its columns, to the paving behind. */
    private static final int FRONT_DEPTH = 17;
    private static final int COLUMNS = 8;
    /** Of the back: its face is one block behind a step, and all behind that is solid. */
    private static final int BACK_DEPTH = 21;

    private final CityRuinTemplates ruin = new CityRuinTemplates();

    @Test
    void templates() throws IOException {
        for (String kind : new String[] {"shrine", "doorway", "collapsed"}) {
            for (int capital : new int[] {3, 4, 6}) {
                check("front/" + kind + "_" + capital, new WallRuinTemplates().front(kind, capital));
            }
            check("back/" + kind, new WallRuinTemplates().back(kind));
        }
    }

    private static void check(String name, CompoundTag built) throws IOException {
        Path path = Path.of("src/main/resources/data/verdant_deep/structure/wall_ruins", name + ".nbt");
        if ("1".equals(System.getenv("WRITE_WALL_RUINS"))) {
            Files.createDirectories(path.getParent());
            NbtIo.writeCompressed(built, path);
        }
        assertEquals(built, NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()));
    }

    // The front: a row of arches with the wall over them.

    private CompoundTag front(String kind, int capital) {
        ruin.size = new BlockPos(WIDTH, HEIGHT, FRONT_DEPTH);
        int cornice = capital + ARCH + 1;
        for (int x = MIDDLE % BAY - BAY / 2; x < WIDTH; x += BAY) {
            ruin.arch(x, capital, COLUMNS, Direction.EAST, true);
            ruin.arch(x, capital, COLUMNS + 1, Direction.EAST, false);
        }
        for (int x = MIDDLE % BAY - BAY / 2; x < WIDTH + BAY; x += BAY) {
            ruin.column(x, 0, COLUMNS, capital);
            ruin.fill(x, 1, COLUMNS + 1, x, capital, COLUMNS + 1, BRICK);
        }
        for (int x = 0; x < WIDTH; x++) {
            ruin.fill(x, cornice, COLUMNS, x, cornice, COLUMNS + 1, TRIM);
            ruin.put(x, cornice, COLUMNS - 1, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.SOUTH, Half.TOP));
            ruin.fill(x, cornice + 1, COLUMNS, x, HEIGHT - 1, COLUMNS + 1, BRICK);
        }
        ruin.blocks.keySet().removeIf(pos -> pos.getX() < 0 || pos.getX() >= WIDTH);
        switch (kind) {
            case "shrine" -> shrineFront(capital);
            case "doorway" -> doorwayFront(capital);
            default -> collapsedFront(capital);
        }
        pave();
        ruin.dress();
        // In the shallowest alcove the back's face is right behind this, and either piece may be placed last.
        ruin.blocks.keySet().removeIf(pos -> pos.getY() > 0 && pos.getZ() > COLUMNS + 2);
        // The middle arch stays clear to look through.
        ruin.blocks.entrySet().removeIf(block -> block.getValue().is(Blocks.VINE) && Math.abs(block.getKey().getX() - MIDDLE) < BAY / 2);
        // Clears what grew in the alcove from its mouth to the back of the arches. The room behind keeps its own.
        for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, WIDTH - 1, HEIGHT - 1, COLUMNS + 1)) {
            ruin.blocks.putIfAbsent(pos.immutable(), AIR);
        }
        return ruin.layout().save(ruin.size);
    }

    private void shrineFront(int capital) {
        lantern(MIDDLE, capital + ARCH - 1, COLUMNS, true);
        ruin.rubble(MIDDLE - 9, COLUMNS - 3, 1.8, 1);
        ruin.rubble(MIDDLE + 11, COLUMNS - 2, 2.4, 2);
        ruin.rubble(MIDDLE + 7, COLUMNS + 2, 1.8, 1);
    }

    // Only the middle arch is open, with a smaller door in it. The others are closed up behind their columns.
    private void doorwayFront(int capital) {
        fillOpen(0, capital, WIDTH - 1);
        ruin.blocks.keySet().removeIf(pos -> pos.getZ() == COLUMNS + 1 && Math.abs(pos.getX() - MIDDLE) <= 1 && pos.getY() > 0 && pos.getY() < capital + 2);
        for (int side = -2; side <= 2; side += 4) {
            ruin.fill(MIDDLE + side, 1, COLUMNS + 1, MIDDLE + side, capital + 1, COLUMNS + 1, TRIM);
        }
        ruin.fill(MIDDLE - 1, capital + 2, COLUMNS + 1, MIDDLE + 1, capital + 2, COLUMNS + 1, TRIM);
        ruin.put(MIDDLE, capital + 2, COLUMNS + 1, CARVED);
        lantern(MIDDLE, capital + ARCH - 1, COLUMNS, true);
        ruin.rubble(MIDDLE + 4, COLUMNS - 4, 1.8, 1);
        ruin.rubble(MIDDLE - 7, COLUMNS - 2, 1.6, 1);
    }

    // Everything between the left column of the middle arch and the bay beyond the right one has come down.
    private void collapsedFront(int capital) {
        fillOpen(0, capital, MIDDLE - BAY / 2);
        fillOpen(MIDDLE + BAY / 2, capital, WIDTH - 1);
        breakAbove((x, z) -> {
            int right = x - MIDDLE;
            int rough = (int) (noise(x, 5, z) * 2);
            if (right <= -3) {
                return HEIGHT;
            }
            if (right <= 2) {
                // What is left of the arch reaches out from its column.
                return right <= -1 ? capital + ARCH + rough : 0;
            }
            return right <= 5 ? 2 + (right == 4 ? 1 : 0) : Math.min(HEIGHT, 1 + (right - 5) + rough);
        });
        ruin.rubble(MIDDLE + 4, COLUMNS - 3, 3, 3);
        ruin.rubble(MIDDLE + 5, COLUMNS + 1, 3.4, 3);
        ruin.rubble(MIDDLE - 5, COLUMNS + 2, 1.8, 1);
        // Where the heaps overlap, one lies on the other's slabs.
        ruin.blocks.replaceAll((pos, block) -> block.getBlock() instanceof SlabBlock && ruin.blocks.containsKey(pos.above()) ? RUBBLE : block);
        // The shaft of the fallen column.
        for (int x = MIDDLE + 1; x <= MIDDLE + 5; x++) {
            ruin.put(x, 1, COLUMNS - 5, x == MIDDLE + 5 ? CARVED : TRIM);
        }
    }

    // Closes the arches between two columns, one block behind their face.
    private void fillOpen(int from, int capital, int to) {
        for (int x = from; x <= to; x++) {
            for (int y = 1; y < capital + ARCH; y++) {
                ruin.blocks.putIfAbsent(new BlockPos(x, y, COLUMNS + 1), BRICK);
            }
        }
    }

    // Paved along the middle, and less and less to the sides.
    private void pave() {
        for (int x = 0; x < WIDTH; x++) {
            for (int z = 0; z <= COLUMNS + 5; z++) {
                int side = Math.abs(x - MIDDLE);
                boolean underWall = z == COLUMNS || z == COLUMNS + 1;
                if (side <= 1 || underWall || noise(x, 0, z) > 0.1 + side * 0.08) {
                    ruin.blocks.putIfAbsent(new BlockPos(x, 0, z), side == 0 && z % 4 == 2 ? CARVED
                            : side <= 1 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : BRICK);
                    if (side > 1 && !underWall && noise(x, 2, z) < 0.2) {
                        ruin.blocks.putIfAbsent(new BlockPos(x, 1, z), MOSS);
                    }
                }
            }
        }
    }

    // The back: masonry with two pilasters round a niche.

    private static final int FACE = 1;
    private static final int NICHE_BACK = 3;
    private static final int PILASTER = 5;
    /** The masonry round the niche, to either side of its middle. Beyond it the wall is rough dark rock, so that the arches of the front stand out. */
    private static final int BUILT = 5;
    private final BlockState rock = Blocks.BLACKSTONE.defaultBlockState();

    private CompoundTag back(String kind) {
        ruin.size = new BlockPos(WIDTH, HEIGHT, BACK_DEPTH);
        ruin.fill(0, 1, FACE, WIDTH - 1, HEIGHT - 1, BACK_DEPTH - 1, rock);
        ruin.fill(MIDDLE - BUILT, 1, FACE, MIDDLE + BUILT, HEIGHT - 1, FACE + 2, BRICK);
        ruin.fill(MIDDLE - BUILT, PILASTER + 2, FACE, MIDDLE + BUILT, PILASTER + 2, FACE, TRIM);
        for (int side = -BAY / 2; side <= BAY / 2; side += BAY) {
            ruin.fill(MIDDLE + side, 1, FACE, MIDDLE + side, PILASTER - 1, FACE, TRIM);
            ruin.put(MIDDLE + side, PILASTER, FACE, CARVED);
        }
        // Three wide, with a round head.
        for (int y = 1; y <= PILASTER; y++) {
            for (int x = MIDDLE - 1; x <= MIDDLE + 1; x++) {
                for (int z = FACE; z < NICHE_BACK; z++) {
                    ruin.blocks.remove(new BlockPos(x, y, z));
                }
            }
            for (int side = -2; side <= 2; side += 4) {
                ruin.put(MIDDLE + side, y, FACE, TRIM);
            }
        }
        for (int z = FACE; z < NICHE_BACK; z++) {
            ruin.put(MIDDLE - 1, PILASTER, z, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.WEST, Half.TOP));
            ruin.put(MIDDLE + 1, PILASTER, z, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.EAST, Half.TOP));
        }
        ruin.put(MIDDLE, PILASTER + 1, FACE, CARVED);
        ruin.fill(MIDDLE - 2, 0, 0, MIDDLE + 2, 0, FACE + 1, TRIM);
        switch (kind) {
            case "shrine" -> shrineBack();
            case "doorway" -> doorwayBack();
            default -> collapsedBack();
        }
        return ruin.layout().save(ruin.size);
    }

    private void shrineBack() {
        BlockState step = stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.SOUTH, Half.BOTTOM);
        ruin.fill(MIDDLE - 1, 1, FACE, MIDDLE + 1, 1, FACE, step);
        ruin.fill(MIDDLE - 1, 1, FACE + 1, MIDDLE + 1, 1, FACE + 1, TRIM);
        ruin.put(MIDDLE, 2, FACE + 1, Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState());
        ruin.put(MIDDLE, 3, FACE + 1, CARVED);
        lantern(MIDDLE - 1, 2, FACE + 1, false);
        lantern(MIDDLE + 1, 2, FACE + 1, false);
        ruin.put(MIDDLE - 3, 1, 0, MOSS);
        ruin.put(MIDDLE + 4, 1, 0, MOSS);
    }

    // A door that was walled up.
    private void doorwayBack() {
        for (int x = MIDDLE - 1; x <= MIDDLE + 1; x++) {
            for (int y = 1; y < PILASTER; y++) {
                ruin.put(x, y, FACE + 1, noise(x, y, 0) < 0.7 ? RUBBLE : BRICK);
            }
        }
        lantern(MIDDLE - 3, 1, 0, false);
    }

    private void collapsedBack() {
        ruin.put(MIDDLE, 1, FACE + 1, CARVED);
        lantern(MIDDLE, 2, FACE + 1, false);
        ruin.put(MIDDLE - 1, 1, FACE + 1, Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState());
        ruin.put(MIDDLE + 1, 1, FACE, Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState());
        for (int x = MIDDLE + 2; x < WIDTH; x++) {
            if (noise(x, 3, 0) < 0.7) {
                ruin.put(x, 1, 0, noise(x, 4, 0) < 0.5 ? RUBBLE : Blocks.COBBLED_DEEPSLATE_SLAB.defaultBlockState());
            }
        }
    }

    private void lantern(int x, int y, int z, boolean hanging) {
        ruin.put(x, y, z, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hanging));
    }

    private void breakAbove(IntBinaryOperator top) {
        ruin.blocks.keySet().removeIf(pos -> pos.getY() > top.applyAsInt(pos.getX(), pos.getZ()));
        ruin.dropLoose();
    }
}
