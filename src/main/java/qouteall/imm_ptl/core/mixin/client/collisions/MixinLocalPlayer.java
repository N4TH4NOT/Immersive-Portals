package qouteall.imm_ptl.core.mixin.client.collisions;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.teleportation.ClientTeleportationManager;

@Mixin(LocalPlayer.class)
public class MixinLocalPlayer {
    // avoid beingpushed out of blocks by the blocks on the other facing of the portal
    @Inject(
        method = "Lnet/minecraft/client/player/LocalPlayer;suffocatesAt(Lnet/minecraft/core/BlockPos;)Z",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onCannotFitAt(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (((IEEntity) this).ip_isRecentlyCollidingWithPortal()) {
            cir.setReturnValue(false);
            cir.cancel();
        }
    }
    
    // don't show the hands in a boat for a moment
    @Inject(
        method = "removeVehicle",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;handsBusy:Z", opcode = Opcodes.PUTFIELD),
        cancellable = true
    )
    private void onRemoveVehicle(CallbackInfo ci) {
        if (ClientTeleportationManager.isMovingWithVehicle()) {
            ci.cancel();
        }
    }
    
    // don't restart the sound of riding
    @Inject(
        method = "startRiding",
        at = @At(
            value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;ridingSoundId:I",
            opcode = Opcodes.GETFIELD, ordinal = 0
        ),
        cancellable = true
    )
    private void onStartRidingSound(CallbackInfoReturnable<Boolean> cir) {
        if (ClientTeleportationManager.isMovingWithVehicle()) {
            cir.setReturnValue(true);
        }
    }
}
