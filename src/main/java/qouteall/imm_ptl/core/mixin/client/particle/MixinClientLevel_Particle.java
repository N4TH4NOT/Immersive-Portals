package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IEPortalParticleLevel;
import qouteall.imm_ptl.core.render.particle.PortalParticles;
import qouteall.imm_ptl.core.teleportation.ClientEntityCrossing;

@Mixin(ClientLevel.class)
public abstract class MixinClientLevel_Particle implements IEPortalParticleLevel {
    @Shadow
    private void doAddParticle(
        ParticleOptions options, boolean overrideLimiter, boolean alwaysShow,
        double x, double y, double z, double xd, double yd, double zd
    ) {
        throw new RuntimeException();
    }
    
    @Override
    public void ip_doAddParticle(
        ParticleOptions options, boolean overrideLimiter, boolean alwaysShow,
        double x, double y, double z, double xd, double yd, double zd
    ) {
        doAddParticle(options, overrideLimiter, alwaysShow, x, y, z, xd, yd, zd);
    }
    
    @Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
    private void onAddParticle(
        ParticleOptions options, boolean overrideLimiter, boolean alwaysShow,
        double x, double y, double z, double xd, double yd, double zd, CallbackInfo ci
    ) {
        if (PortalParticles.createOnOtherSide(
            (ClientLevel) (Object) this, options, overrideLimiter, alwaysShow,
            new Vec3(x, y, z), new Vec3(xd, yd, zd)
        )) {
            ci.cancel();
        }
    }
    
    @WrapOperation(
        method = "doAddParticle",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(DDD)D")
    )
    private double wrapDistanceToCamera(
        Vec3 cameraPos, double x, double y, double z, Operation<Double> original
    ) {
        return PortalParticles.getSqrDistanceToCamera(
            (ClientLevel) (Object) this, new Vec3(x, y, z), original.call(cameraPos, x, y, z)
        );
    }
    
    // the position before moving is on the correct side of the portal
    @WrapMethod(method = "tickNonPassenger")
    private void wrapTickNonPassenger(Entity entity, Operation<Void> original) {
        PortalParticles.withSource(
            entity, ClientEntityCrossing.getExpectedPortal(entity), () -> original.call(entity)
        );
    }
    
    @WrapMethod(method = "tickPassenger")
    private void wrapTickPassenger(Entity vehicle, Entity entity, Operation<Void> original) {
        PortalParticles.withSource(
            entity, ClientEntityCrossing.getExpectedPortal(entity), () -> original.call(vehicle, entity)
        );
    }
    
    @WrapMethod(method = "levelEvent")
    private void wrapLevelEvent(Entity source, int type, BlockPos pos, int data, Operation<Void> original) {
        PortalParticles.withSource(
            (ClientLevel) (Object) this, Vec3.atCenterOf(pos), () -> original.call(source, type, pos, data)
        );
    }
    
    @WrapMethod(method = "addBreakingBlockEffects")
    private void wrapAddBreakingBlockEffects(
        BlockPos pos, Direction direction, boolean playSound, Operation<Void> original
    ) {
        PortalParticles.withSource(
            (ClientLevel) (Object) this, Vec3.atCenterOf(pos), () -> original.call(pos, direction, playSound)
        );
    }
}
