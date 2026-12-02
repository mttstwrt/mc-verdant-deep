package dev.syrval.verdantdeep.basilisk.entity;

/**
 * Where the head and the front of the body sit in an attack pose, as offsets from the basilisk's origin in blocks at size 1.
 * No Minecraft imports: the renderer, the head's hitbox and the body chain all read these, so the drawn head, its hitbox and
 * the neck under it always agree, at every size.
 *
 * <p>Two eased amounts (0..1) set the pose, both following the attack phase ({@link BasiliskPhase}):
 * <ul>
 *   <li>rear: how high the head and front body stand. Full in the raised lunge wind-up, low in the coil under a ceiling.
 *   <li>curl: how far the head is drawn back over the body. Released fast when the strike drives forward.
 * </ul>
 * Raised, the neck stands up from the origin and bows back, with the head on top: a cobra about to strike. Low, the neck lies
 * bunched in a sideways S instead.
 */
public final class BasiliskPose {
    /** How high the head is carried when fully reared. */
    public static final double HEAD_RAISE = 1.55D;
    /** How far back the head is drawn at full curl. */
    public static final double HEAD_PULL = 0.5D;
    /** How far the middle of a raised neck bows back beyond the line from its base to the head. */
    public static final double NECK_BOW = 0.35D;
    /** How far a low, drawn-back neck swings sideways in its S. */
    public static final double NECK_SIDE = 0.45D;

    // Per neck segment, from the one behind the head down to the base: share of the head's height, share of its pull,
    // share of the bow and of the sideways swing.
    private static final double[] UP = {0.78D, 0.50D, 0.22D};
    private static final double[] PULL = {1.0D, 0.6D, 0.2D};
    private static final double[] BOW = {0.6D, 1.0D, 0.5D};
    private static final double[] SIDE = {0.7D, -1.0D, 0.6D};

    /** Neck segments that take part in the pose; the next one lies on the ground behind the origin. */
    public static final int NECK_SEGMENTS = UP.length;

    private BasiliskPose() {}

    /** The smoothstep every pose amount goes through, so head, neck and hitbox move alike. */
    public static float ease(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    /** The inverse of {@link #ease}: the raw amount whose eased value is {@code e}. */
    public static float unease(float e) {
        double c = Math.min(1.0D, Math.max(0.0D, e));
        return (float) (0.5D - Math.sin(Math.asin(1.0D - 2.0D * c) / 3.0D));
    }

    /** Head height above the origin. @param rear eased */
    public static double raise(double rear) {
        return HEAD_RAISE * rear;
    }

    /** How far the head is drawn back behind the origin. @param curl eased */
    public static double pull(double curl) {
        return HEAD_PULL * curl;
    }

    /** Neck segment {@code i}'s distance behind the origin. @param rear eased @param curl eased */
    public static double neckBack(int i, double rear, double curl) {
        return pull(curl) * PULL[i] + NECK_BOW * curl * rear * BOW[i];
    }

    /** Neck segment {@code i}'s height above the origin. */
    public static double neckUp(int i, double rear) {
        return raise(rear) * UP[i];
    }

    /** Neck segment {@code i}'s offset to the head's left. Only a low pose swings sideways. */
    public static double neckSide(int i, double rear, double curl) {
        return NECK_SIDE * curl * (1.0D - rear) * SIDE[i];
    }
}
