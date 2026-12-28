package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.MyRenderHelper;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

@Mixin(SkyRenderer.class)
public class MixinSkyRenderer {
    @Shadow
    @Final
    private static int SKY_OCCLUDER_UBO_SIZE;
    
    @Unique
    private @Nullable GpuBufferSlice ip_skyOccluderInfo;
    
    /**
     * The sky should not be clipped by the clipping plane of the portal.
     * {@link qouteall.imm_ptl.core.render.FrontClipping}
     */
    @WrapMethod(method = "render")
    private void wrapRender(
        SkyRenderState state, RenderPass renderPass, Vector4f fogColor, Operation<Void> original
    ) {
        LayerRenderContext layerContext = LayerRenderContext.getCurrent();
        if (layerContext == null) {
            original.call(state, renderPass, fogColor);
            return;
        }
        
        GpuBufferSlice levelProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType projectionType = RenderSystem.getProjectionType();
        
        RenderSystem.setProjectionMatrix(layerContext.getSkyProjection(), projectionType);
        RenderSystem.bindDefaultUniforms(renderPass);
        
        original.call(state, renderPass, fogColor);
        
        RenderSystem.setProjectionMatrix(levelProjection, projectionType);
        RenderSystem.bindDefaultUniforms(renderPass);
    }
    
    // vanilla writes it into a buffer that can only be written once per frame
    @Inject(method = "prepare", at = @At("HEAD"), cancellable = true)
    private void onPrepare(SkyRenderState state, CallbackInfo ci) {
        if (!WorldRenderInfo.isRendering()) {
            return;
        }
        
        if (state.skybox == DimensionType.Skybox.OVERWORLD && state.hasSkyOccluder) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ip_skyOccluderInfo = MyRenderHelper.uploadUniform(
                    Std140Builder.onStack(stack, SKY_OCCLUDER_UBO_SIZE)
                        .putFloat(state.occluderStartAngle)
                        .putFloat(state.occluderEndAngle)
                        .get()
                );
            }
        }
        
        ci.cancel();
    }
    
    @WrapOperation(
        method = "renderSkyOccluder",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setUniform(Ljava/lang/String;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;)V"
        )
    )
    private void wrapSetSkyOccluderInfo(
        RenderPass instance, String name, GpuBuffer buffer, Operation<Void> original
    ) {
        if (WorldRenderInfo.isRendering() && ip_skyOccluderInfo != null) {
            instance.setUniform(name, ip_skyOccluderInfo);
        }
        else {
            original.call(instance, name, buffer);
        }
    }
    
    @WrapOperation(
        method = "isBelowMinY",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"
        )
    )
    private Vec3 wrapGetEyePosition(LocalPlayer instance, float partialTicks, Operation<Vec3> original) {
        if (WorldRenderInfo.isRendering()) {
            return WorldRenderInfo.getCameraPos();
        }
        return original.call(instance, partialTicks);
    }
}
