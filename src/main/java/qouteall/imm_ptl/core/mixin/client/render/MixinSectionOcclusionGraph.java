package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IESectionOcclusionGraph;

@Mixin(SectionOcclusionGraph.class)
public class MixinSectionOcclusionGraph implements IESectionOcclusionGraph {
    
    @Unique
    private volatile @Nullable LevelRenderer ip_owner;
    
    @Override
    public void ip_setOwner(LevelRenderer levelRenderer) {
        ip_owner = levelRenderer;
    }
    
    // vanilla assumes that there is only one level renderer
    @WrapOperation(
        method = "schedulePropagationFrom",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;levelRenderer:Lnet/minecraft/client/renderer/LevelRenderer;"
        )
    )
    private LevelRenderer wrapGetLevelRenderer(Minecraft instance, Operation<LevelRenderer> original) {
        LevelRenderer owner = ip_owner;
        return owner != null ? owner : original.call(instance);
    }
    
    /**
     * It's called in the section building threads.
     * The level renderer of another dimension may be disposed at the same time.
     */
    @Inject(method = "schedulePropagationFrom", at = @At("HEAD"), cancellable = true)
    private void onSchedulePropagationFrom(
        SectionRenderDispatcher.RenderSection section, CallbackInfo ci
    ) {
        if (((SectionOcclusionGraph) (Object) this).currentGraph.get() == null) {
            ci.cancel();
        }
    }
}
