package dev.syrval.verdantdeep.ravine;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
//? if <26.1
import net.minecraft.nbt.Tag;

/**
 * The blocks of a structure template, read from its saved form. A template with several palettes has the same blocks in the
 * same places in each of them, so the first is read.
 *
 * @param size   how far the template reaches along each axis; zero for what is not a template
 * @param blocks what the template places, air too where it was saved
 */
public record SavedTemplate(Vec3i size, List<Block> blocks) {
    /** One block, by its id and its place in the template. */
    public record Block(String id, int x, int y, int z) {}

    //? if <26.1 {
    public static SavedTemplate of(CompoundTag template) {
        ListTag size = template.getList("size", Tag.TAG_INT);
        ListTag palette = template.contains("palettes", Tag.TAG_LIST)
                ? template.getList("palettes", Tag.TAG_LIST).getList(0)
                : template.getList("palette", Tag.TAG_COMPOUND);
        ListTag saved = template.getList("blocks", Tag.TAG_COMPOUND);
        List<Block> blocks = new ArrayList<>(saved.size());
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag block = saved.getCompound(i);
            ListTag at = block.getList("pos", Tag.TAG_INT);
            blocks.add(new Block(palette.getCompound(block.getInt("state")).getString("Name"), at.getInt(0), at.getInt(1), at.getInt(2)));
        }
        return new SavedTemplate(new Vec3i(size.getInt(0), size.getInt(1), size.getInt(2)), blocks);
    }
    //?} else {
    /*public static SavedTemplate of(CompoundTag template) {
        ListTag size = template.getListOrEmpty("size");
        ListTag palette = template.getList("palettes").map(palettes -> palettes.getListOrEmpty(0)).orElseGet(() -> template.getListOrEmpty("palette"));
        ListTag saved = template.getListOrEmpty("blocks");
        List<Block> blocks = new ArrayList<>(saved.size());
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag block = saved.getCompoundOrEmpty(i);
            ListTag at = block.getListOrEmpty("pos");
            CompoundTag state = palette.getCompoundOrEmpty(block.getIntOr("state", 0));
            // The game saves an id; a file from before that has a name, which the game itself would have upgraded.
            blocks.add(new Block(state.getString("id").orElseGet(() -> state.getStringOr("Name", "")), at.getIntOr(0, 0), at.getIntOr(1, 0), at.getIntOr(2, 0)));
        }
        return new SavedTemplate(new Vec3i(size.getIntOr(0, 0), size.getIntOr(1, 0), size.getIntOr(2, 0)), blocks);
    }
    *///?}
}
