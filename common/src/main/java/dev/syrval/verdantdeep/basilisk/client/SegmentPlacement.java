package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskSegmentChain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.util.Mth;

/**
 * Where one body block is drawn at one partial tick, relative to the basilisk's own drawn position.
 *
 * @param taper   the block's size, blocks at scale 1
 * @param stretch how many times its own length it is drawn, so that it reaches the next one
 */
record SegmentPlacement(double x, double y, double z, float yaw, float pitch, float taper, float stretch) {
    /** Length of the segment model's body, blocks at scale 1 (BasiliskSegmentModel: 14 px). */
    private static final float SEGMENT_LENGTH = 14.0F / 16.0F;
    /** Height of the segment model's body, blocks at scale 1 (BasiliskLayers: 12 px for every look). */
    private static final float SEGMENT_HEIGHT = 12.0F / 16.0F;
    /** How far each segment reaches into the next, blocks x scale: enough to hide the wedge on the outside of a bend. */
    private static final float SEGMENT_OVERLAP = 0.15F;

    static SegmentPlacement of(Basilisk entity, int i, float partialTick) {
        BasiliskSegmentChain c = entity.getChain();
        float scale = entity.getBasiliskScale();
        float taper = BasiliskSegmentChain.taper(i, c.count) * scale;
        return new SegmentPlacement(
            Mth.lerp(partialTick, c.px[i], c.x[i]) - Mth.lerp(partialTick, entity.xo, entity.getX()),
            Mth.lerp(partialTick, c.py[i], c.y[i]) - Mth.lerp(partialTick, entity.yo, entity.getY()),
            Mth.lerp(partialTick, c.pz[i], c.z[i]) - Mth.lerp(partialTick, entity.zo, entity.getZ()),
            Mth.rotLerp(partialTick, c.pyaw[i], c.yaw[i]), Mth.lerp(partialTick, c.ppitch[i], c.pitch[i]), taper, stretch(c, i, taper, scale));
    }

    /** Moves the stack from the basilisk's drawn position to this block's model space. */
    void apply(PoseStack stack) {
        // Turn each cube about its middle, so a steep one (a raised neck, a wall climb) stays over its chain point
        // instead of swinging off it; a level cube still rests on the point.
        float half = 0.5F * SEGMENT_HEIGHT * taper;
        stack.translate(x, y + half, z);
        // Chain pitch: positive = nose down; model front is -Z.
        //? if <26.1 {
        stack.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
        stack.mulPose(Axis.XP.rotationDegrees(-pitch));
        //?} else {
        /*stack.rotateDegrees(Axis.YP, 180.0F - yaw);
        stack.rotateDegrees(Axis.XP, -pitch);
        *///?}
        stack.translate(0.0F, -half, 0.0F);
        // Lengthen the cube backwards only, so its front stays where it was and it reaches into the next segment.
        stack.translate(0.0F, 0.0F, (stretch - 1.0F) * 0.5F * SEGMENT_LENGTH * taper);
        stack.scale(taper, taper, taper * stretch);
        stack.scale(-1.0F, -1.0F, 1.0F);
        stack.translate(0.0F, -1.501F, 0.0F);
    }

    /**
     * How many times its own length segment {@code i} is drawn so that it reaches past the front of the next one: tapered
     * segments are shorter than the spacing between them, which left gaps that grew toward the tail.
     */
    private static float stretch(BasiliskSegmentChain c, int i, float taper, float scale) {
        if (i + 1 >= c.count) return 1.0F;
        float length = SEGMENT_LENGTH * taper;
        float nextLength = SEGMENT_LENGTH * BasiliskSegmentChain.taper(i + 1, c.count) * scale;
        float needed = (float) c.link(i + 1) + 0.5F * (length - nextLength) + SEGMENT_OVERLAP * scale;
        return Math.max(1.0F, needed / length);
    }
}
