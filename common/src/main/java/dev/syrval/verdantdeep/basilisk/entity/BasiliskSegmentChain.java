package dev.syrval.verdantdeep.basilisk.entity;

/**
 * Pure-math follow chain for the body. No Minecraft imports on purpose: it is identical on server and
 * client, it survives version ports untouched, and it can be unit-tested without booting the game.
 *
 * Adapted from the idea (not the code) of Naga.moveSegments: each segment is pulled to a fixed distance
 * behind its leader, then nudged toward "straight behind the leader's heading", with the front segments
 * straightening more than the tail. Differences from the naga:
 *  - segments hug the ground via a sampler instead of only escaping walls (jungle slopes, ledges);
 *  - the first NECK_SEGMENTS take the attack pose (BasiliskPose): a column standing from the ground up to the raised head.
 *
 * Convention: yaw/pitch are Minecraft's (yaw 0 faces +Z; positive pitch = nose down).
 */
public final class BasiliskSegmentChain {
    public static final double SPACING = 0.95D;
    /**
     * Distance from the head to the first segment (x scale), shorter than SPACING: the head's back sits 3/16 behind its origin
     * and a segment is 14/16 long, so at SPACING a gap opened between head and body.
     */
    public static final double NECK_LINK = 0.62D;
    /** Width the last segment keeps, as a share of the first's; the body narrows evenly in between. */
    public static final double TAIL_TAPER = 0.45D;
    public static final int NECK_SEGMENTS = BasiliskPose.NECK_SEGMENTS;
    /** Sleeping coil: Archimedean spiral r = COIL_START_RADIUS + COIL_RADIUS_PER_RAD * theta around the head. */
    public static final double COIL_START_RADIUS = 0.9D;
    public static final double COIL_RADIUS_PER_RAD = 0.17D; // 1.07 blocks between turns
    /** Ticks to blend into / out of the coil. */
    public static final int COIL_BLEND_TICKS = 10;

    /** Returns the standing height of the ground under (x, y, z), or NaN if none is close. */
    public interface GroundSampler {
        double groundY(double x, double y, double z);

        /** True if the point is inside something solid (lets a sagging segment hug a wall instead of entering it). */
        default boolean solidAt(double x, double y, double z) {
            return false;
        }
    }

    /** Per-tick drop (x scale) of a segment with nothing under it; the fixed spacing turns it into a droop. */
    public static final double SAG_PER_TICK = 0.35D;
    /** Fraction of the way a segment's yaw/pitch moves toward its new value each tick (stops cubes tumbling). */
    private static final float ROTATION_SMOOTHING = 0.5F;

    /** Active segment count (arrays are allocated for the maximum). Changed only by {@link #configure}. */
    public int count;
    /** Body scale of this individual: multiplies spacing, neck heights and coil size. */
    public double scale = 1.0D;
    public final double[] x, y, z, px, py, pz;
    public final float[] yaw, pitch, pyaw, ppitch;
    /** 0 = follow chain, 1 = fully coiled. */
    public float coil, pcoil;

    public BasiliskSegmentChain(int maxCount) {
        this.count = maxCount;
        x = new double[maxCount]; y = new double[maxCount]; z = new double[maxCount];
        px = new double[maxCount]; py = new double[maxCount]; pz = new double[maxCount];
        yaw = new float[maxCount]; pitch = new float[maxCount];
        pyaw = new float[maxCount]; ppitch = new float[maxCount];
    }

    /** Set the body scale and active segment count; the caller must {@link #reset} afterwards. */
    public void configure(double scale, int count) {
        this.scale = scale;
        this.count = Math.min(count, x.length);
    }

    public double spacing() {
        return SPACING * scale;
    }

    /** Distance from segment {@code index}'s leader (the head for the first) to the segment. */
    public double link(int index) {
        return (index == 0 ? NECK_LINK : SPACING) * scale;
    }

    /**
     * How thick segment {@code index} of {@code count} is, as a share of the first. Shared by the renderer and the hitboxes so
     * both narrow alike; the raised-head hitbox (index -1) is full size.
     */
    public static float taper(int index, int count) {
        return index <= 0 ? 1.0F : (float) (1.0D - (1.0D - TAIL_TAPER) * index / count);
    }

    /** Lay the body out straight behind the head. Call once before the first update. */
    public void reset(double hx, double hy, double hz, float headYaw) {
        double rad = Math.toRadians(headYaw);
        double bx = Math.sin(rad), bz = -Math.cos(rad); // unit vector pointing behind the head
        double behind = 0.0D;
        for (int i = 0; i < count; i++) {
            behind += link(i);
            x[i] = hx + bx * behind;
            y[i] = hy;
            z[i] = hz + bz * behind;
            yaw[i] = headYaw;
            pitch[i] = 0.0F;
            px[i] = x[i]; py[i] = y[i]; pz[i] = z[i];
            pyaw[i] = yaw[i]; ppitch[i] = pitch[i];
        }
    }

