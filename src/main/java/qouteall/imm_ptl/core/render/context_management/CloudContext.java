package qouteall.imm_ptl.core.render.context_management;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.q_misc_util.Helper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * {@link CloudRenderer} rebuilds the cloud mesh when the camera moves into another cloud cell.
 * Its buffers can only be written once per frame.
 * So every view inside portal has its own cloud renderer.
 */
@Environment(EnvType.CLIENT)
public class CloudContext {
    private static final int maxContextNum = 15;
    
    //keys
    public final ResourceKey<Level> dimension;
    public final List<UUID> renderingDescription;
    
    public final CloudRenderer cloudRenderer = new CloudRenderer();
    
    private boolean isUsedInThisFrame = false;
    
    /**
     * The least recently used one is the first
     */
    public static final ArrayList<CloudContext> contexts = new ArrayList<>();
    
    /**
     * Only the cloud renderer that is registered as resource reload listener loads the texture.
     */
    private static CloudRenderer.@Nullable TextureData cloudTexture = null;
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(CloudContext::cleanup);
        ClientWorldLoader.CLIENT_DIMENSION_DYNAMIC_REMOVE_EVENT.register(dim -> cleanup());
    }
    
    private CloudContext(ResourceKey<Level> dimension, List<UUID> renderingDescription) {
        this.dimension = dimension;
        this.renderingDescription = renderingDescription;
    }
    
    private static void cleanup() {
        for (CloudContext context : contexts) {
            context.dispose();
        }
        contexts.clear();
    }
    
    public void dispose() {
        cloudRenderer.close();
    }
    
    /**
     * Each cloud renderer will not be used twice in one frame.
     */
    public static CloudRenderer findOrCreateCloudRenderer(
        ResourceKey<Level> dimension, List<UUID> renderingDescription
    ) {
        int i = Helper.indexOf(contexts, c ->
            !c.isUsedInThisFrame &&
                c.dimension == dimension &&
                c.renderingDescription.equals(renderingDescription)
        );
        
        CloudContext context = i == -1 ?
            new CloudContext(dimension, renderingDescription) : contexts.remove(i);
        
        context.isUsedInThisFrame = true;
        contexts.add(context);
        
        return context.cloudRenderer;
    }
    
    public static void endFrame() {
        for (CloudContext context : contexts) {
            if (context.isUsedInThisFrame) {
                context.isUsedInThisFrame = false;
                context.cloudRenderer.endFrame();
            }
        }
        
        while (contexts.size() > maxContextNum) {
            contexts.remove(0).dispose();
        }
    }
    
    public static void onCloudTextureLoaded(CloudRenderer.@Nullable TextureData newTexture) {
        cloudTexture = newTexture;
        
        for (CloudContext context : contexts) {
            updateTexture(context.cloudRenderer);
        }
        
        if (ClientWorldLoader.getIsInitialized()) {
            for (LevelRenderer levelRenderer : ClientWorldLoader.WORLD_RENDERER_MAP.values()) {
                updateTexture(levelRenderer.cloudRenderer());
            }
        }
    }
    
    public static void updateTexture(CloudRenderer cloudRenderer) {
        cloudRenderer.texture = cloudTexture;
        cloudRenderer.markForRebuild();
    }
}
