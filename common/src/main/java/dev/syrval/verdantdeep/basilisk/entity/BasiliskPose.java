package dev.syrval.verdantdeep.basilisk.entity;

/**
 * Where the head and the front of the body sit in an attack pose, as offsets from the basilisk's origin in blocks at size 1.
 * No Minecraft imports: the renderer, the head's hitbox and the body chain all read these, so the drawn head, its hitbox and
 * the neck under it always agree, at every size.
 *
 * <p>Two eased amounts (0..1) set the pose, both following the attack phase ({@link BasiliskPhase}):
 * <ul>
 *   <li>rear: how high the head and front body stand. Full in the raised lunge wind-up, low in the coil under a ceiling.
 *   <li>curl: how far the head is drawn back over the body. Released as the strike drives forward.
 * </ul>
 * The neck runs down from the head as a straight column, leaning a little forward, to the ground and then on along it,
 * with the segments at the body's usual spacing: a cobra about to strike. In a low pose the column is short and the neck
 * mostly lies behind the head. It stays in the plane of the body's heading at every height, so the pose reads as one plain
 * rear-up from any side.
 */
public final class BasiliskPose {
    /** How high the head is carried when fully reared. */
    public static final double HEAD_RAISE = 1.55D;
    /** How far back the head is drawn at full curl. */
    public static final double HEAD_PULL = 0.5D;
    /** How far the neck column leans forward from upright, degrees: its foot is behind the head. */
    public static final double NECK_LEAN = 15.0D;
    private static final double LEAN_SIN = Math.sin(Math.toRadians(NECK_LEAN));
    private static final double LEAN_COS = Math.cos(Math.toRadians(NECK_LEAN));

    /** Neck segments that take the pose; the rest of the body follows the last of them. */
    public static final int NECK_SEGMENTS = 3;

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

    /**
     * Distance behind the origin of the point {@code along} blocks down the neck from the head: down the column, then along
     * the ground. @param rear eased @param curl eased
     */
    public static double neckBack(double along, double rear, double curl) {
        double column = raise(rear) / LEAN_COS;
        return pull(curl) + Math.min(along, column) * LEAN_SIN + Math.max(0.0D, along - column);
    }

    /** Height above the origin of the point {@code along} blocks down the neck from the head. @param rear eased */
    public static double neckUp(double along, double rear) {
        return Math.max(0.0D, raise(rear) - along * LEAN_COS);
    }
}
