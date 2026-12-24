package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.BasiliskVariant;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * The head and body models of each look. Model space is vanilla's: y grows downward, feet at y = 24, the front faces -Z. Every
 * head has the parts BasiliskModel animates (head, jaw, hood_left, hood_right); other parts are fixed to them. Every body block
 * is 14 wide, 12 high and 14 long, as BasiliskRenderer's SEGMENT_LENGTH and SEGMENT_HEIGHT expect, with its decoration on top.
 *
 * The geometry and textures were generated together from one description per look; keep texture offsets and texture sizes in
 * step with the PNGs under textures/entity/basilisk/.
 */
final class BasiliskLayers {
    private BasiliskLayers() {}

    static LayerDefinition head(BasiliskVariant variant) {
        return switch (variant) {
            case COBRA -> cobraHead();
            case CROWNED -> crownedHead();
            case LANTERN -> lanternHead();
            case VIPER -> viperHead();
        };
    }

    static LayerDefinition segment(BasiliskVariant variant) {
        return switch (variant) {
            case COBRA -> cobraSegment();
            case CROWNED -> crownedSegment();
            case LANTERN -> lanternSegment();
            case VIPER -> viperSegment();
        };
    }

    /**
     * Verdant Cobra: a broad skull and snout, brow scales, two fangs that the closed jaw hides, a hinged jaw, and two
     * hood plates that fold back along the neck and flare outward while rearing.
     */
    static LayerDefinition cobraHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Pivot at the neck joint so nodding rotates about the base of the head.
        PartDefinition head = root.addOrReplaceChild("head",
            CubeListBuilder.create()
                .texOffs(28, 0).addBox(-6.0F, -5.0F, -9.0F, 12.0F, 7.0F, 9.0F)
                .texOffs(0, 27).addBox(-4.5F, -3.5F, -13.0F, 9.0F, 5.5F, 4.0F)
                .texOffs(26, 27).addBox(-6.5F, -5.5F, -10.0F, 3.0F, 1.0F, 5.0F)
                .texOffs(26, 27).mirror().addBox(3.5F, -5.5F, -10.0F, 3.0F, 1.0F, 5.0F).mirror(false)
                .texOffs(42, 27).addBox(-3.5F, 2.0F, -12.5F, 1.0F, 2.0F, 1.0F)
                .texOffs(42, 27).mirror().addBox(2.5F, 2.0F, -12.5F, 1.0F, 2.0F, 1.0F).mirror(false),
            PartPose.offset(0.0F, 16.0F, 3.0F));

        head.addOrReplaceChild("jaw",
            CubeListBuilder.create()
                .texOffs(70, 0).addBox(-5.0F, 0.0F, -11.0F, 10.0F, 2.0F, 11.0F),
            PartPose.offset(0.0F, 2.0F, -2.0F));

