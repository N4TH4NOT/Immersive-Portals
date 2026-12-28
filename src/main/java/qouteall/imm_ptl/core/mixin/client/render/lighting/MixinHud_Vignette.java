package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The border of the picture is darker in dark places. */
@Mixin(Hud.class)
public class MixinHud_Vignette {
    @ModifyExpressionValue(
        method = "updateVignetteBrightness",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxLocalRawBrightness(Lnet/minecraft/core/BlockPos;)I")
    )
    private int modifyBrightness(int original, Entity camera, @Local BlockPos pos) {
        if (camera.level() instanceof ClientLevel level) {
            return Math.max(original, Math.max(
                level.getBrightness(LightLayer.BLOCK, pos),
                level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken()
            ));
        }
        return original;
    }
}
