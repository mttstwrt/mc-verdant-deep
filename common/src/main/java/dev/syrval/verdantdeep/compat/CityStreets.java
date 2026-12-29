package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.compat.CityStructure.Site;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Lays out a city's side streets and buildings round its aqueducts. Streets leave each aqueduct at right angles, level with
 * each other on its two sides. Buildings then line the aqueducts from the pool to the cavern's wall, their fronts towards the
 * water, and after that the streets. Vanilla's own way, each piece joined to one before it, leaves some sides of a city empty.
 *
 * <p>The pools hold vanilla's pieces, so a building's front and floor are where its {@code connect_structure} jigsaw is, and a
 * street runs along the first axis of its template.
 */
final class CityStreets {
    private static final String FRONT = "minecraft:connect_structure";
    private static final long SALT = 0x5EED5L;

    // Along an aqueduct, from the pool's middle. The two that cross alternate, so their streets do not meet end to end.
    private static final int[][] STREETS = {{42, 96}, {68, 114}};
    private static final int STREET_JITTER = 4;
    private static final int LONGEST_STREET = 3;
    private static final int STREET_START = Aqueduct.HALF_WIDTH + 1;

    /** Leaves three blocks to walk on between the piers' feet and the fronts. */
    private static final int ROW = 7;
    private static final int FIRST_BUILDING = RavineCityStructure.POOL_RADIUS + 4;
    private static final int LAST_BUILDING = 134;
    private static final int WIDEST_GAP = 4;
    // Clear cavern kept between a piece and the wall.
    private static final int WALL_MARGIN = 1;
    private static final int STEM_STEP = 2;

    private final Site site;
    private final StructureTemplateManager templates;
    private final RandomSource random;
    private final List<BoundingBox> taken = new ArrayList<>();
    private final List<PoolElementStructurePiece> pieces = new ArrayList<>();
    private final Map<StructurePoolElement, Map<Direction, List<Stand>>> stands = new IdentityHashMap<>();

    /** One way to turn a template so that its front faces a given side: its box from its corner, and how deep its floor lies. */
    private record Stand(StructurePoolElement element, Rotation turn, BoundingBox box, int floor) {}

    /** A line that pieces stand along: from {@code start} in the direction {@code along}, reaching away from it {@code into} the plots. */
    private record Row(BlockPos start, Direction along, Direction into, int length) {}

    private CityStreets(Site site, StructureTemplateManager templates) {
        this.site = site;
        this.templates = templates;
        this.random = RandomSource.create(site.hole().hash() ^ SALT);
    }

    /** The same pieces in the same order for every start of a city. */
    static List<PoolElementStructurePiece> of(Site site, StructureTemplateManager templates, StructureTemplatePool streets, StructureTemplatePool buildings) {
        var city = new CityStreets(site, templates);
        city.layOut(streets, buildings);
        return city.pieces;
    }

    private void layOut(StructureTemplatePool streets, StructureTemplatePool buildings) {
        var fronts = new ArrayList<Row>();
        var sides = new ArrayList<Row>();
        int first = random.nextInt(2);
        Map<Direction, Aqueduct> lines = Aqueduct.of(site);
        for (Direction out : Direction.Plane.HORIZONTAL) {
            // At the paving's next layer, which is where people walk.
            BlockPos origin = lines.get(out).origin().above();
            int[] distances = STREETS[out.getAxis() == Direction.Axis.X ? first : 1 - first].clone();
            for (int i = 0; i < distances.length; i++) {
                distances[i] += random.nextIntBetweenInclusive(-STREET_JITTER, STREET_JITTER);
            }
            for (Direction side : List.of(out.getClockWise(), out.getCounterClockWise())) {
                fronts.add(new Row(origin.relative(out, FIRST_BUILDING).relative(side, ROW), out, side, LAST_BUILDING - FIRST_BUILDING));
                for (int distance : distances) {
                    sides.addAll(street(streets, origin.relative(out, distance).relative(side, STREET_START), out, side));
                }
            }
        }
        fronts.forEach(row -> build(buildings, row));
        sides.forEach(row -> build(buildings, row));
    }

