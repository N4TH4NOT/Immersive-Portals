package qouteall.imm_ptl.core;

import qouteall.imm_ptl.core.render.PortalOcclusion;
import qouteall.imm_ptl.core.render.PortalArrival;
import qouteall.imm_ptl.core.render.CrossPortalViewRendering;
import qouteall.imm_ptl.core.teleportation.ClientEntityCrossing;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import qouteall.imm_ptl.core.collision.CollisionHelper;
import qouteall.imm_ptl.core.commands.ClientDebugCommand;
import qouteall.imm_ptl.core.compat.IPFlywheelCompat;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import qouteall.imm_ptl.core.miscellaneous.DubiousThings;
import qouteall.imm_ptl.core.miscellaneous.GcMonitor;
import qouteall.imm_ptl.core.network.ImmPtlNetworkConfig;
import qouteall.imm_ptl.core.network.ImmPtlNetworking;
import qouteall.imm_ptl.core.platform_specific.IPConfig;
import qouteall.imm_ptl.core.platform_specific.O_O;
import qouteall.imm_ptl.core.render.context_management.FogRendererContext;
import qouteall.imm_ptl.core.portal.animation.ClientPortalAnimationManagement;
import qouteall.imm_ptl.core.portal.animation.StableClientTimer;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.ForceMainThreadRebuild;
import qouteall.imm_ptl.core.render.GuiPortalRendering;
import qouteall.imm_ptl.core.render.ImmPtlViewArea;
import qouteall.imm_ptl.core.render.DestinationPreparation;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;
import qouteall.imm_ptl.core.render.lighting.ViewShading;
import qouteall.imm_ptl.core.render.particle.PortalParticles;
import qouteall.imm_ptl.core.compat.dynamic_lights_compatibility.PortalDynamicLights;
import qouteall.imm_ptl.core.render.VisibleSectionDiscovery;
import qouteall.imm_ptl.core.render.context_management.CloudContext;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;
import qouteall.imm_ptl.core.render.ImmPtlDebugScreenEntry;
import qouteall.imm_ptl.core.render.renderer.RendererUsingFrameBuffer;
import qouteall.imm_ptl.core.render.renderer.RendererUsingLayers;
import qouteall.imm_ptl.core.teleportation.ClientTeleportationManager;
import qouteall.q_misc_util.dimension.DimensionIntId;
import qouteall.q_misc_util.my_util.MyTaskList;

public class IPModMainClient {
    
    private static void showNvidiaVideoCardWarning() {
        IPGlobal.CLIENT_TASK_LIST.addTask(MyTaskList.withDelayCondition(
            () -> Minecraft.getInstance().level == null,
            MyTaskList.oneShotTask(() -> {
                if (IPMcHelper.isNvidiaVideocard()) {
                    if (!SodiumInterface.invoker.isSodiumPresent()) {
                        CHelper.printChat(
                            Component.translatable("imm_ptl.nvidia_warning")
                                .withStyle(ChatFormatting.RED)
                                .append(McHelper.getLinkText("https://github.com/CaffeineMC/sodium-fabric/issues/1486"))
                        );
                    }
                }
            })
        ));
    }
    
    private static void showQuiltWarning() {
        IPGlobal.CLIENT_TASK_LIST.addTask(MyTaskList.withDelayCondition(
            () -> Minecraft.getInstance().level == null,
            MyTaskList.oneShotTask(() -> {
                if (O_O.isQuilt()) {
                    if (IPConfig.getConfig().shouldDisplayWarning("quilt")) {
                        CHelper.printChat(
                            Component.translatable("imm_ptl.quilt_warning")
                                .append(IPMcHelper.getDisableWarningText("quilt"))
                        );
                    }
                }
            })
        ));
    }
    
    public static void init() {
        ClientWorldLoader.init();
        
        ClientTeleportationManager.init();
        
        Minecraft.getInstance().execute(() -> {
            IPCGlobal.rendererUsingLayers = new RendererUsingLayers();
            IPCGlobal.rendererUsingFrameBuffer = new RendererUsingFrameBuffer();
            
            IPCGlobal.renderer = IPCGlobal.rendererUsingLayers;
        });
        
        DubiousThings.init();
        
        CrossPortalEntityRenderer.init();
        CrossPortalViewRendering.init();
        
        ClientEntityCrossing.init();
        CrossPortalSound.init();
        
        CollisionHelper.initClient();
        
        FogRendererContext.init();
        
        CloudContext.init();
        
        LayerRenderContext.init();
        
        ImmPtlDebugScreenEntry.init();
        
        GcMonitor.initClient();
        
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            ClientDebugCommand.register(dispatcher);
        });
        
//        showIntelVideoCardWarning();
        
        showNvidiaVideoCardWarning();
        
        showQuiltWarning();
        
        StableClientTimer.init();
        
        ClientPortalAnimationManagement.init();
        
        VisibleSectionDiscovery.init();
        
        DestinationPreparation.init();
        PortalArrival.init();
        PortalOcclusion.init();
        
        PortalLighting.init();
        
        ViewShading.init();
        
        PortalParticles.init();
        
        if (FabricLoader.getInstance().isModLoaded("lambdynlights")) {
            PortalDynamicLights.init();
        }
        
        ImmPtlViewArea.init();
        
        IPFlywheelCompat.init();
    
        GuiPortalRendering._init();
        
        ImmPtlNetworking.initClient();
        ImmPtlNetworkConfig.initClient();
        
        ForceMainThreadRebuild.init();
        
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> {
            IPGlobal.CLIENT_TASK_LIST.forceClearTasks();
        });
        
        DimensionIntId.initClient();
    }
    
}
