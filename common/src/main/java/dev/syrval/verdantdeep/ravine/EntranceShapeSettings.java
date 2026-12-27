package dev.syrval.verdantdeep.ravine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.InclusiveRange;

/**
 * The shapes that break up the slope of a cone's entrance bowl (see {@link EntranceShapes}): outcrops that stand out of it,
 * slumps where a patch has slid down, and steps where it drops at once and then runs nearly level. A hole draws each shape from
 * its own hash and makes it only where the surface shelves, roots and falls leave room and the terrain has rock.
 *
 * @param clearance blocks kept between the slope a shape makes and any disc, dome, root or fall
 */
public record EntranceShapeSettings(Shape outcrops, Shape slumps, Shape steps, int clearance) {

    /**
     * One kind of shape. Each measure is drawn evenly from its range, and the shape's outline wavers a little from it.
     *
     * @param count  the most an entrance has, spread evenly round it; a stretch without room for one goes without
     * @param across blocks along the slope from side to side
     * @param along  blocks from the shape's lower end to its upper end, seen from above
     * @param height blocks an outcrop stands over the slope, a slump lies under it or a step drops
     */
    public record Shape(int count, InclusiveRange<Integer> across, InclusiveRange<Integer> along, InclusiveRange<Integer> height) {
        static final Codec<Shape> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 64).fieldOf("count").forGetter(Shape::count),
                InclusiveRange.codec(Codec.intRange(4, 64)).fieldOf("across").forGetter(Shape::across),
                InclusiveRange.codec(Codec.intRange(4, 64)).fieldOf("along").forGetter(Shape::along),
                InclusiveRange.codec(Codec.intRange(1, 16)).fieldOf("height").forGetter(Shape::height)
        ).apply(i, Shape::new));
    }

    public static final Codec<EntranceShapeSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Shape.CODEC.fieldOf("outcrops").forGetter(EntranceShapeSettings::outcrops),
            Shape.CODEC.fieldOf("slumps").forGetter(EntranceShapeSettings::slumps),
            Shape.CODEC.fieldOf("steps").forGetter(EntranceShapeSettings::steps),
            Codec.intRange(0, 16).fieldOf("clearance").forGetter(EntranceShapeSettings::clearance)
    ).apply(i, EntranceShapeSettings::new));

    Shape of(EntranceShape.Kind kind) {
        return switch (kind) {
            case OUTCROP -> outcrops;
            case SLUMP -> slumps;
            case STEP -> steps;
        };
    }
}
