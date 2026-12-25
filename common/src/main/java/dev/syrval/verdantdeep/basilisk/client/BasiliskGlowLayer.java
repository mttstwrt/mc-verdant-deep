package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * The head's glow for a look that has one (the lantern's photophores, feelers and fin veins), drawn full-bright over the head.
 * Vanilla's EyesLayer takes one fixed texture; this one follows the look and the alert texture, so the light changes colour when
 * the basilisk turns on a player.
 *
 * VERSION-SENSITIVE: RenderLayer's render signature changed in 1.21.2+ (render states).
 */
final class BasiliskGlowLayer extends RenderLayer<Basilisk, BasiliskModel> {
    private final BasiliskRenderer renderer;

    BasiliskGlowLayer(BasiliskRenderer renderer) {
        super(renderer);
        this.renderer = renderer;
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffers, int light, Basilisk entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        renderer.lookOf(entity).glow().ifPresent(glow -> getParentModel().renderToBuffer(stack,
            buffers.getBuffer(entity.getPhase().isAlert() ? glow.alertHead() : glow.head()), LightTexture.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY, -1));
    }
}