        head.addOrReplaceChild("hood_left",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-0.5F, -7.0F, -1.0F, 1.0F, 14.0F, 13.0F),
            PartPose.offset(6.0F, -1.0F, -4.0F));

        head.addOrReplaceChild("hood_right",
            CubeListBuilder.create()
                .texOffs(0, 0).mirror().addBox(-0.5F, -7.0F, -1.0F, 1.0F, 14.0F, 13.0F).mirror(false),
            PartPose.offset(-6.0F, -1.0F, -4.0F));

        return LayerDefinition.create(mesh, 128, 64);
    }

    /** Verdant Cobra: one body block with a low rounded ridge along the back. */
    static LayerDefinition cobraSegment() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("body",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-7.0F, 12.0F, -7.0F, 14.0F, 12.0F, 14.0F),
            PartPose.ZERO);

        root.addOrReplaceChild("ridge",
            CubeListBuilder.create()
                .texOffs(0, 26).addBox(-4.0F, 11.0F, -7.0F, 8.0F, 1.0F, 14.0F),
            PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    /**
     * Crowned Basilisk: an angular skull and snout, a bone crown leaning back, two swept brow horns, long fangs whose
     * tips show below the closed jaw, a hinged jaw, and two spined frill plates (the hood) that fold back along the
     * neck and flare outward while rearing.
     */
    static LayerDefinition crownedHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Pivot at the neck joint so nodding rotates about the base of the head.
        PartDefinition head = root.addOrReplaceChild("head",
            CubeListBuilder.create()
                .texOffs(26, 0).addBox(-5.5F, -5.0F, -10.0F, 11.0F, 7.0F, 10.0F)
                .texOffs(0, 27).addBox(-4.0F, -3.0F, -14.0F, 8.0F, 5.0F, 4.0F)
                .texOffs(48, 27).addBox(-3.0F, 2.0F, -13.5F, 1.0F, 3.0F, 1.0F)
                .texOffs(48, 27).mirror().addBox(2.0F, 2.0F, -13.5F, 1.0F, 3.0F, 1.0F).mirror(false),
            PartPose.offset(0.0F, 16.0F, 3.0F));

        head.addOrReplaceChild("crown",
            CubeListBuilder.create()
                .texOffs(40, 27).addBox(-0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F)
                .texOffs(44, 27).addBox(-2.5F, -4.5F, -0.5F, 1.0F, 4.5F, 1.0F)
                .texOffs(44, 27).mirror().addBox(1.5F, -4.5F, -0.5F, 1.0F, 4.5F, 1.0F).mirror(false)
                .texOffs(52, 27).addBox(-4.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F)
                .texOffs(52, 27).mirror().addBox(3.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F).mirror(false)
                .texOffs(56, 27).addBox(-5.0F, -1.0F, -1.0F, 10.0F, 1.0F, 2.0F),
            PartPose.offsetAndRotation(0.0F, -5.0F, -3.0F, -0.45F, 0.0F, 0.0F));

        head.addOrReplaceChild("horn_left",
            CubeListBuilder.create()
                .texOffs(24, 27).addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 7.0F),
            PartPose.offsetAndRotation(4.5F, -4.5F, -8.0F, 0.35F, 0.35F, 0.0F));

        head.addOrReplaceChild("horn_right",
            CubeListBuilder.create()
                .texOffs(24, 27).mirror().addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 7.0F).mirror(false),
            PartPose.offsetAndRotation(-4.5F, -4.5F, -8.0F, 0.35F, -0.35F, 0.0F));

        head.addOrReplaceChild("jaw",
            CubeListBuilder.create()
                .texOffs(68, 0).addBox(-4.5F, 0.0F, -12.0F, 9.0F, 2.0F, 12.0F),
            PartPose.offset(0.0F, 2.0F, -2.0F));

        head.addOrReplaceChild("hood_left",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-0.5F, -8.0F, 0.0F, 1.0F, 15.0F, 12.0F),
            PartPose.offset(5.5F, -2.0F, -6.0F));

        head.addOrReplaceChild("hood_right",
            CubeListBuilder.create()
                .texOffs(0, 0).mirror().addBox(-0.5F, -8.0F, 0.0F, 1.0F, 15.0F, 12.0F).mirror(false),
            PartPose.offset(-5.5F, -2.0F, -6.0F));

        return LayerDefinition.create(mesh, 128, 64);
    }

    /** Crowned Basilisk: one body block with two dorsal spines. */
    static LayerDefinition crownedSegment() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("body",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-7.0F, 12.0F, -7.0F, 14.0F, 12.0F, 14.0F),
            PartPose.ZERO);

        root.addOrReplaceChild("spines",
            CubeListBuilder.create()
                .texOffs(56, 0).addBox(-1.0F, 7.0F, -5.0F, 2.0F, 5.0F, 2.0F)
                .texOffs(0, 26).addBox(-1.0F, 9.0F, 2.0F, 2.0F, 3.0F, 2.0F),
            PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 32);
    }

    /**
     * Lantern Basilisk: a skull and snout, small teeth that the closed jaw hides, two feelers sweeping back, a hinged
     * jaw, and two veined fin plates (the hood) that fold back along the neck and flare outward while rearing.
     */
    static LayerDefinition lanternHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Pivot at the neck joint so nodding rotates about the base of the head.
        PartDefinition head = root.addOrReplaceChild("head",
            CubeListBuilder.create()
                .texOffs(0, 25).addBox(-6.0F, -5.0F, -10.0F, 12.0F, 7.0F, 10.0F)
                .texOffs(0, 55).addBox(-4.5F, -3.5F, -13.0F, 9.0F, 5.5F, 3.0F)
                .texOffs(24, 55).addBox(-3.5F, 2.0F, -12.5F, 1.0F, 1.0F, 1.0F)
                .texOffs(24, 55).mirror().addBox(2.5F, 2.0F, -12.5F, 1.0F, 1.0F, 1.0F).mirror(false)
                .texOffs(28, 55).addBox(-1.5F, 2.0F, -12.5F, 1.0F, 1.0F, 1.0F)
                .texOffs(28, 55).mirror().addBox(0.5F, 2.0F, -12.5F, 1.0F, 1.0F, 1.0F).mirror(false),
            PartPose.offset(0.0F, 16.0F, 3.0F));

        head.addOrReplaceChild("feeler_left",
            CubeListBuilder.create()
                .texOffs(42, 42).addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 9.0F),
            PartPose.offsetAndRotation(3.0F, -5.0F, -8.0F, 0.9F, 0.25F, 0.0F));

        head.addOrReplaceChild("feeler_right",
            CubeListBuilder.create()
                .texOffs(42, 42).mirror().addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 9.0F).mirror(false),
            PartPose.offsetAndRotation(-3.0F, -5.0F, -8.0F, 0.9F, -0.25F, 0.0F));

        head.addOrReplaceChild("jaw",
            CubeListBuilder.create()
                .texOffs(0, 42).addBox(-5.0F, 0.0F, -11.0F, 10.0F, 2.0F, 11.0F),
            PartPose.offset(0.0F, 2.0F, -2.0F));

        head.addOrReplaceChild("hood_left",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-0.5F, -7.0F, 0.0F, 1.0F, 13.0F, 12.0F),
            PartPose.offset(6.0F, -1.0F, -6.0F));

        head.addOrReplaceChild("hood_right",
            CubeListBuilder.create()
                .texOffs(0, 0).mirror().addBox(-0.5F, -7.0F, 0.0F, 1.0F, 13.0F, 12.0F).mirror(false),
            PartPose.offset(-6.0F, -1.0F, -6.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Lantern Basilisk: one body block with a low dorsal fin. */
    static LayerDefinition lanternSegment() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("body",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-7.0F, 12.0F, -7.0F, 14.0F, 12.0F, 14.0F),
            PartPose.ZERO);

        root.addOrReplaceChild("fin",
            CubeListBuilder.create()
                .texOffs(0, 26).addBox(-0.5F, 8.0F, -6.0F, 1.0F, 4.0F, 12.0F),
            PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    /**
     * Mire Viper: a stepped triangular head (skull, cheeks, snout), horned brows, long fangs whose tips show below the
     * closed jaw, a hinged jaw, and two short spiked cheek frills (the hood) that fold back along the neck and flare
     * outward while rearing.
     */
    static LayerDefinition viperHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Pivot at the neck joint so nodding rotates about the base of the head.
        PartDefinition head = root.addOrReplaceChild("head",
            CubeListBuilder.create()
                .texOffs(0, 30).addBox(-7.0F, -4.5F, -7.0F, 14.0F, 6.5F, 7.0F)
                .texOffs(0, 44).addBox(-5.5F, -4.0F, -11.0F, 11.0F, 6.0F, 4.0F)
                .texOffs(30, 44).addBox(-3.5F, -3.0F, -14.0F, 7.0F, 5.0F, 3.0F)
                .texOffs(50, 44).addBox(-5.5F, -7.0F, -10.0F, 1.0F, 3.0F, 1.0F)
                .texOffs(50, 44).mirror().addBox(4.5F, -7.0F, -10.0F, 1.0F, 3.0F, 1.0F).mirror(false)
                .texOffs(58, 44).addBox(-6.0F, -6.0F, -8.5F, 1.0F, 2.0F, 1.0F)
                .texOffs(58, 44).mirror().addBox(5.0F, -6.0F, -8.5F, 1.0F, 2.0F, 1.0F).mirror(false)
                .texOffs(54, 44).addBox(-2.5F, 2.0F, -13.0F, 1.0F, 3.0F, 1.0F)
                .texOffs(54, 44).mirror().addBox(1.5F, 2.0F, -13.0F, 1.0F, 3.0F, 1.0F).mirror(false),
            PartPose.offset(0.0F, 16.0F, 3.0F));

        head.addOrReplaceChild("jaw",
            CubeListBuilder.create()
                .texOffs(0, 16).addBox(-6.0F, 0.0F, -12.0F, 12.0F, 2.0F, 12.0F),
            PartPose.offset(0.0F, 2.0F, -1.0F));

        head.addOrReplaceChild("hood_left",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-0.5F, -4.0F, 0.0F, 1.0F, 8.0F, 8.0F),
            PartPose.offset(7.0F, -1.0F, -5.0F));

        head.addOrReplaceChild("hood_right",
            CubeListBuilder.create()
                .texOffs(0, 0).mirror().addBox(-0.5F, -4.0F, 0.0F, 1.0F, 8.0F, 8.0F).mirror(false),
            PartPose.offset(-7.0F, -1.0F, -5.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Mire Viper: one body block with a low keel along the back. */
    static LayerDefinition viperSegment() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("body",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-7.0F, 12.0F, -7.0F, 14.0F, 12.0F, 14.0F),
            PartPose.ZERO);

        root.addOrReplaceChild("keel",
            CubeListBuilder.create()
                .texOffs(0, 26).addBox(-2.0F, 11.0F, -6.0F, 4.0F, 1.0F, 12.0F),
            PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }
}
