package qouteall.imm_ptl.core.mixin.common.interaction;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.block_manipulation.CrossPortalInteraction;

@Mixin(ServerPlayer.class)
public class MixinServerPlayer_Interaction {
    @Inject(
        method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z", at = @At("HEAD"), cancellable = true
    )
    private void onStartRiding(
        Entity entityToRide, boolean force, boolean sendEventAndTriggers, CallbackInfoReturnable<Boolean> cir
    ) {
        if (CrossPortalInteraction.delayRiding((ServerPlayer) (Object) this, entityToRide)) {
            cir.setReturnValue(true);
        }
    }
}
