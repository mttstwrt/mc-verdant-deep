package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskVariant;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;

/**
 * NAGA: NagaRenderer draws only the head; each NagaSegment has its own renderer registered through TF's
 * custom part-renderer system. Here the segments are hitboxes only, so this one renderer draws head AND
 * body from the chain, interpolated by partial tick. No second renderer, no part-render hooks.
 */
public class BasiliskRenderer extends MobRenderer<Basilisk, BasiliskRenderState, BasiliskModel> {
    /** The glow is drawn after what it lies on. */
    static final int GLOW_ORDER = 1;

    private final Map<BasiliskVariant, Look> looks = new EnumMap<>(BasiliskVariant.class);

    public BasiliskRenderer(EntityRendererProvider.Context context) {
        super(context, new BasiliskModel(context.bakeLayer(BasiliskModels.head(BasiliskVariant.COBRA))), 0.6F);
        for (BasiliskVariant variant : BasiliskVariant.values()) looks.put(variant, Look.bake(context, variant));
        addLayer(new BasiliskGlowLayer(this));
    }

    /** The models and textures of one look. The glow textures are drawn full-bright over the others; only the lantern has them. */
    record Look(BasiliskModel head, BasiliskSegmentModel segment, Identifier texture, Identifier alertTexture,
                Identifier segmentTexture, Optional<Glow> glow) {
        static Look bake(EntityRendererProvider.Context context, BasiliskVariant variant) {
            String base = "textures/entity/basilisk/" + variant.serializedName();
            Optional<Glow> glow = variant == BasiliskVariant.LANTERN
                ? Optional.of(new Glow(RenderTypes.eyes(VerdantDeep.id(base + "_glow.png")), RenderTypes.eyes(VerdantDeep.id(base + "_alert_glow.png")),
                    RenderTypes.eyes(VerdantDeep.id(base + "_segment_glow.png"))))
                : Optional.empty();
            return new Look(new BasiliskModel(context.bakeLayer(BasiliskModels.head(variant))),
                new BasiliskSegmentModel(context.bakeLayer(BasiliskModels.segment(variant))), VerdantDeep.id(base + ".png"),
                VerdantDeep.id(base + "_alert.png"), VerdantDeep.id(base + "_segment.png"), glow);
        }
    }

    record Glow(RenderType head, RenderType alertHead, RenderType segment) {}

    Look lookOf(BasiliskRenderState state) {
        return looks.get(state.variant);
    }

    @Override
    public BasiliskRenderState createRenderState() {
        return new BasiliskRenderState();
    }

    @Override
    public void extractRenderState(Basilisk entity, BasiliskRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.variant = entity.getVariant();
        state.phase = entity.getPhase();
        state.rear = entity.getRearAnim(partialTick);
        state.curl = entity.getCurlAnim(partialTick);
        state.jaw = entity.getJawAnim(partialTick);
        state.strikeDive = entity.strikeDive(partialTick);
        // The head is drawn where its hitbox stands (Basilisk.headOrigin): moved in world space, since the model turns with the
        // body's yaw, which can lag the yaw the pose and the hitbox use.
        state.head = entity.headOrigin(partialTick).subtract(
            Mth.lerp(partialTick, entity.xo, entity.getX()), Mth.lerp(partialTick, entity.yo, entity.getY()), Mth.lerp(partialTick, entity.zo, entity.getZ()));
        state.segments.clear();
        for (int i = 0; i < entity.getChain().count; i++) state.segments.add(SegmentPlacement.of(entity, i, partialTick));
    }

    /** The body extends well beyond the head's own bounding box. */
    @Override
    protected boolean affectedByCulling(Basilisk entity) {
        return false;
    }

    @Override
    public Identifier getTextureLocation(BasiliskRenderState state) {
        Look look = lookOf(state);
        return state.phase.isAlert() ? look.alertTexture() : look.texture();
    }

    @Override
    protected float getFlipDegrees() {
        return 0.0F; // do not keel over on death; the body is a chain, not a rigid box
    }

    @Override
    public void submit(BasiliskRenderState state, PoseStack stack, SubmitNodeCollector nodes, CameraRenderState camera) {
        stack.pushPose();
        stack.translate(state.head.x, state.head.y, state.head.z);
        // Swap in this look's head model for the draw, as vanilla's TropicalFishRenderer does for its two body shapes.
        this.model = lookOf(state).head();
        super.submit(state, stack, nodes, camera);
        stack.popPose();
        Look look = lookOf(state);
        submitSegments(state, look.segment(), stack, nodes, look.segment().renderType(look.segmentTexture()), state.lightCoords,
            LivingEntityRenderer.getOverlayCoords(state, 0.0F));
        look.glow().ifPresent(glow -> submitSegments(state, look.segment(), stack, nodes.order(GLOW_ORDER), glow.segment(),
            LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY));
    }

    private static void submitSegments(BasiliskRenderState state, BasiliskSegmentModel model, PoseStack stack, OrderedSubmitNodeCollector nodes,
                                       RenderType type, int light, int overlay) {
        for (SegmentPlacement segment : state.segments) {
            stack.pushPose();
            segment.apply(stack);
            nodes.submitModel(model, Unit.INSTANCE, stack, type, light, overlay, state.outlineColor);
            stack.popPose();
        }
    }
}
