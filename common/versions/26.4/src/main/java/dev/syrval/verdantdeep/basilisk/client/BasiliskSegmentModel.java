package dev.syrval.verdantdeep.basilisk.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** One body block of a look (BasiliskLayers), which does not move by itself. Drawn repeatedly, tapered, by BasiliskRenderer. */
public class BasiliskSegmentModel extends Model.Simple {
    public BasiliskSegmentModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
    }
}
