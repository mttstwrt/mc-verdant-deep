package dev.syrval.verdantdeep.basilisk.client;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;

/** One body block of a look (BasiliskLayers). Drawn repeatedly, tapered, by BasiliskRenderer. */
public class BasiliskSegmentModel extends HierarchicalModel<Entity> {
    private final ModelPart root;

    public BasiliskSegmentModel(ModelPart root) {
        this.root = root;
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(Entity e, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        // static
    }
}
