package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskVariant;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * NAGA: NagaRenderer draws only the head; each NagaSegment has its own renderer registered through TF's
 * custom part-renderer system. Here the segments are hitboxes only, so this one renderer draws head AND
 * body from the chain, interpolated by partial tick. No second renderer, no part-render hooks.
 */
public class BasiliskRenderer extends MobRenderer<Basilisk, BasiliskModel> {
    private final Map<BasiliskVariant, Look> looks = new EnumMap<>(BasiliskVariant.class);

    public BasiliskRenderer(EntityRendererProvider.Context context) {
        super(context, new BasiliskModel(context.bakeLayer(BasiliskModels.head(BasiliskVariant.COBRA))), 0.6F);
        for (BasiliskVariant variant : BasiliskVariant.values()) looks.put(variant, Look.bake(context, variant));
        addLayer(new BasiliskGlowLayer(this));
    }

    /** The models and textures of one look. The glow textures are drawn full-bright over the others; only the lantern has them. */
    record Look(BasiliskModel head, BasiliskSegmentModel segment, ResourceLocation texture, ResourceLocation alertTexture,
                ResourceLocation segmentTexture, Optional<Glow> glow) {
        static Look bake(EntityRendererProvider.Context context, BasiliskVariant variant) {
            String base = "textures/entity/basilisk/" + variant.serializedName();
            Optional<Glow> glow = variant == BasiliskVariant.LANTERN
                ? Optional.of(new Glow(RenderType.eyes(VerdantDeep.id(base + "_glow.png")), RenderType.eyes(VerdantDeep.id(base + "_alert_glow.png")),
                    RenderType.eyes(VerdantDeep.id(base + "_segment_glow.png"))))
                : Optional.empty();
            return new Look(new BasiliskModel(context.bakeLayer(BasiliskModels.head(variant))),
                new BasiliskSegmentModel(context.bakeLayer(BasiliskModels.segment(variant))), VerdantDeep.id(base + ".png"),
                VerdantDeep.id(base + "_alert.png"), VerdantDeep.id(base + "_segment.png"), glow);
        }
    }

    record Glow(RenderType head, RenderType alertHead, RenderType segment) {}

    Look lookOf(Basilisk entity) {
        return looks.get(entity.getVariant());
    }

    @Override
    public ResourceLocation getTextureLocation(Basilisk entity) {
        Look look = lookOf(entity);
        return entity.getPhase().isAlert() ? look.alertTexture() : look.texture();
    }

    @Override
    protected float getFlipDegrees(Basilisk entity) {
        return 0.0F; // do not keel over on death; the body is a chain, not a rigid box
    }

    @Override
    public void render(Basilisk entity, float entityYaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        // The head is drawn where its hitbox stands (Basilisk.headOrigin): moved in world space, since the model turns with the
        // body's yaw, which can lag the yaw the pose and the hitbox use.
        Vec3 head = entity.headOrigin(partialTick);
        stack.pushPose();
        stack.translate(head.x - Mth.lerp(partialTick, entity.xo, entity.getX()), head.y - Mth.lerp(partialTick, entity.yo, entity.getY()),
            head.z - Mth.lerp(partialTick, entity.zo, entity.getZ()));
        // Swap in this look's head model for the draw, as vanilla's TropicalFishRenderer does for its two body shapes.
        this.model = lookOf(entity).head();
        super.render(entity, entityYaw, partialTick, stack, buffers, light);
        stack.popPose();
        renderBody(entity, partialTick, stack, buffers, light);
    }

    private void renderBody(Basilisk entity, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        Look look = lookOf(entity);
        BasiliskSegmentModel segmentModel = look.segment();
        drawSegments(entity, segmentModel, partialTick, stack, buffers.getBuffer(segmentModel.renderType(look.segmentTexture())), light,
            LivingEntityRenderer.getOverlayCoords(entity, 0.0F));
        // A second pass rather than interleaved: asking the buffer source for the glow type ends the cutout batch.
        look.glow().ifPresent(glow -> drawSegments(entity, segmentModel, partialTick, stack, buffers.getBuffer(glow.segment()),
            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY));
    }

    private static void drawSegments(Basilisk entity, BasiliskSegmentModel segmentModel, float partialTick, PoseStack stack,
                                     VertexConsumer consumer, int light, int overlay) {
        for (int i = 0; i < entity.getChain().count; i++) {
            stack.pushPose();
            SegmentPlacement.of(entity, i, partialTick).apply(stack);
            segmentModel.renderToBuffer(stack, consumer, light, overlay, -1);
            stack.popPose();
        }
    }
}