    /** Builds a street from its end at an aqueduct and returns the rows along its two sides. */
    private List<Row> street(StructureTemplatePool pool, BlockPos start, Direction out, Direction side) {
        int pieces = 2 + random.nextInt(LONGEST_STREET - 1);
        int length = 0;
        int half = 0;
        for (int i = 0; i < pieces; i++) {
            StructurePoolElement element = pool.getRandomTemplate(random);
            boolean along = side.getAxis() == Direction.Axis.X;
            Rotation turn = random.nextBoolean() ? (along ? Rotation.NONE : Rotation.CLOCKWISE_90) : (along ? Rotation.CLOCKWISE_180 : Rotation.COUNTERCLOCKWISE_90);
            BoundingBox box = element.getBoundingBox(templates, BlockPos.ZERO, turn);
            int width = along ? box.getZSpan() : box.getXSpan();
            var stand = new Stand(element, turn, box, 0);
            if (!place(stand, start.relative(side, length).relative(out, -(width / 2)), side, out)) {
                break;
            }
            length += along ? box.getXSpan() : box.getZSpan();
            half = Math.max(half, width / 2);
        }
        return length == 0 ? List.of() : List.of(
                new Row(start.relative(out, half + 1), side, out, length),
                new Row(start.relative(out, -half - 1), side, out.getOpposite(), length));
    }

    private void build(StructureTemplatePool pool, Row row) {
        StructurePoolElement last = null;
        int at = 0;
        while (at < row.length()) {
            StructurePoolElement built = null;
            for (StructurePoolElement element : pool.getShuffledTemplates(random)) {
                if (element != last && stand(element, row, at)) {
                    built = element;
                    break;
                }
            }
            if (built == null) {
                at++;
            } else {
                BoundingBox box = pieces.getLast().getBoundingBox();
                at += (row.along().getAxis() == Direction.Axis.X ? box.getXSpan() : box.getZSpan()) + 1 + random.nextInt(WIDEST_GAP);
                last = built;
            }
        }
    }

    private boolean stand(StructurePoolElement element, Row row, int at) {
        for (Stand stand : standsFacing(element, row.into().getOpposite())) {
            if (place(stand, row.start().relative(row.along(), at), row.along(), row.into())) {
                return true;
            }
        }
        return false;
    }

    private List<Stand> standsFacing(StructurePoolElement element, Direction front) {
        return stands.computeIfAbsent(element, this::stands).getOrDefault(front, List.of());
    }

    private Map<Direction, List<Stand>> stands(StructurePoolElement element) {
        var found = new EnumMap<Direction, List<Stand>>(Direction.class);
        for (Rotation turn : Rotation.values()) {
            for (var jigsaw : element.getShuffledJigsawBlocks(templates, BlockPos.ZERO, turn, random)) {
                if (jigsaw.nbt() != null && jigsaw.nbt().getString("name").equals(FRONT)) {
                    found.computeIfAbsent(JigsawBlock.getFrontFacing(jigsaw.state()), side -> new ArrayList<>())
                            .add(new Stand(element, turn, element.getBoundingBox(templates, BlockPos.ZERO, turn), jigsaw.pos().getY()));
                }
            }
        }
        return found;
    }

    /** Puts a template where its box starts at {@code start} and runs {@code along} and {@code into}, if there is room. */
    private boolean place(Stand stand, BlockPos start, Direction along, Direction into) {
        BoundingBox box = stand.box();
        int x = along == Direction.WEST || into == Direction.WEST ? start.getX() - box.maxX() : start.getX() - box.minX();
        int z = along == Direction.NORTH || into == Direction.NORTH ? start.getZ() - box.maxZ() : start.getZ() - box.minZ();
        BlockPos corner = new BlockPos(x, start.getY() - stand.floor(), z);
        BoundingBox placed = box.moved(corner.getX(), corner.getY(), corner.getZ());
        if (taken.stream().anyMatch(placed::intersects) || !isInCavern(placed) || isOnStem(placed)) {
            return false;
        }
        taken.add(placed);
        pieces.add(new PoolElementStructurePiece(templates, stand.element(), corner, stand.floor(), stand.turn(), placed, LiquidSettings.IGNORE_WATERLOGGING));
        return true;
    }

    // The wall leans in, so the corners are the first to meet it.
    private boolean isInCavern(BoundingBox box) {
        for (int x : new int[] {box.minX() - WALL_MARGIN, box.maxX() + WALL_MARGIN}) {
            for (int z : new int[] {box.minZ() - WALL_MARGIN, box.maxZ() + WALL_MARGIN}) {
                if (!site.ground().isOpen(x, site.paving().getY() + 1, z) || !site.ground().isOpen(x, box.maxY() + WALL_MARGIN, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isOnStem(BoundingBox box) {
        for (int x = box.minX(); x <= box.maxX(); x += STEM_STEP) {
            for (int z = box.minZ(); z <= box.maxZ(); z += STEM_STEP) {
                if (site.ground().isStem(x, site.paving().getY() + 2, z)) {
                    return true;
                }
            }
        }
        return false;
    }
}
