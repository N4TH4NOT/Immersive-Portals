package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumUniformBufferManager;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumNestedView;

@Mixin(value = UniformBufferManager.class, remap = false)
public class MixinSodiumUniformBufferManager implements IESodiumUniformBufferManager {
    @Shadow
    private GpuBufferSlice uniformData;
    
    @Shadow
    private boolean hasUpdatedThisFrame;
    
    @Override
    public SodiumNestedView.UniformState ip_getState() {
        return new SodiumNestedView.UniformState(uniformData, hasUpdatedThisFrame);
    }
    
    @Override
    public void ip_setState(SodiumNestedView.UniformState state) {
        uniformData = state.uniformData();
        hasUpdatedThisFrame = state.hasUpdatedThisFrame();
    }
}
