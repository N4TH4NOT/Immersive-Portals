package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.SectionBufferBuilder;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/**
 * Indigo adds its own method for the quads of blocks. It does not exist if there is another renderer, such as Sodium.
 * The priority is higher than the one of Indigo, so it's applied after it.
 */
@Mixin(value = SectionBufferBuilder.class, priority = 1100)
public class MixinSectionBufferBuilder_Indigo {
    @ModifyArg(
        method = "addQuad(Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/QuadView;FFFIIJ)V",
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/system/MemoryUtil;memPutInt(JI)V", ordinal = 0), index = 1,
        require = 0
    )
    private int modifyPosition(int position, @Local(argsOnly = true) QuadView quad) {
        return position | ViewShading.encodeFace(quad.shadeDirectionOverride(), quad.lightFace()) << 24;
    }
}
