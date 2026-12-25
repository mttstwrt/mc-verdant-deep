package dev.syrval.verdantdeep.basilisk.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * Head only (the body is drawn by BasiliskRenderer from the chain). One instance per look, each baked from that look's layer
 * (BasiliskLayers); all share the animated parts (BasiliskHead).
 */
public class BasiliskModel extends EntityModel<BasiliskRenderState> {
    private final BasiliskHead head;

    public BasiliskModel(ModelPart root) {
        super(root);
        this.head = BasiliskHead.of(root);
    }

    @Override
    public void setupAnim(BasiliskRenderState state) {
        super.setupAnim(state);
        head.pose(state.phase, state.rear, state.curl, state.jaw, state.strikeDive, state.ageInTicks);
    }
}
