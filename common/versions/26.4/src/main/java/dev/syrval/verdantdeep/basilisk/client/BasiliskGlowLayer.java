package dev.syrval.verdantdeep.basilisk.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;

/**
 * The head's glow for a look that has one (the lantern's photophores, feelers and fin veins), drawn full-bright over the head.
 * Vanilla's EyesLayer takes one fixed texture; this one follows the look and the alert texture, so the light changes colour when
 * the basilisk turns on a player.
 */
final class BasiliskGlowLayer extends RenderLayer<BasiliskRenderState, BasiliskModel> {
    private final BasiliskRenderer renderer;

    BasiliskGlowLayer(BasiliskRenderer renderer) {
        super(renderer);
        this.renderer = renderer;
    }

    @Override
    public void submit(PoseStack stack, SubmitNodeCollector nodes, int light, BasiliskRenderState state, float yRot, float xRot) {
        renderer.lookOf(state).glow().ifPresent(glow -> nodes.order(BasiliskRenderer.GLOW_ORDER).submitModel(
            getParentModel(), state, stack, state.phase.isAlert() ? glow.alertHead() : glow.head(), LightCoordsUtil.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY, state.outlineColor));
    }
}
