package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.context_management.CloudContext;

import java.util.Optional;

// Vanilla has only one cloud renderer. Only that one is registered as a resource reload listener.
@Mixin(CloudRenderer.class)
public class MixinCloudRenderer {
    @Shadow
    private CloudRenderer.@Nullable TextureData texture;
    
    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        CloudContext.updateTexture((CloudRenderer) (Object) this);
    }
    
    @Inject(
        method = "apply(Ljava/util/Optional;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
        at = @At("TAIL")
    )
    private void onApply(
        Optional<CloudRenderer.TextureData> preparations,
        ResourceManager manager, ProfilerFiller profiler, CallbackInfo ci
    ) {
        CloudContext.onCloudTextureLoaded(texture);
    }
}
