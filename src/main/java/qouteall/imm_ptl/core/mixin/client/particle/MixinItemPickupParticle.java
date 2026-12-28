package qouteall.imm_ptl.core.mixin.client.particle;

import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.particle.PortalParticles;

@Mixin(ItemPickupParticle.class)
public class MixinItemPickupParticle {
    @Shadow
    @Final
    private Entity target;
    @Shadow
    protected double targetX;
    @Shadow
    protected double targetY;
    @Shadow
    protected double targetZ;
    
    @Inject(method = "updatePosition", at = @At("RETURN"))
    private void onUpdatePosition(CallbackInfo ci) {
        Vec3 pos = PortalParticles.getTargetPos(
            (Particle) (Object) this, target, new Vec3(targetX, targetY, targetZ)
        );
        targetX = pos.x;
        targetY = pos.y;
        targetZ = pos.z;
    }
}
