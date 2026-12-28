package qouteall.imm_ptl.core.mixin.client;

import net.minecraft.core.PositionAndRotation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.portal.Portal;

@Mixin(Entity.class)
public abstract class MixinEntity_C {
    // avoid entity position interpolate when crossing portal to the same dimension
    @Inject(
        method = "moveOrInterpolateTo(Lnet/minecraft/world/entity/PositionPath;FFZ)V",
        at = @At("RETURN")
    )
    private void onMoveOrInterpolate(
        @Nullable PositionPath position, float yRot, float xRot, boolean hasRotation,
        CallbackInfo ci
    ) {
        Entity this_ = (Entity) (Object) this;
        
        if (position == null) {
            return;
        }
        
        if (!(this_ instanceof LivingEntity) && !(this_ instanceof AbstractMinecart)) {
            return;
        }
        
        Vec3 targetPos = position.endPosition();
        
        // for debugging
        if (!IPGlobal.allowClientEntityPosInterpolation) {
            this_.setPos(targetPos);
            ip_stopInterpolatingPosition(this_);
            return;
        }
        
        Portal collidingPortal = ((IEEntity) this).ip_getCollidingPortal();
        if (collidingPortal != null && this_ instanceof LivingEntity) {
            if (this_.position().distanceToSqr(targetPos) > 4) {
                McHelper.setPosAndLastTickPos(
                    this_,
                    targetPos,
                    targetPos.subtract(McHelper.getWorldVelocity(this_))
                );
                McHelper.updateBoundingBox(this_);
                ip_stopInterpolatingPosition(this_);
            }
        }
    }
    
    // the interpolation stores the position that it starts from
    // reset it to the current position. the rotation is still interpolated
    @Unique
    private static void ip_stopInterpolatingPosition(Entity entity) {
        InterpolationHandler interpolation = entity.getInterpolation();
        PositionAndRotation target = interpolation.target();
        if (target != null) {
            interpolation.cancel();
            interpolation.interpolateTo(
                PositionPath.of(entity.position()), target.yRot(), target.xRot(), true
            );
        }
    }
}
