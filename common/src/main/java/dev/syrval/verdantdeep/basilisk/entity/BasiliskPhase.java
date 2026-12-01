package dev.syrval.verdantdeep.basilisk.entity;

/**
 * Attack state, synced to the client so the pose (BasiliskPose), textures and particles follow it.
 * Naga equivalent: NagaMovementPattern.MovementState (INTIMIDATE / CHARGE / DAZE ...).
 */
public enum BasiliskPhase {
    /** Moving or stalking; no attack in progress. */
    IDLE(0.0F, 0.0F),
    /** Lunge wind-up with headroom: head and front body rise and draw back, hood flared, and hold before the dash. */
    REAR(1.0F, 1.0F),
    /** Lunge wind-up without headroom (under canopy or a ceiling): head drawn back low over a bunched neck. */
    COIL(0.3F, 0.7F),
    /** Bite wind-up: a short, low draw of the head with the jaw open. */
    BITE(0.0F, 0.5F),
    /** The strike: the lunge's dash, or the bite's snap. The head drives forward and down. */
    STRIKE(0.0F, 0.0F),
    /** Head down after a lunge or a stagger: the punish window. */
    RECOVER(0.0F, 0.0F);

    private static final BasiliskPhase[] VALUES = values();
    private final float rearTarget;
    private final float curlTarget;

    BasiliskPhase(float rearTarget, float curlTarget) {
        this.rearTarget = rearTarget;
        this.curlTarget = curlTarget;
    }

    /** 0..1: how high the head and front body should stand in this phase. */
    public float rearTarget() {
        return rearTarget;
    }

    /** 0..1: how far the head should be drawn back in this phase. */
    public float curlTarget() {
        return curlTarget;
    }

    public boolean isTelegraph() {
        return this == REAR || this == COIL || this == BITE;
    }

    public boolean isAlert() {
        return this != IDLE;
    }

    public static BasiliskPhase byId(int id) {
        return VALUES[Math.max(0, Math.min(VALUES.length - 1, id))];
    }
}
