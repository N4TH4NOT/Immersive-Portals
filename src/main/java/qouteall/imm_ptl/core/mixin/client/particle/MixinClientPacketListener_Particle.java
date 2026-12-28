package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.sugar.Local;
import qouteall.imm_ptl.core.render.particle.PortalParticles;
import qouteall.imm_ptl.core.teleportation.ClientEntityCrossing;

@Mixin(ClientPacketListener.class)
public class MixinClientPacketListener_Particle {
    @WrapOperation(
        method = "tryAddParticle",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)V"
        )
    )
    private void wrapAddParticle(
        ClientLevel level, ParticleOptions options, boolean overrideLimiter, boolean alwaysShow,
        double x, double y, double z, double xd, double yd, double zd, Operation<Void> original,
        @Local(argsOnly = true) ClientboundLevelParticlesPacket packet
    ) {
        PortalParticles.withSource(level, new Vec3(packet.x(), packet.y(), packet.z()), () -> original.call(
            level, options, overrideLimiter, alwaysShow, x, y, z, xd, yd, zd
        ));
    }
    
    @WrapOperation(
        method = "handleEntityEvent",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;handleEntityEvent(B)V")
    )
    private void wrapHandleEntityEvent(Entity entity, byte id, Operation<Void> original) {
        PortalParticles.withSource(
            entity, ClientEntityCrossing.getExpectedPortal(entity), () -> original.call(entity, id)
        );
    }
}
