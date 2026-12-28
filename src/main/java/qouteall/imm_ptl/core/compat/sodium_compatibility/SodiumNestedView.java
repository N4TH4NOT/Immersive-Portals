package qouteall.imm_ptl.core.compat.sodium_compatibility;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.DeferredTaskList;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.SectionTree;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.caffeinemc.mods.sodium.client.world.LevelRendererExtension;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.LevelRenderer;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import org.joml.Matrix4f;
import org.joml.Vector3d;

/**
 * Sodium keeps the data of the current view in {@link SodiumWorldRenderer} and the objects that it owns.
 * The view inside a portal is rendered in the middle of the rendering of the outer view.
 * If both views are in the same dimension, they use the same {@link SodiumWorldRenderer},
 * so the data of the outer view has to be put back afterwards.
 * <p>
 * Sodium determines the visible sections asynchronously and reuses the result in the following frames.
 * That does not work for the views inside portals, because the position of the camera is different for each of them.
 * These views find the visible sections synchronously by the frustum.
 */
@Environment(EnvType.CLIENT)
public class SodiumNestedView {
    private static @Nullable SodiumNestedView current = null;
    
    /**
     * In chunks.
     */
    public final int renderDistance;
    
    /**
     * Whether the {@link SodiumWorldRenderer} is also used by the outermost view or an outer view.
     * Then the built sections must not be uploaded or removed now, because the outer view has prepared
     * the draw commands of the translucent blocks. It will be done when the outer view sets up the terrain.
     */
    public final boolean isWorldRendererShared;
    
    private SodiumNestedView(int renderDistance, boolean isWorldRendererShared) {
        this.renderDistance = renderDistance;
        this.isWorldRendererShared = isWorldRendererShared;
    }
    
    /**
     * Whether the terrain is being set up for the first time in the current frame.
     */
    public static boolean isBeginningFrame = true;
    
    /**
     * @return null when rendering the outermost view.
     * Also null when Iris is rendering the shadow map, because Iris has separate data for it.
     */
    public static @Nullable SodiumNestedView getCurrent() {
        return IrisInterface.invoker.isRenderingShadowMap() ? null : current;
    }
    
    /**
     * @return {@link #isWorldRendererShared} of the current view, also when rendering its shadow map.
     */
    public static boolean isCurrentWorldRendererShared() {
        return current != null && current.isWorldRendererShared;
    }
    
    /**
     * @return The nesting depth of the current view. 0 for the outermost view and for the shadow map.
     */
    public static int getLayer() {
        return IrisInterface.invoker.isRenderingShadowMap() ? 0 : WorldRenderInfo.getRenderingLayer();
    }
    
    public static SodiumWorldRenderer getSodiumWorldRenderer(LevelRenderer levelRenderer) {
        return ((LevelRendererExtension) levelRenderer).sodium$getWorldRenderer();
    }
    
    /**
     * @return The action that puts the data of the outer view back.
     */
    public static Runnable begin(
        LevelRenderer levelRenderer, int renderDistance, boolean isWorldRendererShared
    ) {
        SodiumNestedView outerView = current;
        current = new SodiumNestedView(renderDistance, isWorldRendererShared);
        
        if (!isWorldRendererShared) {
            return () -> current = outerView;
        }
        
        LevelRendererExtension extension = (LevelRendererExtension) levelRenderer;
        IESodiumWorldRenderer worldRenderer = (IESodiumWorldRenderer) extension.sodium$getWorldRenderer();
        
        ChunkRenderMatrices matrices = extension.sodium$getMatrices();
        WorldRendererState state = worldRenderer.ip_getState();
        
        return () -> {
            worldRenderer.ip_setState(state);
            extension.sodium$setMatrices(matrices);
            current = outerView;
        };
    }
    
    public record WorldRendererState(
        @Nullable Vector3d lastCameraPos,
        double lastCameraPitch,
        double lastCameraYaw,
        FogParameters lastFogParameters,
        @Nullable Matrix4f cullMatrix,
        @Nullable UniformState uniformState,
        @Nullable SectionManagerState sectionManagerState
    ) {}
    
    public record UniformState(
        @Nullable GpuBufferSlice uniformData, boolean hasUpdatedThisFrame
    ) {}
    
    public record SectionManagerState(
        SortedRenderLists renderLists,
        @Nullable SectionTree renderTree,
        @Nullable DeferredTaskList taskLists,
        boolean @Nullable [] shouldDraw
    ) {}
}
