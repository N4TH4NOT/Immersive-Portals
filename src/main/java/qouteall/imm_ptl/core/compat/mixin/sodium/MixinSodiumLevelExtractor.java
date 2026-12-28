package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

// it has to be applied after the mixin of Sodium
@Mixin(value = LevelExtractor.class, priority = 1500)
public class MixinSodiumLevelExtractor {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;
    
    /**
     * Sodium assumes that there is only one level renderer. With ImmPtl there is one for each dimension.
     */
    @Dynamic("Added by Sodium")
    @ModifyExpressionValue(
        method = "checkRenderer",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;levelRenderer:Lnet/minecraft/client/renderer/LevelRenderer;"
        ),
        remap = false
    )
    private LevelRenderer modifyLevelRenderer(LevelRenderer original) {
        return levelRenderer;
    }
}
