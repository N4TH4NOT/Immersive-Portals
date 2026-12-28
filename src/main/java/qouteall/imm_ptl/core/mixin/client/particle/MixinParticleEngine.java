package qouteall.imm_ptl.core.mixin.client.particle;

import com.google.common.collect.Iterables;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.particle.PortalParticleRendering;
import qouteall.imm_ptl.core.render.particle.PortalParticles;
import qouteall.imm_ptl.core.teleportation.ClientEntityCrossing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;

@Mixin(ParticleEngine.class)
public class MixinParticleEngine {
    @Shadow
    protected ClientLevel level;
    @Shadow
    @Final
    private Map<ParticleRenderType, ParticleGroup<?>> particles;
    
    // skip particle rendering for far portals
    @Inject(
        method = "extract",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onBeginExtractingParticles(
        ParticlesRenderState particlesRenderState, Frustum frustum, Camera camera,
        float partialTickTime, CallbackInfo ci
    ) {
        if (PortalRendering.isRendering()) {
            if (RenderStates.getRenderedPortalNum() > 4) {
                ci.cancel();
            }
        }
    }
    
    @Inject(method = "add", at = @At("HEAD"))
    private void onAddParticle(Particle particle, CallbackInfo ci) {
        PortalParticles.onParticleAdded(particle);
    }
    
    @Inject(method = "extract", at = @At("RETURN"))
    private void onEndExtractingParticles(
        ParticlesRenderState particlesRenderState, Frustum frustum, Camera camera,
        float partialTickTime, CallbackInfo ci
    ) {
        List<Queue<SingleQuadParticle>> quads = new ArrayList<>();
        for (ParticleGroup<?> group : particles.values()) {
            if (group instanceof QuadParticleGroup quadGroup) {
                quads.add(quadGroup.particles);
            }
        }
        PortalParticleRendering.extract(
            Iterables.concat(quads), Minecraft.getInstance().level, camera, partialTickTime, particlesRenderState
        );
    }
    
    // The emitter generates particles around the entity during ticking.
    // Avoid generating the particles into the wrong dimension.
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/particle/TrackingEmitter;tick()V"
        )
    )
    private void wrapTickEmitter(TrackingEmitter instance, Operation<Void> original) {
        Entity entity = ((IETrackingEmitter) instance).ip_getEntity();
        IEPortalParticle particle = (IEPortalParticle) instance;
        if (entity.level() instanceof ClientLevel entityLevel) {
            particle.ip_setLevel(entityLevel);
        }
        
        ClientLevel oldLevel = level;
        level = particle.ip_getLevel();
        try {
            PortalParticles.withSource(
                entity, ClientEntityCrossing.getExpectedPortal(entity), () -> original.call(instance)
            );
        }
        finally {
            level = oldLevel;
        }
    }
}
