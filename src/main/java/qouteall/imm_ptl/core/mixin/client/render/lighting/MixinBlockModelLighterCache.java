package qouteall.imm_ptl.core.mixin.client.render.lighting;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

/** The result for a position behind a portal depends on the side from which it's seen, so it can't be cached. */
@Mixin(targets = "net.minecraft.client.renderer.block.BlockModelLighter$Cache")
public class MixinBlockModelLighterCache {
    @Inject(method = "getLightCoords", at = @At("HEAD"), cancellable = true)
    private void onGetLightCoords(
        BlockState state, BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Integer> cir
    ) {
        if (ip_isOnOtherSide(level, pos)) {
            cir.setReturnValue(LightCoordsUtil.getLightCoords(
                LightCoordsUtil.BrightnessGetter.DEFAULT, level, state, pos
            ));
        }
    }
    
    @Inject(method = "getShadeBrightness", at = @At("HEAD"), cancellable = true)
    private void onGetShadeBrightness(
        BlockState state, BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Float> cir
    ) {
        if (ip_isOnOtherSide(level, pos)) {
            cir.setReturnValue(state.getShadeBrightness(level, pos));
        }
    }
    
    @Unique
    private static boolean ip_isOnOtherSide(BlockAndTintGetter level, BlockPos pos) {
        PortalNeighbors neighbors = IEPortalNeighborHolder.get(level);
        return neighbors != null && neighbors.get(pos.getX(), pos.getY(), pos.getZ()) != null;
    }
}
