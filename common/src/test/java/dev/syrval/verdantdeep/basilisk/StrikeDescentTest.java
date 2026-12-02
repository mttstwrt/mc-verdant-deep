package dev.syrval.verdantdeep.basilisk;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.syrval.verdantdeep.basilisk.entity.BasiliskPose;

import org.junit.jupiter.api.Test;

/** The strike brings the head down by shrinking the eased pose evenly, which needs unease to undo ease exactly. */
class StrikeDescentTest {
    @Test
    void uneaseUndoesEase() {
        for (int i = 0; i <= 100; i++) {
            float x = i / 100.0F;
            assertEquals(x, BasiliskPose.unease(BasiliskPose.ease(x)), 1.0E-4F, "at " + x);
            assertEquals(x, BasiliskPose.ease(BasiliskPose.unease(x)), 1.0E-4F, "at " + x);
        }
    }

    @Test
    void headHeightFallsEvenly() {
        float start = BasiliskPose.ease(1.0F);
        int ticks = 7;
        for (int k = 0; k <= ticks; k++) {
            float left = 1.0F - k / (float) ticks;
            double raise = BasiliskPose.raise(BasiliskPose.ease(BasiliskPose.unease(start * left)));
            assertEquals(BasiliskPose.HEAD_RAISE * left, raise, 1.0E-4D, "after " + k + " ticks");
        }
    }
}
