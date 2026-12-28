package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.MyRenderHelper;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;

import java.nio.ByteBuffer;

/**
 * Vanilla writes the fog parameters into a buffer that can only be written once per frame.
 */
@Mixin(FogRenderer.class)
public abstract class MixinFogRenderer {
    @Shadow
    @Final
    public static int FOG_UBO_SIZE;
    
    @Shadow
    private static boolean fogEnabled;
    
    @Shadow
    protected abstract void updateBuffer(
        ByteBuffer byteBuffer, int offset, Vector4f fogColor,
        float environmentalStart, float environmentalEnd,
        float renderDistanceStart, float renderDistanceEnd,
        float skyEnd, float endClouds
    );
    
    @Inject(
        method = "updateBuffer(Lnet/minecraft/client/renderer/fog/FogData;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onUpdateBuffer(FogData fog, CallbackInfo ci) {
        LayerRenderContext layerContext = LayerRenderContext.getCurrent();
        if (layerContext == null) {
            return;
        }
        
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer buffer = stack.malloc(FOG_UBO_SIZE);
            updateBuffer(
                buffer, 0, fog.color,
                fog.environmentalStart, fog.environmentalEnd,
                fog.renderDistanceStart, fog.renderDistanceEnd,
                fog.skyEnd, fog.cloudEnd
            );
            layerContext.fogBuffer = MyRenderHelper.uploadUniform(buffer.flip());
        }
        
        ci.cancel();
    }
    
    @Inject(method = "getBuffer", at = @At("HEAD"), cancellable = true)
    private void onGetBuffer(
        FogRenderer.FogMode mode, CallbackInfoReturnable<GpuBufferSlice> cir
    ) {
        if (mode == FogRenderer.FogMode.WORLD && fogEnabled) {
            LayerRenderContext layerContext = LayerRenderContext.getCurrent();
            if (layerContext != null && layerContext.fogBuffer != null) {
                cir.setReturnValue(layerContext.fogBuffer);
            }
        }
    }
}
