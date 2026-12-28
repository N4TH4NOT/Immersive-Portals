package qouteall.imm_ptl.core.compat.mixin.sound_physics;

import com.mojang.blaze3d.audio.Channel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sound_physics_compatibility.ChannelPositions;

@Mixin(Channel.class)
public class MixinSoundPhysicsChannel {
    @Shadow
    @Final
    private int source;
    
    @Inject(method = "setSelfPosition", at = @At("HEAD"))
    private void onSetSelfPosition(Vec3 pos, CallbackInfo ci) {
        ChannelPositions.set(source, pos);
    }
    
    @Inject(method = "destroy", at = @At("HEAD"))
    private void onDestroy(CallbackInfo ci) {
        ChannelPositions.remove(source);
    }
}
