package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.InclusiveRange;

/**
 * The large shapes in a cone's wall between its floor and its entrance (see {@link WallShapes}): alcoves set back into the
 * rock, shelves to stand on, ribs that run down the wall and overhangs that lean out over the hole. Like {@link WallNoise} they
 * move the wall along the line out from the axis. A hole draws each shape from its own hash and makes it only where the discs,
 * roots, falls and buildings leave room and the terrain's caves have left the wall whole.
 *
 * @param clearance blocks kept between a shape and any disc, dome, root, fall or building, and between the rock of one shape and
 *                  what another opens above or below it
 */
public record WallShapeSettings(Shape alcoves, Shape shelves, Shape ribs, Shape overhangs, int clearance) {

    /**
     * One kind of shape. Each measure is drawn evenly from its range, and the shape's outline wavers a little from it.
     *
     * @param count  the most a hole has, spread evenly round it; a stretch of wall without room for one goes without
     * @param across blocks round the wall from side to side
     * @param height blocks up the wall: an alcove's opening, a shelf's rock under its top, a rib from end to end and an overhang
     *               from its lip up to where it meets the wall again
     * @param depth  blocks the wall is moved at the shape's middle: back into the rock for an alcove, out into the hole for the rest
     */
    public record Shape(int count, InclusiveRange<Integer> across, InclusiveRange<Integer> height, InclusiveRange<Integer> depth) {
        static final Codec<Shape> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 64).fieldOf("count").forGetter(Shape::count),
                InclusiveRange.codec(Codec.intRange(4, 128)).fieldOf("across").forGetter(Shape::across),
                InclusiveRange.codec(Codec.intRange(4, 96)).fieldOf("height").forGetter(Shape::height),
                InclusiveRange.codec(Codec.intRange(1, 32)).fieldOf("depth").forGetter(Shape::depth)
        ).apply(i, Shape::new));
    }

    public static final Codec<WallShapeSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Shape.CODEC.fieldOf("alcoves").forGetter(WallShapeSettings::alcoves),
            Shape.CODEC.fieldOf("shelves").forGetter(WallShapeSettings::shelves),
            Shape.CODEC.fieldOf("ribs").forGetter(WallShapeSettings::ribs),
            Shape.CODEC.fieldOf("overhangs").forGetter(WallShapeSettings::overhangs),
            // Under a shape's lining of rock (see WallShapes), two shapes could fill one another in.
            Codec.intRange(WallShapes.LINING + 1, 16).fieldOf("clearance").forGetter(WallShapeSettings::clearance)
    ).apply(i, WallShapeSettings::new));

    Shape of(WallShape.Kind kind) {
        return switch (kind) {
            case ALCOVE -> alcoves;
            case SHELF -> shelves;
            case RIB -> ribs;
            case OVERHANG -> overhangs;
        };
    }

    /** The furthest any shape brings the wall in towards the axis, in blocks. */
    double furthestIn() {
        int deepest = Math.max(shelves.depth().maxInclusive(), Math.max(ribs.depth().maxInclusive(), overhangs.depth().maxInclusive()));
        return deepest * WallShape.MOST_WAVER;
    }

    /** The furthest any shape sets the wall back into the rock, in blocks. */
    double furthestOut() {
        return alcoves.depth().maxInclusive() * WallShape.MOST_WAVER + WallShape.MOST_SETBACK;
    }
}
