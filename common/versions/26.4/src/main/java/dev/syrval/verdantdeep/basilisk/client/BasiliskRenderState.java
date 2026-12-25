package dev.syrval.verdantdeep.basilisk.client;

import dev.syrval.verdantdeep.basilisk.entity.BasiliskPhase;
import dev.syrval.verdantdeep.basilisk.entity.BasiliskVariant;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.phys.Vec3;

/** What BasiliskRenderer draws of one basilisk, read from it before the frame is drawn. */
public class BasiliskRenderState extends LivingEntityRenderState {
    BasiliskVariant variant = BasiliskVariant.COBRA;
    BasiliskPhase phase = BasiliskPhase.IDLE;
    /** Raw 0..1 animation amounts, as BasiliskHead poses the head from them. */
    float rear, curl, jaw;
    float strikeDive;
    /** Where the head is drawn, relative to the basilisk's drawn position. */
    Vec3 head = Vec3.ZERO;
    /** The body, front to tail. */
    final List<SegmentPlacement> segments = new ArrayList<>();
}
