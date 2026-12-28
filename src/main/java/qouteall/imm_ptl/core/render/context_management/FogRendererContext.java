package qouteall.imm_ptl.core.render.context_management;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ClientWorldLoader;

import java.util.HashSet;
import java.util.Set;

/**
 * {@link FogRenderer} stores the fog environments in a static field.
 * {@link AtmosphericFogEnvironment} has the rain fog that gradually changes. It's related to the dimension.
 */
@SuppressWarnings("SpellCheckingInspection")
public class FogRendererContext {
    public float rainFogMultiplier = 0;
    
    public static StaticFieldsSwappingManager<FogRendererContext> swappingManager;
    
    private static final Set<ResourceKey<Level>> rainFogUpdatedDimensions = new HashSet<>();
    private static boolean isGettingFogColor = false;
    
    public static void init() {
        AtmosphericFogEnvironment atmosphericFog = getAtmosphericFogEnvironment();
        
        swappingManager = new StaticFieldsSwappingManager<>(
            context -> atmosphericFog.rainFogMultiplier = context.rainFogMultiplier,
            context -> context.rainFogMultiplier = atmosphericFog.rainFogMultiplier,
            false,
            FogRendererContext::new
        );
    }
    
    private static AtmosphericFogEnvironment getAtmosphericFogEnvironment() {
        for (FogEnvironment fogEnvironment : FogRenderer.FOG_ENVIRONMENTS) {
            if (fogEnvironment instanceof AtmosphericFogEnvironment atmosphericFogEnvironment) {
                return atmosphericFogEnvironment;
            }
        }
        throw new IllegalStateException("Cannot find the atmospheric fog environment");
    }
    
    public static void update() {
        rainFogUpdatedDimensions.clear();
        
        swappingManager.setOuterDimension(RenderStates.originalPlayerDimension);
        swappingManager.resetChecks();
        if (ClientWorldLoader.getIsInitialized()) {
            ClientWorldLoader.getClientWorlds().forEach(world -> {
                ResourceKey<Level> dimension = world.dimension();
                swappingManager.contextMap.computeIfAbsent(
                    dimension,
                    k -> new StaticFieldsSwappingManager.ContextRecord<>(
                        dimension,
                        new FogRendererContext(),
                        dimension != RenderStates.originalPlayerDimension
                    )
                );
            });
        }
    }
    
    /**
     * The rain fog changes in every fog setup.
     * One dimension can be rendered many times in one frame. It should only change once per frame.
     */
    public static boolean shouldUpdateRainFog(ClientLevel world) {
        return !isGettingFogColor && rainFogUpdatedDimensions.add(world.dimension());
    }
    
    public static Vec3 getFogColorOf(
        ClientLevel destWorld, Vec3 pos
    ) {
        Minecraft client = Minecraft.getInstance();
        ProfilerFiller profiler = Profiler.get();
        
        profiler.push("get_fog_color");
        
        ClientLevel oldWorld = client.level;
        
        ResourceKey<Level> newWorldKey = destWorld.dimension();
        
        swappingManager.contextMap.computeIfAbsent(
            newWorldKey,
            k -> new StaticFieldsSwappingManager.ContextRecord<>(
                k, new FogRendererContext(), true
            )
        );
        
        swappingManager.pushSwapping(newWorldKey);
        client.level = destWorld;
        
        Camera newCamera = new Camera();
        newCamera.setLevel(destWorld);
        newCamera.setPosition(pos);
        newCamera.setEntity(client.getCameraEntity());
        newCamera.fogType = FogType.NONE;
        newCamera.attributeProbe().tick(destWorld, pos);
        
        isGettingFogColor = true;
        
        try {
            FogData fogData = client.gameRenderer.fogRenderer.setupFog(
                newCamera,
                client.options.getEffectiveRenderDistance(),
                client.getDeltaTracker(),
                client.gameRenderer.bossOverlayWorldDarkening(RenderStates.getPartialTick()),
                destWorld,
                false
            );
            
            return new Vec3(fogData.color.x(), fogData.color.y(), fogData.color.z());
        }
        finally {
            isGettingFogColor = false;
            
            swappingManager.popSwapping();
            client.level = oldWorld;
            
            profiler.pop();
        }
    }
    
    public static void onPlayerTeleport(ResourceKey<Level> from, ResourceKey<Level> to) {
        swappingManager.updateOuterDimensionAndChangeContext(to);
    }
    
}