    /** Like {@link #reset} but already lying in the sleeping coil, so a sleeper never has a tail outside its chunk. */
    public void resetCoiled(double hx, double hy, double hz, float headYaw) {
        reset(hx, hy, hz, headYaw);
        double[][] layout = coilLayout(count, headYaw, scale);
        for (int i = 0; i < count; i++) {
            x[i] = hx + layout[i][0];
            z[i] = hz + layout[i][1];
            px[i] = x[i]; pz[i] = z[i];
        }
        coil = 1.0F;
        pcoil = 1.0F;
    }

    /** Follow the head with no attack pose. */
    public void update(double hx, double hy, double hz, float headYaw, GroundSampler ground) {
        update(hx, hy, hz, headYaw, 0.0F, 0.0F, false, ground);
    }

    /**
     * @param rear 0..1 raw rear progress, eased internally (BasiliskPose)
     * @param curl 0..1 raw draw-back progress, eased internally
     * @param coiled whether the body should lie in the sleeping coil (blended in over COIL_BLEND_TICKS)
     */
    public void update(double hx, double hy, double hz, float headYaw, float rear, float curl, boolean coiled, GroundSampler ground) {
        for (int i = 0; i < count; i++) {
            px[i] = x[i]; py[i] = y[i]; pz[i] = z[i];
            pyaw[i] = yaw[i]; ppitch[i] = pitch[i];
        }

        double rad = Math.toRadians(headYaw);
        double bx = Math.sin(rad), bz = -Math.cos(rad); // unit vector pointing behind the head
        double rearE = BasiliskPose.ease(rear), curlE = BasiliskPose.ease(curl);
        double pose = Math.max(rearE, curlE);           // how far the neck takes the pose instead of following
        double headBack = BasiliskPose.pull(curlE) * scale;

        for (int i = 0; i < count; i++) {
            double lx, ly, lz;
            float leadYaw;
            if (i == 0) {
                // The neck hangs from the head where it is drawn, so as a pose releases the head still leads.
                lx = hx + bx * headBack; ly = hy + BasiliskPose.raise(rearE) * scale; lz = hz + bz * headBack; leadYaw = headYaw;
            } else {
                lx = x[i - 1]; ly = y[i - 1]; lz = z[i - 1]; leadYaw = yaw[i - 1];
            }

            double dx = x[i] - lx, dy = y[i] - ly, dz = z[i] - lz;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1.0E-6D) { dx = bx; dy = 0.0D; dz = bz; len = 1.0D; }
            dx /= len; dy /= len; dz /= len;

            // Naga's straighten force: front segments straighten more than the tail.
            double straighten = 0.05D + 0.5D / (i + 1);
            double ang = Math.toRadians(leadYaw + 180.0D);
            dx += -Math.sin(ang) * straighten;
            dz += Math.cos(ang) * straighten;
            len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= len; dy /= len; dz /= len;

            double sp = link(i);
            double nx = lx + sp * dx, ny = ly + sp * dy, nz = lz + sp * dz;

            boolean posed = i < NECK_SEGMENTS && pose > 0.0D;
            if (posed) {
                // The segment's place along the neck at the body's own spacing, so it neither bunches up nor folds back on itself.
                double along = NECK_LINK + SPACING * i;
                double back = BasiliskPose.neckBack(along, rearE, curlE) * scale;
                nx = lerp(pose, nx, hx + bx * back);
                ny = lerp(pose, ny, hy + BasiliskPose.neckUp(along, rearE) * scale);
                nz = lerp(pose, nz, hz + bz * back);
            }
            double g = ground.groundY(nx, ny, nz);
            boolean supported = false;
            if (!Double.isNaN(g)) {
                if (ny < g) { if (g - ny <= 1.5D * scale) { ny = g; supported = true; } } // never sink into the floor; deep inside a wall (climbing) do not snap to its top
                else if (!posed && ny - g < 1.5D * scale) { ny += (g - ny) * 0.4D; supported = true; } // settle onto it; a posed neck keeps its height
            }
            if (!supported && !posed) {
                // Nothing under it (past a ledge, hanging on a wall): sag, then re-apply the fixed spacing to the
                // leader so the segment swings down into a droop. A segment that would enter a wall stays put.
                double sagX = nx, sagY = ny - SAG_PER_TICK * scale, sagZ = nz;
                if (!Double.isNaN(g)) sagY = Math.max(sagY, g);
                double ddx = sagX - lx, ddy = sagY - ly, ddz = sagZ - lz;
                double dl = Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz);
                if (dl > 1.0E-6D) {
                    sagX = lx + ddx / dl * sp; sagY = ly + ddy / dl * sp; sagZ = lz + ddz / dl * sp;
                    if (!ground.solidAt(sagX, sagY, sagZ)) { nx = sagX; ny = sagY; nz = sagZ; }
                }
            }

