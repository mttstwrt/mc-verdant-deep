package dev.syrval.verdantdeep.compat;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.syrval.verdantdeep.ravine.DiscSites;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import dev.syrval.verdantdeep.ravine.RuinSite;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The ruins on a level's discs, their troves, wild beehives, spider nests or the pieces of its wall ruins where {@code sites} says so: each list is a structure of this one
 * type, so that any can be found by itself. A chunk's start holds one piece for every ruin whose middle is in that chunk. Which ruins
 * those are, where they stand and which element of which pool each is, is decided with the discs themselves (see
 * {@code DiscRuinSites}); this only turns each site into that piece, turned any of four ways, with the middle of its lowest
 * layer on the site. Nothing is joined on to a piece, so a jigsaw block in it is left as its final state.
 *
 * <p>Vanilla's jigsaw placement is not used: it turns the first piece about its corner, or about a jigsaw block that the
 * vanilla templates used here do not have, and a ruin has to stay inside the round of ground found for it.
 *
 * <p>A site may name a loot table (see {@code DiscRuins.Loot}). Once the pieces of a chunk are placed, every container of
 * such a ruin that came with a loot table is given the site's instead, and a chest with it is put where the template has a
 * data marker for one. Vanilla's ocean ruins have their chests only as such markers, which the game fills in from code of
 * its own that a template pool does not run.
 */
public final class DiscRuinsStructure extends Structure {
    // What vanilla's templates call the place of a chest that the game puts in by code.
    private static final String CHEST_MARKER = "chest";

