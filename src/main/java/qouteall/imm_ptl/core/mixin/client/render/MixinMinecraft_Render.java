package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.portal.animation.ClientPortalAnimationManagement;
import qouteall.imm_ptl.core.portal.animation.StableClientTimer;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.imm_ptl.core.teleportation.ClientTeleportationManager;

@Mixin(Minecraft.class)
public abstract class MixinMinecraft_Render {
    @Shadow
    public @Nullable ClientLevel level;
    
    @Shadow
    @Final
    public LevelExtractor levelExtractor;
    
    @Shadow
    public abstract DeltaTracker getDeltaTracker();
    
    // it's before updating the light of the world and the camera
    @Inject(
        method = "renderFrame",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;isGameLoadFinished()Z"
        )
    )
    private void onFarBeforeRendering(boolean advanceGameTime, CallbackInfo ci) {
        ProfilerFiller profiler = Profiler.get();
        
        profiler.push("ip_pre_total_render");
        IPGlobal.PRE_TOTAL_RENDER_TASK_LIST.processTasks();
        profiler.pop();
        
        if (level == null) {
            return;
        }
        
        // when switching to another level or screen, it will render without rendering the level
        if (!advanceGameTime) {
            return;
        }
        
        profiler.push("ip_pre_render");
        // Note do not use delta tick. use partial tick.
        float partialTick = getDeltaTracker().getGameTimeDeltaPartialTick(true);
        RenderStates.updatePreRenderInfo(partialTick);
        StableClientTimer.update(level.getGameTime(), partialTick);
        ClientPortalAnimationManagement.update(); // must update before teleportation
        
        LevelExtractor oldLevelExtractor = levelExtractor;
        ClientTeleportationManager.manageTeleportation(false);
        if (levelExtractor != oldLevelExtractor) {
            // the gizmos of this frame should be collected by the level extractor of the new dimension
            // the old collector will be put back when the vanilla temporary collection closes
            levelExtractor.collectPerFrameMainThreadGizmos();
        }
        
        IPGlobal.PRE_GAME_RENDER_EVENT.invoker().run();
        profiler.pop();
        
        RenderStates.frameIndex++;
    }
    
    // avoid render glowing entities when rendering portal
    @Inject(
        method = "shouldEntityAppearGlowing",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onShouldEntityAppearGlowing(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (WorldRenderInfo.isRendering()) {
            cir.setReturnValue(false);
        }
    }
}
