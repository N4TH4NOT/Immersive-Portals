package qouteall.imm_ptl.core.compat.mixin.iris;

import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.MatrixUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisClipping;

@Mixin(value = MatrixUniforms.class, remap = false)
public class MixinIrisMatrixUniforms {
    // Iris updates it before rendering each view
    @Inject(method = "addMatrixUniforms", at = @At("RETURN"))
    private static void onAddMatrixUniforms(
        UniformHolder uniforms, PackDirectives directives, CallbackInfo ci
    ) {
        uniforms.uniform4f(
            UniformUpdateFrequency.PER_FRAME, IrisClipping.UNIFORM_NAME,
            IrisClipping::getClippingEquationUniform
        );
    }
}
