package dev.syrval.verdantdeep.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.Test;

/**
 * Makes the city's broken aqueduct and ruined arcade: run with {@code WRITE_CITY_RUINS=1} to write them into the mod's resources.
 *
 * <p>Both are built from the same {@link #column} and {@link #arch}, 8 blocks apart, so that they look like one builder's work.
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
    private static final int BAY = 8;
    /** From the layer of the capitals to the keystone. */
    private static final int ARCH = 4;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState BRICK = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
    private static final BlockState TRIM = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    private static final BlockState CARVED = Blocks.CHISELED_DEEPSLATE.defaultBlockState();
    private static final BlockState RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
    private static final BlockState SILT = Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState MOSS = Blocks.MOSS_CARPET.defaultBlockState();

    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private BlockPos size;

    @Test
    void templates() throws IOException {
        Path folder = Path.of("src/main/resources/data/verdant_deep/structure/city");
        for (String name : new String[] {"aqueduct", "arcade"}) {
            Path path = folder.resolve(name + ".nbt");
            CompoundTag built = build(name);
            if ("1".equals(System.getenv("WRITE_CITY_RUINS"))) {
                Files.createDirectories(folder);
                NbtIo.writeCompressed(built, path);
            }
            assertEquals(built, NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()));
        }
    }

    static CompoundTag build(String name) {
        return name.equals("aqueduct")
                ? new CityRuinTemplates().aqueduct()
                : new CityRuinTemplates().arcade();
    }

    // Aqueduct: two tiers of arches along x with the channel on top, 9 wide with a clear row on either side.

    private static final int AQUEDUCT_LENGTH = 37;
    private static final int LOWER_CAPITAL = 7;
    private static final int DECK = LOWER_CAPITAL + ARCH + 1;
    private static final int UPPER_CAPITAL = DECK + 4;
    private static final int CHANNEL = UPPER_CAPITAL + ARCH + 1;

    private CompoundTag aqueduct() {
        size = new BlockPos(AQUEDUCT_LENGTH, CHANNEL + 4, 9);
        int middle = 4;
        for (int x = 2; x < AQUEDUCT_LENGTH; x += BAY) {
            for (int z : new int[] {middle - 2, middle + 2}) {
                column(x, 0, z, LOWER_CAPITAL);
                column(x, DECK, z, UPPER_CAPITAL);
            }
            // The columns stand against the faces of a solid pier.
            fill(x - 1, 0, middle - 1, x + 1, 0, middle + 1, TRIM);
            fill(x - 1, 1, middle - 1, x + 1, DECK - 1, middle + 1, BRICK);
            fill(x - 1, DECK + 1, middle - 1, x + 1, CHANNEL - 1, middle + 1, BRICK);
        }
        for (int x = 2 - BAY; x < AQUEDUCT_LENGTH; x += BAY) {
            for (int z = middle - 2; z <= middle + 2; z++) {
                boolean face = Math.abs(z - middle) == 2;
                arch(x, LOWER_CAPITAL, z, Direction.EAST, face);
                arch(x, UPPER_CAPITAL, z, Direction.EAST, face);
            }
        }
        for (int x = 0; x < AQUEDUCT_LENGTH; x++) {
            ledge(x, DECK, middle);
            ledge(x, CHANNEL, middle);
            for (int side : new int[] {-2, 2}) {
                fill(x, CHANNEL + 1, middle + side, x, CHANNEL + 2, middle + side, BRICK);
                if (noise(x, 4, side) > 0.3) {
                    put(x, CHANNEL + 3, middle + side, Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
                }
            }
            for (int z = middle - 1; z <= middle + 1; z++) {
                put(x, CHANNEL, z, noise(x, 1, z) < 0.35 ? SILT : TRIM);
                if (noise(x, 2, z) < 0.3) {
                    put(x, CHANNEL + 1, z, MOSS);
                }
            }
        }
        blocks.keySet().removeIf(pos -> pos.getX() < 0 || pos.getX() >= AQUEDUCT_LENGTH || pos.getY() > aqueductTop(pos));
        dropLoose();
        fallenChannel();
        rubble(23, 0, 1.8, 1);
        rubble(15, 1, 1.6, 1);
        return finish();
    }

    /** The highest layer left standing. The channel is gone between the second pier and the fourth, and the third is a stump. */
    private static int aqueductTop(BlockPos pos) {
        int x = pos.getX();
        int y = pos.getY();
        int rough = (int) (noise(x / 2, y, pos.getZ()) * 3);
        // The channel's own courses reach out furthest over the gap.
        int reach = y >= CHANNEL ? 3 - (y - CHANNEL) / 2 + (noise(x < 18 ? 0 : 1, 8, pos.getZ()) > 0.5 ? 1 : 0) : y >= UPPER_CAPITAL ? (y - UPPER_CAPITAL) / 2 : 0;
        if (x <= 11 + reach || x >= 25 - reach) {
            return CHANNEL + 3;
        }
        if (x <= 14) {
            return DECK;
        }
        if (x <= 16) {
            return DECK - rough / 2;
        }
        if (x <= 20) {
            return LOWER_CAPITAL + 1 + rough;
        }
        return x >= 23 && y >= LOWER_CAPITAL + 1 + (24 - x) * 2 ? DECK : 0;
    }

    // A length of the channel lies across the gap where it fell, broken in two, so that both faces look into its end.
    private void fallenChannel() {
        for (int z = 1; z <= 8; z++) {
            int lift = z >= 5 ? 1 : 0;
            fill(20, 1, z, 24, 1 + lift, z, BRICK);
            fill(21, 1 + lift, z, 23, 1 + lift, z, noise(0, 12, z) < 0.6 ? SILT : TRIM);
            fill(20, 2 + lift, z, 20, z == 4 || z == 8 ? 2 : 3 + lift, z, BRICK);
            fill(24, 2 + lift, z, 24, z == 1 || z == 5 ? 2 + lift : 3 + lift, z, BRICK);
            put(21 + z % 3, 2 + lift, z, MOSS);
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
        return finish();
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
    private void column(int x, int foot, int z, int capital) {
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
    private void arch(int x, int capital, int z, Direction along, boolean keystone) {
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
    private void dropLoose() {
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

    private void rubble(int x, int z, double radius, int height) {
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

    private static BlockState stair(Block block, Direction facing, Half half) {
        return block.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half);
    }

    private void put(int x, int y, int z, BlockState state) {
        blocks.put(new BlockPos(x, y, z), state);
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            blocks.put(pos.immutable(), state);
        }
    }

    /** From 0 to 1, the same every time for a position. */
    private static double noise(int x, int y, int z) {
        long mixed = (x * 73428767L ^ y * 912931L ^ z * 42317861L) * 0x9E3779B97F4A7C15L;
        mixed = (mixed ^ mixed >>> 31) * 0xBF58476D1CE4E5B9L;
        return (mixed >>> 40) / (double) (1 << 24);
    }

    /**
     * Adds vines, the corners of the stairs and the joints. The city can join a piece in the middle of its west end or of its north
     * side, just above the ground.
     */
    private CompoundTag finish() {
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
        // A piece is placed with its shapes as saved, so the stairs must have their corners here.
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
        var layout = new TemplateLayout();
        blocks.forEach((pos, state) -> {
            if (!within(pos)) {
                throw new IllegalStateException(state + " outside the piece at " + pos);
            }
            layout.block(pos.getX(), pos.getY(), pos.getZ(), BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), properties(state));
        });
        layout.jigsaw(0, 1, size.getZ() / 2, "west_up", "minecraft:connect_structure");
        layout.jigsaw(size.getX() / 2, 1, 0, "north_up", "minecraft:connect_structure");
        return layout.save(size);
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
