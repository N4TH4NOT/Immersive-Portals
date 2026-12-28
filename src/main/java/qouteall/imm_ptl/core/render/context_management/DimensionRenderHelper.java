package qouteall.imm_ptl.core.render.context_management;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.world.level.Level;
import qouteall.q_misc_util.Helper;

public class DimensionRenderHelper {
    private static final Minecraft client = Minecraft.getInstance();
    public final Level world;
    
    public final Lightmap lightmapTexture;
    public final LightmapRenderStateExtractor lightmapRenderStateExtractor;
    private final LightmapRenderState lightmapRenderState = new LightmapRenderState();
    
    public DimensionRenderHelper(Level world) {
        this.world = world;
        
        if (client.level == world) {
            lightmapTexture = client.gameRenderer.lightmap;
            lightmapRenderStateExtractor = client.gameRenderer.lightmapRenderStateExtractor;
        }
        else {
            lightmapTexture = new Lightmap();
            lightmapRenderStateExtractor = new LightmapRenderStateExtractor(client.gameRenderer, client);
            // it should be rendered before the next tick
            lightmapRenderStateExtractor.tick();
            Helper.log("Created lightmap texture for " + world.dimension().identifier());
        }
    }
    
    /**
     * Vanilla updates the lightmap of the dimension that the player is in.
     */
    private boolean isManagedByVanilla() {
        return lightmapRenderStateExtractor == client.gameRenderer.lightmapRenderStateExtractor;
    }
    
    public void tick() {
        if (!isManagedByVanilla()) {
            lightmapRenderStateExtractor.tick();
        }
    }
    
    /**
     * It needs to be called when {@link Minecraft#level} and the main camera are switched.
     * It does not render more than once per tick.
     */
    public void updateLightmapForPortalRendering() {
        if (!isManagedByVanilla()) {
            // same as {@link net.minecraft.client.renderer.GameRenderer#extract}
            lightmapRenderStateExtractor.extract(lightmapRenderState, 1.0F);
            lightmapTexture.render(lightmapRenderState);
        }
    }
    
    /**
     * It needs to be called when the player goes to this dimension.
     */
    public void letVanillaManageLightmap() {
        client.gameRenderer.lightmap = lightmapTexture;
        client.gameRenderer.lightmapRenderStateExtractor = lightmapRenderStateExtractor;
    }
    
    public void cleanUp() {
        if (!isManagedByVanilla()) {
            lightmapTexture.close();
        }
    }
    
}
