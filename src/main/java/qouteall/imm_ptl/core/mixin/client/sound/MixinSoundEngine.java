package qouteall.imm_ptl.core.mixin.client.sound;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Camera;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.sound_physics_compatibility.SoundPhysicsInterface;
import qouteall.imm_ptl.core.ducks.IEChannel;
import qouteall.imm_ptl.core.ducks.IESoundEngine;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;
import qouteall.imm_ptl.core.teleportation.PointTransformation;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

@Mixin(SoundEngine.class)
public class MixinSoundEngine implements IESoundEngine {
    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    
    @Inject(method = "play", at = @At("HEAD"))
    private void onPlay(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        CrossPortalSound.onSoundStart(instance);
    }
    
    @Inject(method = "playDelayed", at = @At("HEAD"))
    private void onPlayDelayed(SoundInstance instance, int delay, CallbackInfo ci) {
        CrossPortalSound.onSoundStart(instance);
    }
    
    @Inject(method = "queueTickingSound", at = @At("HEAD"))
    private void onQueueTickingSound(TickableSoundInstance instance, CallbackInfo ci) {
        CrossPortalSound.onSoundStart(instance);
    }
    
    @Unique
    private final Map<SoundInstance, Vec3> ip_positions = new WeakHashMap<>();
    
    @WrapOperation(
        method = "play",
        at = @At(value = "NEW", target = "(DDD)Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 wrapStartPosition(
        double x, double y, double z, Operation<Vec3> original, @Local(argsOnly = true) SoundInstance instance
    ) {
        Vec3 position = CrossPortalSound.getApparentPosition(instance);
        ip_positions.put(instance, position);
        return position;
    }
    
    @WrapOperation(
        method = "tickInGameSound",
        at = @At(value = "NEW", target = "(DDD)Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 wrapTickPosition(
        double x, double y, double z, Operation<Vec3> original, @Local TickableSoundInstance instance
    ) {
        return CrossPortalSound.getApparentPosition(instance);
    }
    
    @Inject(method = "tickInGameSound", at = @At("RETURN"))
    private void onTickInGameSound(CallbackInfo ci) {
        double threshold = SoundPhysicsInterface.invoker.getPositionUpdateThreshold();
        instanceToChannel.forEach((instance, handle) -> {
            // the others were already updated
            if (!(instance instanceof TickableSoundInstance)) {
                ip_updatePosition(instance, handle, threshold);
            }
        });
    }
    
    @Inject(method = "updateSource", at = @At("HEAD"))
    private void onUpdateSource(Camera camera, CallbackInfo ci) {
        CrossPortalSound.onUpdateListener(camera);
    }
    
    @Override
    public void ip_updatePositions() {
        instanceToChannel.forEach((instance, handle) -> ip_updatePosition(instance, handle, 0));
    }
    
    @Override
    public void ip_transformPositions(List<PointTransformation> transformations) {
        instanceToChannel.forEach((instance, handle) -> {
            ip_positions.computeIfPresent(instance, (key, position) -> {
                for (PointTransformation transformation : transformations) {
                    position = transformation.apply(position);
                }
                return position;
            });
            handle.execute(channel -> ((IEChannel) channel).ip_transformPosition(transformations));
        });
    }
    
    @Unique
    private void ip_updatePosition(SoundInstance instance, ChannelAccess.ChannelHandle handle, double threshold) {
        Vec3 position = CrossPortalSound.getApparentPosition(instance);
        Vec3 oldPosition = ip_positions.get(instance);
        if (oldPosition != null && oldPosition.distanceToSqr(position) <= threshold * threshold) {
            return;
        }
        ip_positions.put(instance, position);
        handle.execute(channel -> {
            channel.setSelfPosition(position);
            SoundPhysicsInterface.invoker.onSoundMoved(((IEChannel) channel).ip_getSource(), position, instance);
        });
    }
}
