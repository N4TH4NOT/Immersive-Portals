package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.sugar.Local;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/** {@link ViewShading} */
@Mixin(ShaderManager.class)
public class MixinShaderManager {
    @ModifyExpressionValue(
        method = {"loadShader", "loadInclude"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/resources/Resource;readAllAsString()Ljava/lang/String;")
    )
    private static String modifySource(String original, @Local(argsOnly = true) Identifier location) {
        return ViewShading.modifyShader(location, original);
    }
}