    public static final MapCodec<DiscRuinsStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            DiscSites.CODEC.optionalFieldOf("sites", DiscSites.RUINS).forGetter(structure -> structure.sites)
    ).apply(i, DiscRuinsStructure::new));
    public static final StructureType<DiscRuinsStructure> TYPE = () -> CODEC;

    // Where water leaves a block: sideways and down, never up.
    private static final Direction[] OUT = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN};

    private final DiscSites sites;

    private DiscRuinsStructure(StructureSettings settings, DiscSites sites) {
        super(settings);
        this.sites = sites;
    }

    @Override
    public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        var footprint = ((RavineFootprintHolder) (Object) context.randomState()).verdantDeep$footprint();
        ChunkPos chunk = context.chunkPos();
        List<RuinSite> found = footprint.sitesIn(sites, chunk.getMinBlockX(), chunk.getMinBlockZ());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Registry<StructureTemplatePool> pools = context.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        List<StructurePiece> pieces = found.stream()
                .flatMap(site -> pieceAt(site, pools, context.structureTemplateManager()).stream())
                .toList();
        if (pieces.isEmpty()) {
            return Optional.empty();
        }
        // The start's own position only decides which biome the structure's biome list is asked about.
        RuinSite first = found.getFirst();
        return Optional.of(new GenerationStub(new BlockPos(first.x(), first.y(), first.z()), builder -> pieces.forEach(builder::addPiece)));
    }

    // A site names an element the level's pool was found to have when the level loaded (see DiscRuinPieces), so both are there.
    private static Optional<StructurePiece> pieceAt(RuinSite site, Registry<StructureTemplatePool> pools, StructureTemplateManager templates) {
        return pools.getHolder(site.pool()).flatMap(pool -> {
            List<DiscRuinPieces.Weighted> elements = DiscRuinPieces.elementsOf(pool.value());
            if (site.element() >= elements.size()) {
                return Optional.empty();
            }
            StructurePoolElement element = elements.get(site.element()).element();
            Rotation rotation = site.rotation().orElseGet(() -> Rotation.getRandom(RandomSource.create(site.seed())));
            // A template is turned about its corner, so where the turned piece lies is found first and its corner then put
            // where that brings the middle of the piece onto the site.
            BoundingBox turned = element.getBoundingBox(templates, BlockPos.ZERO, rotation);
            BlockPos middle = turned.getCenter();
            BlockPos corner = new BlockPos(site.x() - middle.getX(), site.y() - turned.minY(), site.z() - middle.getZ());
            return Optional.of(new PoolElementStructurePiece(
                    templates, element, corner, element.getGroundLevelDelta(), rotation,
                    element.getBoundingBox(templates, corner, rotation), JigsawStructure.DEFAULT_LIQUID_SETTINGS));
        });
    }

    @Override
    public void afterPlace(
            WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk,
            PiecesContainer pieces) {
        // A spider nest has its own sealed floor and loot table. It never stands in a disc pond.
        if (sites == DiscSites.SPIDER_NESTS) {
            return;
        }
        var footprint = ((RavineFootprintHolder) (Object) level.getLevel().getChunkSource().randomState()).verdantDeep$footprint();
        List<PoolElementStructurePiece> here = new ArrayList<>();
        for (StructurePiece piece : pieces.pieces()) {
            if (piece instanceof PoolElementStructurePiece ruin && ruin.getBoundingBox().intersects(box)) {
                siteOf(ruin, footprint).ifPresent(site -> site.loot().ifPresent(table -> fill(level, ruin, box, chunk, table, site.seed())));
                here.add(ruin);
            }
        }
        if (!here.isEmpty()) {
            if (sites == DiscSites.WALL_RUINS) {
                for (PoolElementStructurePiece ruin : here) {
                    // The box takes in much more than the piece built. An alcove keeps clear of all the water a hole lays.
                    Predicate<BlockPos> built = pos -> footprint.holdsWallRuinAt(ruin.getPosition(), pos.getX(), pos.getY(), pos.getZ());
                    drain(level, ruin.getBoundingBox(), box, built, LongSets.EMPTY_SET);
                    clearDripstone(level, ruin.getBoundingBox(), box, built);
                }
                return;
            }
            LongSet held = heldWater(footprint, box);
            for (PoolElementStructurePiece ruin : here) {
                drain(level, ruin.getBoundingBox(), box, pos -> true, held);
            }
        }
    }

    // Dripstone grows across alcoves, and would bar the way between the two pieces of a wall ruin.
    private static void clearDripstone(WorldGenLevel level, BoundingBox piece, BoundingBox box, Predicate<BlockPos> built) {
        for (BlockPos pos : BlockPos.betweenClosed(
                Math.max(piece.minX(), box.minX()), piece.minY() + 1, Math.max(piece.minZ(), box.minZ()),
                Math.min(piece.maxX(), box.maxX()), piece.maxY(), Math.min(piece.maxZ(), box.maxZ()))) {
            BlockState state = level.getBlockState(pos);
            if ((state.is(Blocks.POINTED_DRIPSTONE) || state.is(Blocks.DRIPSTONE_BLOCK)) && built.test(pos)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    // The still water the hole lays in and round the chunk, its discs' ponds and its falls' pools and channels.
    private static LongSet heldWater(RavineFootprint footprint, BoundingBox box) {
        LongSet held = new LongOpenHashSet();
        for (int cx = (box.minX() - 1) >> 4; cx <= (box.maxX() + 1) >> 4; cx++) {
            for (int cz = (box.minZ() - 1) >> 4; cz <= (box.maxZ() + 1) >> 4; cz++) {
                footprint.forEachDiscWater(cx << 4, cz << 4, (x, surface, z, depth, fluid) -> {
                    for (int below = 0; below < depth; below++) {
                        held.add(BlockPos.asLong(x, surface - below, z));
                    }
                });
                footprint.forEachFallWater(cx << 4, cz << 4, (x, level, z, depth, cut, lip) -> {
                    for (int below = 0; below < depth; below++) {
                        held.add(BlockPos.asLong(x, level - below, z));
                    }
                });
            }
        }
        return held;
    }

    /**
     * Takes the water out of each waterlogged block of a ruin but where the hole lays still water and the block holds it in. A
     * piece set down in a disc's pond or a fall's water takes the water into its stairs, slabs and chests, and vanilla passes it
     * on from each to the waterloggable blocks of the piece beside it (the jigsaw's default liquid settings), which can carry it
     * out of the pond to where it runs over the disc. So only a block in the water's own place keeps it, and then only with no
     * open side and no open space under it: a ruin still stands in its pond. What lies round the piece depends on which chunks
     * have grown first, so the water's place is taken from the plan rather than from the blocks. The chunk's edges are looked
     * at one block into its neighbours, since the part of the piece there may have been set down before or after this one.
     *
     * @param built whether a block of the piece's box may be one of the piece's own
     */
    private static void drain(WorldGenLevel level, BoundingBox piece, BoundingBox box, Predicate<BlockPos> built, LongSet held) {
        int minX = Math.max(piece.minX(), box.minX() - 1);
        int maxX = Math.min(piece.maxX(), box.maxX() + 1);
        int minZ = Math.max(piece.minZ(), box.minZ() - 1);
        int maxZ = Math.min(piece.maxZ(), box.maxZ() + 1);
        var pos = new BlockPos.MutableBlockPos();
        var next = new BlockPos.MutableBlockPos();
        for (int y = piece.minY(); y <= piece.maxY(); y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
                            && (!held.contains(pos.asLong()) || letsWaterOut(level, pos, next)) && built.test(pos)) {
                        level.setBlock(pos, state.setValue(BlockStateProperties.WATERLOGGED, false), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    // Water leaves a block sideways and down, into air, flowing water, or anything that does not stop it, as plants do.
    private static boolean letsWaterOut(WorldGenLevel level, BlockPos pos, BlockPos.MutableBlockPos next) {
        for (Direction side : OUT) {
            next.setWithOffset(pos, side);
            if (level.isOutsideBuildHeight(next)) {
                continue;
            }
            BlockState there = level.getBlockState(next);
            FluidState fluid = there.getFluidState();
            if (there.isAir() || !fluid.isEmpty() && !fluid.isSource()
                    || fluid.isEmpty() && !(there.getBlock() instanceof LiquidBlockContainer) && !there.blocksMotion()) {
                return true;
            }
        }
        return false;
    }

    // A piece saved with its chunk comes back as vanilla's own, so its site is found again by where pieceAt put it: the
    // middle of its box on the site, and its lowest layer at the site's height.
    private Optional<RuinSite> siteOf(PoolElementStructurePiece ruin, RavineFootprint footprint) {
        BoundingBox bounds = ruin.getBoundingBox();
        BlockPos middle = bounds.getCenter();
        int minX = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(middle.getX()));
        int minZ = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(middle.getZ()));
        return footprint.sitesIn(sites, minX, minZ).stream()
                .filter(site -> site.x() == middle.getX() && site.z() == middle.getZ() && site.y() == bounds.minY())
                .findFirst();
    }

    // The part of a ruin that lies in the chunk being built, which is all of the level that may be touched now.
    private static void fill(WorldGenLevel level, PoolElementStructurePiece ruin, BoundingBox box, ChunkPos chunk, ResourceKey<LootTable> table, long seed) {
        for (BlockPos pos : level.getChunk(chunk.x, chunk.z).getBlockEntitiesPos()) {
            // One with no table was left empty on purpose by its template, and stays so.
            if (ruin.getBoundingBox().isInside(pos) && level.getBlockEntity(pos) instanceof RandomizableContainer container && container.getLootTable() != null) {
                container.setLootTable(table);
            }
        }
        if (!(ruin.getElement() instanceof SinglePoolElement element)) {
            return;
        }
        StructureTemplateManager templates = level.getLevel().getStructureManager();
        // Asked for as places in the level: turned and moved as the piece's own blocks were.
        for (StructureTemplate.StructureBlockInfo marker : element.getDataMarkers(templates, ruin.getPosition(), ruin.getRotation(), true)) {
            BlockPos pos = marker.pos();
            if (box.isInside(pos) && marker.nbt() != null && CHEST_MARKER.equals(marker.nbt().getString("metadata"))) {
                boolean inWater = level.getFluidState(pos).is(FluidTags.WATER);
                level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.WATERLOGGED, inWater), Block.UPDATE_CLIENTS);
                // Seeded by the site and the place, so that a chest holds the same whatever else its chunk holds.
                RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(seed ^ pos.asLong()), pos, table);
            }
        }
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
