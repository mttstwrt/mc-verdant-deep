package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskPhase;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskPose;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Head only (the body is drawn by BasiliskRenderer from the chain). Model space is vanilla's: y grows downward,
 * feet at y = 24, the front faces -Z. Parts: a wedge head, a hinged jaw, and two hood plates that fold
 * back along the neck and flare outward while rearing.
 *
 * VERSION-SENSITIVE: HierarchicalModel / setupAnim signature changed in 1.21.2+ (render states).
 */
public class BasiliskModel extends HierarchicalModel<Basilisk> {
    private final ModelPart root;
    private final ModelPart head;
    private final ModelPart jaw;
    private final ModelPart hoodLeft;
    private final ModelPart hoodRight;

    public BasiliskModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        this.jaw = head.getChild("jaw");
        this.hoodLeft = head.getChild("hood_left");
        this.hoodRight = head.getChild("hood_right");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Pivot at the neck joint so nodding rotates about the base of the head.
        PartDefinition head = root.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 0).addBox(-5.0F, -6.0F, -12.0F, 10.0F, 8.0F, 12.0F),
            PartPose.offset(0.0F, 16.0F, 3.0F));

        head.addOrReplaceChild("jaw",
            CubeListBuilder.create().texOffs(0, 20).addBox(-4.0F, 0.0F, -8.0F, 8.0F, 2.0F, 10.0F),
            PartPose.offset(0.0F, 2.0F, -4.0F));

        head.addOrReplaceChild("hood_left",
            CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -6.0F, 0.0F, 1.0F, 12.0F, 9.0F),
            PartPose.offset(5.0F, -2.0F, -6.0F));
        head.addOrReplaceChild("hood_right",
            CubeListBuilder.create().texOffs(32, 0).mirror().addBox(-0.5F, -6.0F, 0.0F, 1.0F, 12.0F, 9.0F),
            PartPose.offset(-5.0F, -2.0F, -6.0F));

        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(Basilisk e, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        float partial = ageInTicks - e.tickCount; // recover the partial tick; setupAnim does not receive it
        float rear = BasiliskPose.ease(e.getRearAnim(partial));
        float curl = BasiliskPose.ease(e.getCurlAnim(partial));
        float jawOpen = e.getJawAnim(partial);
        BasiliskPhase phase = e.getPhase();

        // Sway like a charmed cobra: side to side and a slow nod, stronger the higher it is. Still while it strikes.
        float sway = phase == BasiliskPhase.STRIKE ? 0.0F : rear;
        head.yRot = Mth.sin(ageInTicks * 0.13F) * 0.25F * sway;
        head.xRot = 0.1F * rear + Mth.sin(ageInTicks * 0.09F) * 0.06F * sway; // level, eyeing what it will strike
        // Drawn back low (the coil, the bite): the nose dips toward the target.
        head.xRot += 0.2F * curl * (1.0F - rear);
        head.xRot += e.strikeDive(partial); // the strike: nose down along the line the head comes down
        if (phase == BasiliskPhase.RECOVER) head.xRot += 0.35F; // head hangs low

        // Mouth: slightly open, gaping while hissing in the wind-up, wide on the strike. The bite opens it as it draws back.
        float hiss = rear * (0.35F + 0.15F * Mth.sin(ageInTicks * 0.6F));
        float gape = phase == BasiliskPhase.BITE ? curl * 0.9F : 0.0F;
        jaw.xRot = 0.06F + Math.max(hiss, gape) + jawOpen * 0.8F;

        // Hood: folded flat at rest, flared up to ~63 degrees in a lunge's wind-up, raised or coiled; the bite keeps it down.
        float flare = phase == BasiliskPhase.BITE ? rear : Math.max(rear, curl * 0.8F);
        hoodLeft.yRot = flare * 1.1F;
        hoodRight.yRot = -flare * 1.1F;
    }
}
