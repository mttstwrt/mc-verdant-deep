package dev.syrval.verdantdeep.compat;

import static dev.syrval.verdantdeep.compat.Aqueduct.HEAD;
import static dev.syrval.verdantdeep.compat.Aqueduct.LIP;
import static dev.syrval.verdantdeep.compat.Aqueduct.RUN;
import static dev.syrval.verdantdeep.compat.Aqueduct.SPOUT_LENGTH;
import static dev.syrval.verdantdeep.compat.Aqueduct.bed;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.syrval.verdantdeep.compat.Aqueduct.Channel;
import dev.syrval.verdantdeep.compat.Aqueduct.Section;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import org.junit.jupiter.api.Test;

/**
 * Makes the city's central pool, aqueducts and ruined arcade: run with {@code WRITE_CITY_RUINS=1} to write them into the mod's resources.
 *
 * <p>The aqueducts and arcade are built from the same {@link #column} and {@link #arch}, 8 blocks apart, so that they look like one builder's work.
 * They use the deepslate blocks of vanilla's city pieces, which the city's processors turn into its own stone. Layer 0 is level
 * with the ground beside the city's walls, so a floor there is walked on without a step. The columns' feet are the polished
 * deepslate of layer 0, which {@link FootingProcessor} carries on down where the ground is lower.
 */
class CityRuinTemplates {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** From one column to the next. An arch spans the 5 blocks between their capitals. */
    static final int BAY = 8;
    /** From the layer of the capitals to the keystone. */
    static final int ARCH = 4;

    static final BlockState AIR = Blocks.AIR.defaultBlockState();
    static final BlockState BRICK = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
    static final BlockState TRIM = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    static final BlockState CARVED = Blocks.CHISELED_DEEPSLATE.defaultBlockState();
    static final BlockState RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
    private static final BlockState SILT = Blocks.MOSS_BLOCK.defaultBlockState();
    static final BlockState MOSS = Blocks.MOSS_CARPET.defaultBlockState();

    final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    BlockPos size;

    @Test
    void templates() throws IOException {
        check("arcade", new CityRuinTemplates().arcade());
        check("pool", new CityRuinTemplates().pool());
        for (boolean wet : new boolean[] {true, false}) {
            var line = new CityRuinTemplates();
            line.aqueduct(wet);
            Section[] sections = Section.values();
            for (int i = 0; i < sections.length; i++) {
                check(sections[i].template(wet), line.length(sections[i].start, i + 1 < sections.length ? sections[i + 1].start : LENGTH));
            }
        }
        for (int landing : Aqueduct.SPUR_LANDINGS) {
            var line = new CityRuinTemplates();
            line.channelUnder(landing);
            check(Channel.last(landing), line.length(Channel.LAST, LENGTH));
            if (landing < Channel.LAST) {
                // The waterfall itself lies on the end of the length before, and its template has the water there.
                continue;
            }
            // Below the last length the channel is the same wherever the waterfall lands.
            Channel[] lengths = Channel.values();
            for (int i = 0; i < lengths.length; i++) {
                check(lengths[i].template(), line.length(lengths[i].start, i + 1 < lengths.length ? lengths[i + 1].start : Channel.LAST));
            }
        }
        for (int drop = Aqueduct.LOW_DROP; drop <= Aqueduct.GREATEST_DROP; drop++) {
            check(Aqueduct.waterfallTemplate(drop), new CityRuinTemplates().waterfall(drop));
            check(Aqueduct.spurTemplate(drop), new CityRuinTemplates().spur(drop));
        }
    }

    private CompoundTag length(int start, int end) {
        return slice(start, end).save(new BlockPos(end - start, 1, size.getZ()));
    }

