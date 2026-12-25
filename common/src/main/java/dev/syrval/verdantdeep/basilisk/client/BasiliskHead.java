package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.BasiliskPhase;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskPose;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * The animated parts every look's head has (BasiliskLayers): the head, a hinged jaw, and two hood plates that fold back along
 * the neck and flare outward while rearing. How they move is the same in every version of the game; what hands the model its
 * numbers is not (BasiliskModel).
 */
record BasiliskHead(ModelPart head, ModelPart jaw, ModelPart hoodLeft, ModelPart hoodRight) {
    static BasiliskHead of(ModelPart root) {
        ModelPart head = root.getChild("head");
        return new BasiliskHead(head, head.getChild("jaw"), head.getChild("hood_left"), head.getChild("hood_right"));
    }

    /** Poses the parts from the raw 0..1 animation amounts of Basilisk at one partial tick. */
    void pose(BasiliskPhase phase, float rearAnim, float curlAnim, float jawAnim, float strikeDive, float ageInTicks) {
        float rear = BasiliskPose.ease(rearAnim);
        float curl = BasiliskPose.ease(curlAnim);

        // Raised, the head is held still and level, eyeing what it will strike.
        head.yRot = 0.0F;
        head.xRot = 0.1F * rear;
        // Drawn back low (the coil, the bite): the nose dips toward the target.
        head.xRot += 0.2F * curl * (1.0F - rear);
        head.xRot += strikeDive; // the strike: nose down along the line the head comes down
        if (phase == BasiliskPhase.RECOVER) head.xRot += 0.35F; // head hangs low

        // Mouth: slightly open, gaping while hissing in the wind-up, wide on the strike. The bite opens it as it draws back.
        float hiss = rear * (0.35F + 0.15F * Mth.sin(ageInTicks * 0.6F));
        float gape = phase == BasiliskPhase.BITE ? curl * 0.9F : 0.0F;
        jaw.xRot = 0.06F + Math.max(hiss, gape) + jawAnim * 0.8F;

        // Hood: folded flat at rest, flared up to ~63 degrees in a lunge's wind-up, raised or coiled; the bite keeps it down.
        float flare = phase == BasiliskPhase.BITE ? rear : Math.max(rear, curl * 0.8F);
        hoodLeft.yRot = flare * 1.1F;
        hoodRight.yRot = -flare * 1.1F;
    }
}
