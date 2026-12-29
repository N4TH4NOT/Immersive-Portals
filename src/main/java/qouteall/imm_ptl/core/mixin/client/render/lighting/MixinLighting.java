package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.mojang.blaze3d.platform.Lighting;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/** {@link ViewShading} */
@Mixin(Lighting.class)
public class MixinLighting {
    private static final String UPDATE_BUFFER =
        "Lcom/mojang/blaze3d/platform/Lighting;updateBuffer(Lcom/mojang/blaze3d/platform/Lighting$Entry;Lorg/joml/Vector3fc;Lorg/joml/Vector3fc;)V";
    
    @ModifyArg(method = "updateLevel", at = @At(value = "INVOKE", target = UPDATE_BUFFER), index = 1)
    private Vector3fc modifyLight0(Vector3fc direction) {
        return ViewShading.transformEntityLight(direction);
    }
    
    @ModifyArg(method = "updateLevel", at = @At(value = "INVOKE", target = UPDATE_BUFFER), index = 2)
    private Vector3fc modifyLight1(Vector3fc direction) {
        return ViewShading.transformEntityLight(direction);
    }
}
