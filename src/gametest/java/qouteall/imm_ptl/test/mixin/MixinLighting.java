package qouteall.imm_ptl.test.mixin;

import com.mojang.blaze3d.platform.Lighting;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.test.client.FrameTime;

@Mixin(Lighting.class)
public class MixinLighting {
    @ModifyArg(
        method = "updateLevel", at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/Lighting;updateBuffer(Lcom/mojang/blaze3d/platform/Lighting$Entry;Lorg/joml/Vector3fc;Lorg/joml/Vector3fc;)V"
        ), index = 1
    )
    private Vector3fc modifyFirstLight(Vector3fc direction) {
        return FrameTime.isLightingFlat ? new Vector3f(0, 1, 0) : direction;
    }
    
    @ModifyArg(
        method = "updateLevel", at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/Lighting;updateBuffer(Lcom/mojang/blaze3d/platform/Lighting$Entry;Lorg/joml/Vector3fc;Lorg/joml/Vector3fc;)V"
        ), index = 2
    )
    private Vector3fc modifySecondLight(Vector3fc direction) {
        return FrameTime.isLightingFlat ? new Vector3f(0, 1, 0) : direction;
    }
}
