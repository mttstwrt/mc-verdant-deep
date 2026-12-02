package dev.syrval.verdantdeep.basilisk;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules;
import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules.Noise;
import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules.Sense;

import org.junit.jupiter.api.Test;

/** The noticing rules of VRD-093 at the shipped ranges: 16 blocks for sight and loud noise, 8 for walking. */
class NoticeRulesTest {
    private static final double RANGE = 16.0D;
    private static final double WALK = 8.0D;
    private static final double[] DISTANCES = {4.0D, 8.0D, 12.0D, 18.0D};

    private enum Action {
        WALK(false, true, false), SPRINT(false, true, true), JUMP(false, false, true), BREAK(false, false, true),
        SNEAK(true, true, false), SNEAK_BREAK(true, false, true);

        final boolean sneaking, moved, loud;

        Action(boolean sneaking, boolean moved, boolean loud) {
            this.sneaking = sneaking;
            this.moved = moved;
            this.loud = loud;
        }

        Noise noise() {
            return NoticeRules.noise(sneaking, moved, loud);
        }
    }

    @Test
    void sneakingIsSilentWhateverElseItDoes() {
        assertEquals(Noise.SILENT, Action.SNEAK.noise());
        assertEquals(Noise.SILENT, Action.SNEAK_BREAK.noise());
        assertEquals(Noise.WALKING, Action.WALK.noise());
        assertEquals(Noise.LOUD, Action.SPRINT.noise());
        assertEquals(Noise.LOUD, Action.JUMP.noise());
        assertEquals(Noise.LOUD, Action.BREAK.noise());
        assertEquals(Noise.SILENT, NoticeRules.noise(false, false, false));
    }

    /** Every case of the card's fixture: each action at each distance, seen or behind leaves, on the same disc or not. */
    @Test
    void everyFixtureCase() {
        for (Action action : Action.values()) {
            for (double distance : DISTANCES) {
                for (boolean seen : new boolean[] {true, false}) {
                    for (boolean sameDisc : new boolean[] {true, false}) {
                        Sense expected = expected(action, distance, seen, sameDisc);
                        Sense actual = NoticeRules.perceive(distance, sameDisc, seen, action.noise(), RANGE, RANGE, WALK);
                        assertEquals(expected, actual, action + " at " + distance + (seen ? " seen" : " hidden") + (sameDisc ? " same disc" : " other disc"));
                    }
                }
            }
        }
    }

    /** The card's rules, written out independently of NoticeRules. */
    private static Sense expected(Action action, double distance, boolean seen, boolean sameDisc) {
        boolean inRange = sameDisc || distance <= RANGE;
        if (seen && inRange) return Sense.SIGHT;
        if (action.sneaking) return Sense.NONE;
        if (action.loud && inRange) return Sense.SOUND;
        if (action.moved && distance <= WALK) return Sense.SOUND;
        return Sense.NONE;
    }

    @Test
    void outOfRangeIsNeverNoticed() {
        for (Noise noise : Noise.values()) {
            assertEquals(Sense.NONE, NoticeRules.perceive(16.5D, false, true, noise, RANGE, RANGE, WALK));
        }
    }

    @Test
    void walkingIsHeardOnlyClose() {
        assertEquals(Sense.SOUND, NoticeRules.perceive(8.0D, false, false, Noise.WALKING, RANGE, RANGE, WALK));
        assertEquals(Sense.NONE, NoticeRules.perceive(8.5D, false, false, Noise.WALKING, RANGE, RANGE, WALK));
        assertEquals(Sense.NONE, NoticeRules.perceive(12.0D, true, false, Noise.WALKING, RANGE, RANGE, WALK));
    }

    @Test
    void anywhereOnItsOwnDiscIsInRange() {
        assertEquals(Sense.SIGHT, NoticeRules.perceive(60.0D, true, true, Noise.SILENT, RANGE, RANGE, WALK));
        assertEquals(Sense.SOUND, NoticeRules.perceive(60.0D, true, false, Noise.LOUD, RANGE, RANGE, WALK));
    }

    @Test
    void itsQuarryIsSeenFartherThanAStranger() {
        assertEquals(Sense.SIGHT, NoticeRules.perceive(30.0D, false, true, Noise.SILENT, 40.0D, RANGE, WALK));
        assertEquals(Sense.NONE, NoticeRules.perceive(30.0D, false, false, Noise.LOUD, 40.0D, RANGE, WALK));
    }
}
