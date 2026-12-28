package qouteall.imm_ptl.core.mixin.client.sound;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(ClientLevel.class)
public class MixinClientLevel_Sound {
    @Shadow
    @Final
    private Minecraft minecraft;
    
    @Inject(method = "playSound", at = @At("HEAD"), cancellable = true)
    private void onPlaySound(
        double x, double y, double z, SoundEvent sound, SoundSource source,
        float volume, float pitch, boolean distanceDelay, long seed, CallbackInfo ci
    ) {
        ClientLevel this_ = (ClientLevel) (Object) this;
        if (IPGlobal.enableCrossPortalSound && minecraft.player != null && minecraft.player.level() != this_ &&
            CrossPortalSound.getApparentPosition(this_, new Vec3(x, y, z)) == null
        ) {
            // do not play remote sound when no portal can transfer the sound
            ci.cancel();
        }
    }
    
    @WrapOperation(
        method = "playSound",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(DDD)D")
    )
    private double wrapDistanceToSqr(Vec3 cameraPos, double x, double y, double z, Operation<Double> original) {
        Vec3 pos = IPGlobal.enableCrossPortalSound ?
            CrossPortalSound.getApparentPosition((ClientLevel) (Object) this, new Vec3(x, y, z)) : null;
        return pos == null ? original.call(cameraPos, x, y, z) : cameraPos.distanceToSqr(pos);
    }
    
    @ModifyArg(
        method = "playSound",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundManager;playDelayed(Lnet/minecraft/client/resources/sounds/SoundInstance;I)V"
        )
    )
    private SoundInstance modifyDelayedSound(SoundInstance sound) {
        CrossPortalSound.recordSoundWorld(sound, (ClientLevel) (Object) this);
        return sound;
    }
    
    @ModifyArg(
        method = "playSound",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundManager;play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;"
        )
    )
    private SoundInstance modifySound(SoundInstance sound) {
        CrossPortalSound.recordSoundWorld(sound, (ClientLevel) (Object) this);
        return sound;
    }
}