    private static void check(String name, CompoundTag built) throws IOException {
        Path path = Path.of("src/main/resources/data/verdant_deep/structure/city", name + ".nbt");
        if ("1".equals(System.getenv("WRITE_CITY_RUINS"))) {
            Files.createDirectories(path.getParent());
            NbtIo.writeCompressed(built, path);
        }
        assertEquals(built, NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()));
    }

    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAMP = Blocks.SEA_LANTERN.defaultBlockState();
    private static final BlockState INLAY = Blocks.DARK_PRISMARINE.defaultBlockState();

    // A stepped octagonal basin. The top course is level with the feet of the piers.
    private CompoundTag pool() {
        int r = RavineCityStructure.POOL_RADIUS;
        size = new BlockPos(2 * r + 1, 5, 2 * r + 1);
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                int a = Math.abs(x);
                int b = Math.abs(z);
                int ring = Math.max(Math.max(a, b), (a + b) * 7 / 10);
                if (ring > r) {
                    continue;
                }
                int bed = ring <= 8 ? 0 : ring <= 10 ? 1 : ring <= 12 ? 2 : 4;
                fill(x + r, 0, z + r, x + r, bed, z + r, BRICK);
                boolean ray = a == b || a == 0 || b == 0;
                BlockState tile = ring == 13 || ring == 10 || ring == 4 || ray ? INLAY : TRIM;
                if (ray && (ring == 4 || ring == 10 || ring == 14)) {
                    tile = LAMP;
                } else if (ring == 0 || ring == 14 && (a + b) % 3 == 0) {
                    tile = CARVED;
                }
                put(x + r, bed, z + r, tile);
                if (bed < 4) {
                    // Meet the falling water directly. Template placement need not schedule a fluid tick over air.
                    fill(x + r, bed + 1, z + r, x + r, 4, z + r, WATER);
                }
            }
        }
        return layout().save(size);
    }

    // Draw one continuous line before cutting it into templates, so stairs and hanging vines agree across seams.
    private static final int LOWER_CAPITAL = 5;
    private static final int DECK = LOWER_CAPITAL + ARCH + 1;
    private static final int MIDDLE = Aqueduct.HALF_WIDTH;
    private static final int BREACH = 80;
    // The rock closes round the last arches this far out, wherever the wall is uneven.
    private static final int LENGTH = 140;
    /** Where the dry line's spring was, over its bed. */
    private static final int SPRING = 32;

    /** The masonry, which roots may interrupt, and the dry line's channel with it. A working line's channel is {@link #channelUnder}. */
    private void aqueduct(boolean wet) {
        size = new BlockPos(LENGTH, SPRING + 3, 2 * MIDDLE + 1);
        for (int x = 16; x <= 128; x += BAY) {
            pier(x);
        }
        for (int x = 8; x < 128; x += BAY) {
            span(x);
        }
        for (int x = 11; x < HEAD; x++) {
            ledge(x, DECK, MIDDLE);
            ledge(x, bed(x), MIDDLE);
        }
        if (!wet) {
            blocks.keySet().removeIf(pos -> pos.getY() > brokenTop(pos));
            dropLoose();
            fallenChannel();
            rubble(BREACH + 5, 0, 1.8, 1);
            rubble(BREACH - 3, 1, 1.6, 1);
        }
        // Rock in front of a waterfall would hide it.
        abutment(wet ? Aqueduct.LANDINGS[Aqueduct.LANDINGS.length - 1] + 3 : HEAD + 4);
        if (!wet) {
            dryIntake();
        }
        blocks.keySet().removeIf(pos -> pos.getX() < 11);
        dress();
        if (!wet) {
            dryChannel();
            dropLoose();
        }
    }

    private void pier(int x) {
        for (int z : new int[] {MIDDLE - 2, MIDDLE + 2}) {
            column(x, 0, z, LOWER_CAPITAL);
            if (x >= 40) {
                column(x, DECK, z, bed(x) - ARCH - 1);
            }
        }
        fill(x - 1, 0, MIDDLE - 1, x + 1, 0, MIDDLE + 1, TRIM);
        fill(x - 1, 1, MIDDLE - 1, x + 1, bed(x) - 1, MIDDLE + 1, BRICK);
    }

    private void span(int x) {
        int upper = bed(x) - ARCH - 1;
        for (int z = MIDDLE - 2; z <= MIDDLE + 2; z++) {
            boolean face = Math.abs(z - MIDDLE) == 2;
            arch(x, LOWER_CAPITAL, z, Direction.EAST, face);
            if (x >= 40) {
                arch(x, upper, z, Direction.EAST, face);
            }
            for (int step = 0; step < BAY; step++) {
                int bottom = x >= 40 ? upper + ARCH + 1 : DECK + 1;
                for (int y = bottom; y < bed(x + step); y++) {
                    put(x + step, y, z, face && step == BAY / 2 ? CARVED : BRICK);
                }
            }
        }
    }

    /** A trough's bed and sides at one distance, with nothing in it. */
    private void trough(int x, BlockState bed) {
        int y = bed(x);
        for (int z = MIDDLE - 2; z <= MIDDLE + 2; z++) {
            put(x, y, z, bed);
            if (Math.abs(z - MIDDLE) == 2) {
                put(x, y + 1, z, x % BAY == 0 ? CARVED : BRICK);
                put(x, y + 2, z, BRICK);
                if (x % BAY == 0) {
                    put(x, y + 3, z, Blocks.SOUL_LANTERN.defaultBlockState());
                } else if (noise(x, 4, z) > 0.3) {
                    put(x, y + 3, z, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
                }
            }
        }
    }

    private void dryChannel() {
        for (int x = 11; x <= HEAD; x++) {
            int y = bed(x);
            var kept = new LinkedHashMap<>(blocks);
            trough(x, TRIM);
            for (int z = MIDDLE - 2; z <= MIDDLE + 2; z++) {
                if (brokenTop(new BlockPos(x, y, z)) < y) {
                    for (int up = 0; up <= 3; up++) {
                        var pos = new BlockPos(x, y + up, z);
                        blocks.remove(pos);
                        if (kept.containsKey(pos)) {
                            blocks.put(pos, kept.get(pos));
                        }
                    }
                    continue;
                }
                put(x, y, z, noise(x, 1, z) < 0.35 ? SILT : TRIM);
                if (Math.abs(z - MIDDLE) < 2) {
                    put(x, y + 1, z, noise(x, 2, z) < 0.3 ? MOSS : AIR);
                }
            }
        }
    }

    /**
     * A working line's channel. The water comes down {@code landing} blocks from the pool's middle, against a head wall that
     * stands over the sides. From there out to the cavern's wall the old channel is filled and paved.
     */
    private void channelUnder(int landing) {
        size = new BlockPos(LENGTH, bed(LENGTH) + 5, 2 * MIDDLE + 1);
        for (int x = LIP + 1; x <= landing; x++) {
            trough(x, TRIM);
            int y = bed(x);
            int run = Math.floorMod(HEAD - x, RUN);
            for (int z = MIDDLE - 1; z <= MIDDLE + 1; z++) {
                put(x, y + 1, z, flow(run == 0 ? 8 : run));
                put(x, y + 2, z, run == 0 ? flow(x == landing ? 8 : 7) : AIR);
                put(x, y + 3, z, AIR);
            }
        }
        for (int z = MIDDLE - 1; z <= MIDDLE + 1; z++) {
            fill(LIP, 1, z, LIP, bed(LIP + 1), z, flow(8));
            put(LIP, bed(LIP + 1) + 1, z, flow(7));
        }
        int deck = Math.max(bed(landing), bed(HEAD)) + 2;
        for (int x = landing + 1; x < LENGTH; x++) {
            fill(x, bed(Math.min(x, HEAD)), MIDDLE - 2, x, deck, MIDDLE + 2, BRICK);
            for (int z = MIDDLE - 2; z <= MIDDLE + 2; z++) {
                boolean edge = Math.abs(z - MIDDLE) == 2;
                put(x, deck, z, edge ? BRICK : noise(x, 5, z) < 0.3 ? SILT : TRIM);
                if (edge && noise(x, 4, z) > 0.3) {
                    put(x, deck + 1, z, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
                }
            }
        }
        fill(landing + 1, deck, MIDDLE - 1, landing + 1, deck + 1, MIDDLE + 1, BRICK);
        put(landing + 1, deck + 1, MIDDLE, CARVED);
        for (int z : new int[] {MIDDLE - 2, MIDDLE + 2}) {
            fill(landing + 1, deck, z, landing + 1, deck + 1, z, CARVED);
            put(landing + 1, deck + 2, z, Blocks.SOUL_LANTERN.defaultBlockState());
        }
    }

    private static final int SPOUT_FACE = 3;

    /**
     * Water {@code drop} blocks high and the spout it leaves by. The first course is the one before the water, and layer 0 is
     * the water it lands in. The spout grows out of the cavern's wall on a shoulder of rock, which reaches back as far as the
     * wall may recede there.
     */
    private CompoundTag waterfall(int drop) {
        size = new BlockPos(SPOUT_LENGTH, drop + 5, 2 * MIDDLE + 1);
        // Roots and leaves would hide the water.
        fill(0, 3, MIDDLE - 2, 2, drop + 1, MIDDLE + 2, AIR);
        shoulder(0, SPOUT_FACE, SPOUT_LENGTH, drop);
        fill(2, drop - 2, MIDDLE - 2, 4, drop + 1, MIDDLE + 2, BRICK);
        fill(2, drop - 2, MIDDLE - 2, 2, drop - 2, MIDDLE + 2, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.EAST, Half.TOP));
        fill(2, drop - 1, MIDDLE - 1, 2, drop - 1, MIDDLE + 1, TRIM);
        fill(1, drop + 1, MIDDLE - 2, 1, drop + 1, MIDDLE + 2, TRIM);
        put(1, drop + 1, MIDDLE, CARVED);
        for (int z : new int[] {MIDDLE - 2, MIDDLE + 2}) {
            fill(1, drop - 1, z, 2, drop, z, CARVED);
            put(1, drop + 1, z, LAMP);
        }
        fill(1, drop + 2, MIDDLE - 1, 2, drop + 2, MIDDLE + 1, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
        fill(2, drop, MIDDLE - 1, 2, drop, MIDDLE + 1, WATER);
        fill(1, 1, MIDDLE - 1, 1, drop - 1, MIDDLE + 1, flow(8));
        fill(1, drop, MIDDLE - 1, 1, drop, MIDDLE + 1, flow(1));
        dressStairs();
        return layout().save(size);
    }

    private CompoundTag spur(int drop) {
        size = new BlockPos(SPOUT_LENGTH, drop + 5, 2 * MIDDLE + 1);
        shoulder(SPOUT_LENGTH, SPOUT_LENGTH, 2 * SPOUT_LENGTH, drop);
        return layout().save(size);
    }

    // The rock behind a spout. Courses count from the one before the water, and the template starts at course {@code origin}.
    private void shoulder(int origin, int from, int to, int drop) {
        for (int x = from; x < to; x++) {
            int half = Math.min(x, MIDDLE);
            for (int z = MIDDLE - half; z <= MIDDLE + half; z++) {
                int aside = Math.abs(z - MIDDLE);
                double rough = noise(x, 13, z);
                int bottom = drop - 1 - Math.min(x - SPOUT_FACE + 1, 7) + Math.max(0, aside - 1) + (int) (rough * 2);
                int top = drop + 1 + Math.min(x - SPOUT_FACE, 3) - Math.max(0, aside - 2) + (int) (noise(x, 14, z) * 2);
                // Nothing in layer 0, where the footings would carry it down to the ground.
                fill(x - origin, Math.max(bottom, 1), z, x - origin, Math.min(top, size.getY() - 1), z, Blocks.DEEPSLATE.defaultBlockState());
            }
        }
    }

    private static BlockState flow(int level) {
        return WATER.setValue(LiquidBlock.LEVEL, level);
    }

    // The last arches run into the hillside, and the rock is carried on where the slope recedes behind them.
    private void abutment(int rock) {
        for (int x = HEAD; x < size.getX(); x++) {
            ledge(x, DECK, MIDDLE);
            ledge(x, bed(HEAD), MIDDLE);
            if (x >= rock) {
                int width = 2 + (int) (noise(x, 2, 0) * 2);
                for (int z = MIDDLE - width; z <= MIDDLE + width; z++) {
                    int top = SPRING + (int) (noise(x, 3, z) * 3) - Math.abs(z - MIDDLE);
                    fill(x, bed(HEAD) + 1, z, x, top, z, Blocks.DEEPSLATE.defaultBlockState());
                }
            }
            if (x >= 128) {
                fill(x, 0, MIDDLE - 2, x, 0, MIDDLE + 2, TRIM);
                fill(x, 1, MIDDLE - 2, x, bed(HEAD) - 1, MIDDLE + 2, BRICK);
            }
        }
    }

    private void dryIntake() {
        fill(HEAD + 1, bed(HEAD) + 1, 2, HEAD + 3, SPRING + 1, 6, BRICK);
        for (int z : new int[] {2, 6}) {
            column(HEAD + 1, bed(HEAD), z, SPRING + 1);
            put(HEAD, SPRING, z, CARVED);
            put(HEAD, SPRING + 1, z, LAMP);
        }
        fill(HEAD, SPRING + 1, 3, HEAD, SPRING + 1, 5, TRIM);
        put(HEAD, SPRING + 1, MIDDLE, CARVED);
        fill(HEAD + 1, SPRING, 3, HEAD + 1, SPRING, 5, SILT);
        fill(HEAD - 3, bed(HEAD) + 4, 3, HEAD, SPRING, 5, AIR);
    }

    private static int brokenTop(BlockPos pos) {
        int distance = Math.abs(pos.getX() - BREACH);
        int rough = (int) (noise(pos.getX() / 2, 8, pos.getZ()) * 3);
        if (distance >= 7 || pos.getY() >= bed(pos.getX()) && distance >= 3 + rough) {
            return Integer.MAX_VALUE;
        }
        if (distance <= 1) {
            return LOWER_CAPITAL + rough + 1;
        }
        return distance <= 3 ? 0 : DECK - rough;
    }

    // A length of the channel lies across the gap where it fell, broken in two, so that both faces look into its end.
    private void fallenChannel() {
        for (int z = 1; z <= 8; z++) {
            int lift = z >= 5 ? 1 : 0;
            fill(BREACH + 2, 0, z, BREACH + 6, 1 + lift, z, BRICK);
            fill(BREACH + 3, 1 + lift, z, BREACH + 5, 1 + lift, z, noise(0, 12, z) < 0.6 ? SILT : TRIM);
            fill(BREACH + 2, 2 + lift, z, BREACH + 2, z == 4 || z == 8 ? 2 : 3 + lift, z, BRICK);
            fill(BREACH + 6, 2 + lift, z, BREACH + 6, z == 1 || z == 5 ? 2 + lift : 3 + lift, z, BRICK);
            put(BREACH + 3 + z % 3, 2 + lift, z, MOSS);
        }
    }

    // Arcade: a covered walk along x between two rows of columns, 13 wide with a clear row on either side.

    private static final int ARCADE_LENGTH = 37;
    private static final int ARCADE_CAPITAL = 6;
    private static final int ARCADE_ROOF = ARCADE_CAPITAL + ARCH + 1;

    private CompoundTag arcade() {
        size = new BlockPos(ARCADE_LENGTH, ARCADE_ROOF + 1, 13);
        int middle = 6;
        int north = middle - BAY / 2;
        int south = middle + BAY / 2;
        for (int x = 0; x < ARCADE_LENGTH; x++) {
            for (int z = north; z <= south; z++) {
                // The floor breaks up towards the far end, but the way down its middle stays whole.
                int side = Math.abs(z - middle);
                if (side == 0 || noise(x, 0, z) > x / 60.0 + side * 0.08 - 0.1) {
                    put(x, 0, z, side == 0 && x % 4 == 2 ? CARVED : side <= 1 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : BRICK);
                }
            }
        }
        for (int x = 2; x < ARCADE_LENGTH; x += BAY) {
            column(x, 0, north, ARCADE_CAPITAL);
            column(x, 0, south, ARCADE_CAPITAL);
            arch(x, ARCADE_CAPITAL, north, Direction.SOUTH, true);
            if (x + BAY < ARCADE_LENGTH) {
                arch(x, ARCADE_CAPITAL, north, Direction.EAST, true);
                arch(x, ARCADE_CAPITAL, south, Direction.EAST, true);
            }
        }
        for (int x = 1; x < ARCADE_LENGTH - 1; x++) {
            for (int z = north; z <= south; z++) {
                boolean edge = z == north || z == south;
                put(x, ARCADE_ROOF, z, edge ? TRIM : Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState());
            }
            put(x, ARCADE_ROOF, north - 1, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.SOUTH, Half.TOP));
            put(x, ARCADE_ROOF, south + 1, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.NORTH, Half.TOP));
        }
        blocks.entrySet().removeIf(block -> block.getKey().getY() > arcadeTop(block.getKey(), north, south));
        dropLoose();
        put(10, ARCADE_CAPITAL + ARCH - 1, middle, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        // One shaft lies where it fell, clear of the way through.
        for (int x = 28; x <= 32; x++) {
            put(x, 1, south - 1, x == 32 ? CARVED : TRIM);
        }
        rubble(30, south + 1, 2.2, 2);
        rubble(22, south, 1.8, 1);
        rubble(33, north, 1.8, 1);
        dress();
        var layout = layout();
        layout.jigsaw(0, 1, size.getZ() / 2, "west_up", "minecraft:connect_structure");
        layout.jigsaw(size.getX() / 2, 1, 0, "north_up", "minecraft:connect_structure");
        return layout.save(size);
    }

    /** The highest layer left standing. The walk is whole at its near end; the south side goes first, then the fourth row and fifth. */
    private static int arcadeTop(BlockPos pos, int north, int south) {
        int x = pos.getX();
        int z = pos.getZ();
        double noise = noise(x, 6, z);
        if (pos.getY() == 0) {
            return 0;
        }
        if (x >= 33) {
            return z > 6 ? 1 : 3;
        }
        if (x >= 25) {
            boolean column = x <= 27;
            if (z <= north + 1) {
                return column ? ARCADE_ROOF - 1 : x <= 29 ? ARCADE_CAPITAL + ARCH - 1 : 0;
            }
            return !column ? 0 : z >= south - 1 ? 4 : z <= north + 3 ? ARCADE_CAPITAL + ARCH - 1 : 0;
        }
        // South of the middle the second and third bays are open to the sky, their arches broken at the crown.
        boolean row = Math.floorMod(x - 2, BAY) <= 1 || Math.floorMod(x - 2, BAY) == 7;
        if (x > 11 && z >= south - 1 && !row) {
            int fromColumn = Math.min(Math.floorMod(x - 2, BAY), BAY - Math.floorMod(x - 2, BAY));
            return x > 18 && fromColumn > 1 + (x < 22 ? 1 : 0) ? 0 : fromColumn > 2 ? 0 : ARCADE_CAPITAL + ARCH;
        }
        boolean roofed = x <= 9 ? noise > 0.1 : z <= north + 1 || z <= 6 - (x - 9) / 4 && noise > 0.25;
        boolean border = x <= 11 && (z <= north || z >= south) || z <= north;
        return roofed || border ? ARCADE_ROOF : ARCADE_ROOF - 1;
    }

    // The shared parts.

    /** A round-looking shaft on a stepped foot, with a capital that spreads to carry an arch on every side. */
    void column(int x, int foot, int z, int capital) {
        if (foot == 0) {
            fill(x - 1, 0, z - 1, x + 1, 0, z + 1, TRIM);
            ring(x, 1, z, Half.BOTTOM);
            put(x, 1, z, TRIM);
            fill(x, 2, z, x, capital - 1, z, TRIM);
        } else {
            fill(x, foot, z, x, capital - 1, z, TRIM);
        }
        ring(x, capital, z, Half.TOP);
        put(x, capital, z, CARVED);
    }

    // Stairs round a block, their full sides towards it.
    private void ring(int x, int y, int z, Half half) {
        for (int dx = -1; dx <= 1; dx++) {
            put(x + dx, y, z - 1, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.SOUTH, half));
            put(x + dx, y, z + 1, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.NORTH, half));
        }
        put(x - 1, y, z, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.EAST, half));
        put(x + 1, y, z, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.WEST, half));
    }

    /** A round arch from the capital at a column to the next one, one block thick, with the wall over it up to its keystone. */
    void arch(int x, int capital, int z, Direction along, boolean keystone) {
        for (int step = 0; step <= BAY; step++) {
            int fromEnd = Math.min(step, BAY - step);
            for (int up = 1; up <= ARCH; up++) {
                if (fromEnd > up && up < ARCH) {
                    continue;
                }
                boolean curve = fromEnd == up && up > 1 && up < ARCH;
                BlockState state = curve ? stair(Blocks.POLISHED_DEEPSLATE_STAIRS, step < BAY / 2 ? along.getOpposite() : along, Half.TOP)
                        : fromEnd == BAY / 2 && keystone ? CARVED : BRICK;
                put(x + along.getStepX() * step, capital + up, z + along.getStepZ() * step, state);
            }
        }
    }

    // A floor course of the aqueduct that stands out from both faces.
    private void ledge(int x, int y, int middle) {
        fill(x, y, middle - 2, x, y, middle + 2, BRICK);
        put(x, y, middle - 3, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.SOUTH, Half.TOP));
        put(x, y, middle + 3, stair(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.NORTH, Half.TOP));
    }

    // Takes out whatever the breaks left hanging in the air.
    void dropLoose() {
        var held = new HashSet<BlockPos>();
        var next = new ArrayDeque<BlockPos>();
        blocks.keySet().stream().filter(pos -> pos.getY() == 0).forEach(next::add);
        while (!next.isEmpty()) {
            BlockPos pos = next.pop();
            if (blocks.containsKey(pos) && held.add(pos)) {
                for (Direction side : Direction.values()) {
                    next.add(pos.relative(side));
                }
            }
        }
        blocks.keySet().retainAll(held);
    }

    void rubble(int x, int z, double radius, int height) {
        int reach = (int) Math.ceil(radius);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double rise = height * (1 - Math.hypot(dx, dz) / radius) + noise(x + dx, 3, z + dz) * 1.2;
                for (int y = 1; y <= Math.ceil(rise) && Math.hypot(dx, dz) <= radius; y++) {
                    var pos = new BlockPos(x + dx, y, z + dz);
                    if (within(pos) && !blocks.containsKey(pos)) {
                        boolean half = y > rise - 0.5;
                        double pick = noise(pos.getX(), y + 7, pos.getZ());
                        put(pos.getX(), y, pos.getZ(), half
                                ? (pick < 0.5 ? Blocks.COBBLED_DEEPSLATE_SLAB : Blocks.DEEPSLATE_BRICK_SLAB).defaultBlockState()
                                : pick < 0.6 ? RUBBLE : pick < 0.85 ? BRICK : TRIM);
                    }
                }
            }
        }
    }

    static BlockState stair(Block block, Direction facing, Half half) {
        return block.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half);
    }

    void put(int x, int y, int z, BlockState state) {
        blocks.put(new BlockPos(x, y, z), state);
    }

    void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            blocks.put(pos.immutable(), state);
        }
    }

    /** From 0 to 1, the same every time for a position. */
    static double noise(int x, int y, int z) {
        long mixed = (x * 73428767L ^ y * 912931L ^ z * 42317861L) * 0x9E3779B97F4A7C15L;
        mixed = (mixed ^ mixed >>> 31) * 0xBF58476D1CE4E5B9L;
        return (mixed >>> 40) / (double) (1 << 24);
    }

    /** Adds vines and the corners of the stairs. */
    void dress() {
        var bare = new LinkedHashMap<>(blocks);
        bare.forEach((pos, state) -> {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos out = pos.relative(side);
                if (pos.getY() > 4 && state.is(BRICK.getBlock()) && !bare.containsKey(out) && within(out)
                        && noise(out.getX(), 9, out.getZ()) < 0.16) {
                    int length = 1 + (int) (noise(out.getX(), 11, out.getZ()) * 4);
                    for (int down = 0; down < length && !bare.containsKey(out.below(down)) && out.getY() - down > 3; down++) {
                        blocks.put(out.below(down), Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(side.getOpposite()), true));
                    }
                }
            }
        });
        dressStairs();
    }

    // A piece is placed with its shapes as saved, so the stairs must have their corners here.
    private void dressStairs() {
        var level = (LevelAccessor) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {LevelAccessor.class}, (proxy, method, args) -> {
            if (method.getName().equals("getBlockState")) {
                return blocks.getOrDefault((BlockPos) args[0], AIR);
            }
            throw new UnsupportedOperationException(method.toString());
        });
        blocks.replaceAll((pos, state) -> {
            BlockState shaped = state;
            if (state.getBlock() instanceof StairBlock) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    shaped = shaped.updateShape(side, level.getBlockState(pos.relative(side)), level, pos, pos.relative(side));
                }
            }
            return shaped;
        });
    }

    TemplateLayout layout() {
        return slice(0, size.getX());
    }

    private TemplateLayout slice(int start, int end) {
        var layout = new TemplateLayout();
        blocks.forEach((pos, state) -> {
            if (!within(pos)) {
                throw new IllegalStateException(state + " outside the piece at " + pos);
            }
            if (pos.getX() >= start && pos.getX() < end) {
                layout.block(pos.getX() - start, pos.getY(), pos.getZ(), BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), properties(state));
            }
        });
        return layout;
    }

    private boolean within(BlockPos pos) {
        return pos.getX() >= 0 && pos.getY() >= 0 && pos.getZ() >= 0 && pos.getX() < size.getX() && pos.getY() < size.getY() && pos.getZ() < size.getZ();
    }

    private static Map<String, String> properties(BlockState state) {
        var saved = new TreeMap<String, String>();
        for (Property<?> property : state.getProperties()) {
            saved.put(property.getName(), name(state, property));
        }
        return saved;
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
