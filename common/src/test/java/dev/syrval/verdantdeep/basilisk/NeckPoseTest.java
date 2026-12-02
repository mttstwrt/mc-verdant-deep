package dev.syrval.verdantdeep.basilisk;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.syrval.verdantdeep.basilisk.entity.BasiliskPose;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskSegmentChain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Through each wind-up the neck takes the pose in one plain movement: no neck segment turns about to face backwards, and
 * the neck never rises faster than the head it carries.
 */
class NeckPoseTest {
    @ParameterizedTest
    @CsvSource({"1.0, 1.0, 1.0", "3.5, 1.0, 1.0", "1.0, 0.3, 0.7", "3.5, 0.3, 0.7", "1.0, 0.0, 0.5"})
    void neckRisesWithTheHeadWithoutTurning(double scale, float rearTarget, float curlTarget) {
        BasiliskSegmentChain c = new BasiliskSegmentChain(12);
        c.configure(scale, 12);
        c.reset(0.0D, 0.0D, 0.0D, 0.0F);
        BasiliskSegmentChain.GroundSampler flat = (x, y, z) -> 0.0D;
        float curlRise = rearTarget >= 1.0F ? 0.1F : 0.15F; // as Basilisk: rearing, the draw-back keeps pace with the rise
        float rear = 0.0F, curl = 0.0F;
        double headY = 0.0D;
        double[] neckY = new double[BasiliskPose.NECK_SEGMENTS];
        for (int t = 0; t < 15; t++) {
            rear += Math.min(rearTarget - rear, 0.1F);
            curl += Math.min(curlTarget - curl, curlRise);
            c.update(0.0D, 0.0D, 0.0D, 0.0F, rear, curl, false, flat);
            double head = BasiliskPose.raise(BasiliskPose.ease(rear)) * scale;
            for (int i = 0; i < BasiliskPose.NECK_SEGMENTS; i++) {
                assertTrue(Math.abs(c.yaw[i]) < 1.0F, "tick " + t + ": neck segment " + i + " turned to yaw " + c.yaw[i]);
                double rise = c.y[i] - neckY[i];
                assertTrue(rise <= head - headY + 0.01D * scale,
                    "tick " + t + ": neck segment " + i + " rose " + rise + " while the head rose " + (head - headY));
                neckY[i] = c.y[i];
            }
            headY = head;
        }
    }
}
