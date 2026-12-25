package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.Basilisk;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * Head only (the body is drawn by BasiliskRenderer from the chain). One instance per look, each baked from that look's layer
 * (BasiliskLayers); all share the animated parts (BasiliskHead).
 */
public class BasiliskModel extends HierarchicalModel<Basilisk> {
    private final ModelPart root;
    private final BasiliskHead head;

    public BasiliskModel(ModelPart root) {
        this.root = root;
        this.head = BasiliskHead.of(root);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(Basilisk e, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        float partial = ageInTicks - e.tickCount; // recover the partial tick; setupAnim does not receive it
        head.pose(e.getPhase(), e.getRearAnim(partial), e.getCurlAnim(partial), e.getJawAnim(partial), e.strikeDive(partial), ageInTicks);
    }
}
