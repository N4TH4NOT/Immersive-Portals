package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.model.light.data.ArrayLightDataCache;
import net.caffeinemc.mods.sodium.client.model.light.data.LightDataAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

/** The result for a position behind a portal depends on the side from which it's seen, so it can't be cached. */
@Mixin(value = ArrayLightDataCache.class, remap = false)
public abstract class MixinSodiumArrayLightDataCache extends LightDataAccess {
    @Inject(method = "get(III)I", at = @At("HEAD"), cancellable = true)
    private void onGet(int x, int y, int z, CallbackInfoReturnable<Integer> cir) {
        PortalNeighbors neighbors = IEPortalNeighborHolder.get(level);
        if (neighbors != null && neighbors.get(x, y, z) != null) {
            cir.setReturnValue(compute(x, y, z));
        }
    }
}