            double mx = nx - lx, my = ny - ly, mz = nz - lz;
            x[i] = nx; y[i] = ny; z[i] = nz;
            float newYaw, newPitch;
            if (posed) {
                // A posed neck stands in the plane of the heading, so its angles are measured there: a near-upright segment
                // keeps facing the head's way, where its own small sideways lean would swing its yaw about.
                double along = mx * bx + mz * bz, side = mz * bx - mx * bz;
                newYaw = headYaw + (float) Math.toDegrees(Math.atan2(side, Math.sqrt(along * along + my * my)));
                newPitch = (float) Math.toDegrees(Math.atan2(my, along));
            } else {
                double horiz = Math.sqrt(mx * mx + mz * mz);
                newYaw = horiz > 1.0E-3D ? (float) (Math.toDegrees(Math.atan2(mz, mx)) + 90.0D) : headYaw;
                newPitch = (float) Math.toDegrees(Math.atan2(my, horiz));
            }
            yaw[i] = pyaw[i] + wrapDegrees(newYaw - pyaw[i]) * ROTATION_SMOOTHING;
            pitch[i] = ppitch[i] + (newPitch - ppitch[i]) * ROTATION_SMOOTHING;
        }

        pcoil = coil;
        double step = 1.0D / COIL_BLEND_TICKS;
        coil = (float) Math.max(0.0D, Math.min(1.0D, coil + (coiled ? step : -step)));
        if (coil > 0.0F) applyCoil(hx, hy, hz, headYaw, ground);
    }

    private void applyCoil(double hx, double hy, double hz, float headYaw, GroundSampler ground) {
        double e = coil * coil * (3.0D - 2.0D * coil);
        double[][] layout = coilLayout(count, headYaw, scale);
        double lastX = 0.0D, lastZ = 0.0D;
        for (int i = 0; i < count; i++) {
            double ox = layout[i][0], oz = layout[i][1];
            double tx = hx + ox, tz = hz + oz;
            double ty = hy;
            double g = ground.groundY(tx, hy + 0.5D, tz);
            if (!Double.isNaN(g) && Math.abs(g - hy) < 1.5D * scale) ty = g;
            x[i] = lerp(e, x[i], tx);
            y[i] = lerp(e, y[i], ty);
            z[i] = lerp(e, z[i], tz);
            float coilYaw = (float) (Math.toDegrees(Math.atan2(oz - lastZ, ox - lastX)) + 90.0D);
            yaw[i] = yaw[i] + wrapDegrees(coilYaw - yaw[i]) * (float) e;
            pitch[i] = pitch[i] * (float) (1.0D - e);
            lastX = ox; lastZ = oz;
        }
    }

    /**
     * Horizontal offsets from the head of each body segment on the sleeping spiral. Segment 0 starts straight
     * behind the head at COIL_START_RADIUS; each next segment is exactly SPACING from the previous one.
     * Depends only on yaw, so client and server agree.
     */
    public static double[][] coilLayout(int count, float headYaw) {
        return coilLayout(count, headYaw, 1.0D);
    }

    /** Same spiral scaled uniformly: start radius, turn gap and segment spacing all multiply by {@code scale}. */
    public static double[][] coilLayout(int count, float headYaw, double scale) {
        double startRadius = COIL_START_RADIUS * scale, radiusPerRad = COIL_RADIUS_PER_RAD * scale, spacing = SPACING * scale;
        double rad = Math.toRadians(headYaw);
        double theta0 = Math.atan2(-Math.cos(rad), Math.sin(rad)); // direction behind the head
        double[][] out = new double[count][2];
        double theta = 0.0D;
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                double r1 = startRadius + radiusPerRad * theta;
                double lo = 0.0D, hi = Math.PI;
                for (int k = 0; k < 40; k++) {
                    double mid = 0.5D * (lo + hi);
                    double r2 = startRadius + radiusPerRad * (theta + mid);
                    double chord2 = r1 * r1 + r2 * r2 - 2.0D * r1 * r2 * Math.cos(mid);
                    if (chord2 < spacing * spacing) lo = mid; else hi = mid;
                }
                theta += 0.5D * (lo + hi);
            }
            double r = startRadius + radiusPerRad * theta;
            out[i][0] = Math.cos(theta0 + theta) * r;
            out[i][1] = Math.sin(theta0 + theta) * r;
        }
        return out;
    }

    private static float wrapDegrees(float d) {
        d %= 360.0F;
        if (d >= 180.0F) d -= 360.0F;
        if (d < -180.0F) d += 360.0F;
        return d;
    }

    private static double lerp(double t, double a, double b) {
        return a + (b - a) * t;
    }
}
