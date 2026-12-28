package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.multiplayer.ClientExplosionTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.render.particle.PortalParticles;

@Mixin(ClientExplosionTracker.class)
public class MixinClientExplosionTracker {
    @WrapOperation(
        method = "addParticle",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
        )
    )
    private void wrapAddParticle(
        ClientLevel level, ParticleOptions options, double x, double y, double z, double xd, double yd, double zd,
        Operation<Void> original, @Local(ordinal = 0) Vec3 center
    ) {
        PortalParticles.withSource(level, center, () -> original.call(level, options, x, y, z, xd, yd, zd));
    }
}
