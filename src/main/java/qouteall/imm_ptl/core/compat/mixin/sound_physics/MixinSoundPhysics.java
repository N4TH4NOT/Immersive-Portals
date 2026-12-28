package qouteall.imm_ptl.core.compat.mixin.sound_physics;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sonicether.soundphysics.SoundPhysics;
import com.sonicether.soundphysics.world.ClientLevelProxy;
import net.minecraft.client.Camera;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.compat.sound_physics_compatibility.ChannelPositions;
import qouteall.imm_ptl.core.compat.sound_physics_compatibility.OnSoundPhysicsPresent;
import qouteall.imm_ptl.core.compat.sound_physics_compatibility.PerceivedLevel;

@Mixin(value = SoundPhysics.class, remap = false)
public class MixinSoundPhysics {
    @ModifyReturnValue(method = "getLevelProxy", at = @At("RETURN"))
    private static ClientLevelProxy modifyLevelProxy(ClientLevelProxy original) {
        PerceivedLevel perceivedLevel = OnSoundPhysicsPresent.getPerceivedLevel();
        return perceivedLevel == null ? original : perceivedLevel;
    }
    
    @WrapOperation(
        method = "evaluateEnvironment",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;position()Lnet/minecraft/world/phys/Vec3;")
    )
    private static Vec3 wrapCameraPosition(Camera camera, Operation<Vec3> original) {
        Vec3 listenerPos = OnSoundPhysicsPresent.getListenerPos();
        return listenerPos == null ? original.call(camera) : listenerPos;
    }
    
    /** It's used for updating the sounds that are being played. It gets the position without portals. */
    @WrapMethod(method = "processSound(IDDDLnet/minecraft/sounds/SoundSource;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/world/phys/Vec3;")
    private static Vec3 wrapProcessSound(
        int source, double x, double y, double z, SoundSource category, Identifier sound, Operation<Vec3> original
    ) {
        Vec3 pos = ChannelPositions.get(source);
        return pos == null ?
            original.call(source, x, y, z, category, sound) :
            original.call(source, pos.x, pos.y, pos.z, category, sound);
    }
}
