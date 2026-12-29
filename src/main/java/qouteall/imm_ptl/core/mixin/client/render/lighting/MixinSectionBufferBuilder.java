package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.SectionBufferBuilder;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/** {@link ViewShading} */
@Mixin(SectionBufferBuilder.class)
public class MixinSectionBufferBuilder {
    /** The position only uses 24 bits. */
    @ModifyArg(
        method = "addQuad(Lnet/minecraft/client/resources/model/geometry/BakedQuad;FFFIIJ)V",
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/system/MemoryUtil;memPutInt(JI)V", ordinal = 0), index = 1
    )
    private int modifyPosition(int position, @Local(argsOnly = true) BakedQuad quad) {
        // fluids don't have it
        BakedQuad.MaterialInfo material = quad.materialInfo();
        return position | ViewShading.encodeFace(
            material == null ? null : material.shadeDirectionOverride(), quad.direction()
        ) << 24;
    }
}
