package qouteall.imm_ptl.core.compat.mixin.iris;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.pipeline.programs.ShaderCreator;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisClipping;

/**
 * Add clipping to the shaders that render the world.
 */
@Mixin(value = ShaderCreator.class, remap = false)
public class MixinIrisShaderCreator {
    @ModifyArg(
        method = "create",
        at = @At(
            value = "INVOKE",
            target = "Lnet/irisshaders/iris/pipeline/transform/TransformPatcher;patchVanilla(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/gl/blending/AlphaTest;ZZZLnet/irisshaders/iris/gl/state/ShaderAttributeInputs;Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;Ljava/util/Set;)Ljava/util/Map;"
        ),
        index = 5
    )
    private static String modifyVanillaFragment(String source, @Local(argsOnly = true) ShaderKey shaderKey) {
        return ip_addClipping(source, shaderKey);
    }
    
    @ModifyArg(
        method = "create",
        at = @At(
            value = "INVOKE",
            target = "Lnet/irisshaders/iris/pipeline/transform/TransformPatcher;patchSodium(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/gl/blending/AlphaTest;Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;Ljava/util/Set;ZZ)Ljava/util/Map;"
        ),
        index = 5
    )
    private static String modifySodiumFragment(String source, @Local(argsOnly = true) ShaderKey shaderKey) {
        return ip_addClipping(source, shaderKey);
    }
    
    @ModifyExpressionValue(
        method = "createFallback",
        at = @At(
            value = "INVOKE",
            target = "Lnet/irisshaders/iris/pipeline/fallback/ShaderSynthesizer;fsh(Lnet/irisshaders/iris/gl/state/ShaderAttributeInputs;Lnet/irisshaders/iris/gl/state/FogMode;Lnet/irisshaders/iris/gl/blending/AlphaTest;ZZ)Ljava/lang/String;"
        )
    )
    private static String modifyFallbackFragment(String source, @Local(argsOnly = true) ShaderKey shaderKey) {
        return ip_addClipping(source, shaderKey);
    }
    
    @ModifyExpressionValue(
        method = "createSodiumFallback",
        at = @At(
            value = "INVOKE",
            target = "Lnet/irisshaders/iris/pipeline/fallback/ShaderSynthesizer;sodiumFsh(Z)Ljava/lang/String;"
        )
    )
    private static String modifySodiumFallbackFragment(
        String source, @Local(argsOnly = true) ShaderKey shaderKey
    ) {
        return ip_addClipping(source, shaderKey);
    }
    
    @Unique
    private static String ip_addClipping(String source, ShaderKey shaderKey) {
        if (shaderKey.isShadow()) {
            return source;
        }
        
        ProgramId program = shaderKey.getProgram();
        if (program == ProgramId.SkyBasic || program == ProgramId.SkyTextured
            || program == ProgramId.Hand || program == ProgramId.HandWater
        ) {
            return source;
        }
        
        return IrisClipping.addClippingToFragmentShader(source);
    }
}
