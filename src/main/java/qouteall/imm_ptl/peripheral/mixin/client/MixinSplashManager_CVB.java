package qouteall.imm_ptl.peripheral.mixin.client;

import net.minecraft.client.resources.SplashManager;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(SplashManager.class)
public abstract class MixinSplashManager_CVB {
    @Shadow
    private List<Component> splashes;
    
    @Shadow
    private static Component literalSplash(String text) {
        throw new RuntimeException();
    }
    
    @Inject(method = "apply(Ljava/util/List;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("RETURN"))
    private void onApply(CallbackInfo ci) {
        // the vanilla list is immutable
        List<Component> newSplashes = new ArrayList<>(splashes);
        if (newSplashes.remove(literalSplash("Euclidian!"))) {
            newSplashes.add(literalSplash("Non-Euclidian!"));
        }
        if (newSplashes.remove(literalSplash("Slow acting portals!"))) {
            newSplashes.add(literalSplash("Fast acting portals!"));
            newSplashes.add(literalSplash("Immersive Portals!"));
        }
        splashes = newSplashes;
    }
}
