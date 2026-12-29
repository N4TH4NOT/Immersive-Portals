package qouteall.imm_ptl.core.compat.sodium_compatibility;

import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkStatus;
import net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTrackerHolder;
import net.caffeinemc.mods.sodium.client.util.GameRendererStorage;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

@Environment(EnvType.CLIENT)
public class SodiumInterface {
    public static class Invoker {
        public boolean isSodiumPresent() {
            return false;
        }
        
        /**
         * It's called before rendering the world inside portal.
         *
         * @param isWorldRendererShared Whether the outermost view or an outer view is in the same dimension
         * @return The action to run after rendering the world inside portal
         */
        public Runnable beginNestedView(
            LevelRenderer worldRenderer, int renderDistance, boolean isWorldRendererShared
        ) {
            return () -> {};
        }
        
        /**
         * It's called when the projection of the current view is determined.
         */
        public void setProjectionMatrix(GameRenderer gameRenderer, Matrix4fc projection) {
        
        }
        
        /**
         * It's called after the player being teleported and before rendering.
         */
        public void onCameraTeleported(LevelRenderer worldRenderer) {
        
        }
        
        /**
         * Vanilla does not end the frame of the world renderers of the other dimensions.
         */
        public void endFrame(LevelRenderer worldRenderer) {
        
        }
        
        public void markSpriteActive(TextureAtlasSprite sprite) {
        
        }
        
        public void onClientChunkLoaded(ClientLevel world, int chunkX, int chunkZ) {
        
        }
        
        /** Some sections that were not allowed to be built before can be built now. */
        public void onSectionsReleased(LevelRenderer worldRenderer) {
        
        }
        
        public void onClientChunkUnloaded(ClientLevel world, int chunkX, int chunkZ) {
        
        }
    }
    
    public static Invoker invoker = new Invoker();
    
    public static class OnSodiumPresent extends Invoker {
        @Override
        public boolean isSodiumPresent() {
            return true;
        }
        
        @Override
        public Runnable beginNestedView(
            LevelRenderer worldRenderer, int renderDistance, boolean isWorldRendererShared
        ) {
            return SodiumNestedView.begin(worldRenderer, renderDistance, isWorldRendererShared);
        }
        
        // The projection contains the clipping plane.
        // Sodium may have copied the projection before it was applied.
        // The depth of the terrain has to be consistent with the depth of other things.
        @Override
        public void setProjectionMatrix(GameRenderer gameRenderer, Matrix4fc projection) {
            ((Matrix4f) ((GameRendererStorage) gameRenderer).sodium$getProjectionMatrix()).set(projection);
        }
        
        @Override
        public void onCameraTeleported(LevelRenderer worldRenderer) {
            ((IESodiumWorldRenderer) SodiumNestedView.getSodiumWorldRenderer(worldRenderer))
                .ip_onCameraTeleported();
        }
        
        @Override
        public void endFrame(LevelRenderer worldRenderer) {
            SodiumNestedView.getSodiumWorldRenderer(worldRenderer).endFrame();
        }
        
        @Override
        public void markSpriteActive(TextureAtlasSprite sprite) {
            SpriteUtil.INSTANCE.markSpriteActive(sprite);
        }
        
        @Override
        public void onSectionsReleased(LevelRenderer worldRenderer) {
            ((IESodiumWorldRenderer) SodiumNestedView.getSodiumWorldRenderer(worldRenderer)).ip_requestGraphUpdate();
        }
        
        @Override
        public void onClientChunkLoaded(ClientLevel world, int chunkX, int chunkZ) {
            ChunkTrackerHolder.get(world)
                .onChunkStatusAdded(chunkX, chunkZ, ChunkStatus.FLAG_HAS_BLOCK_DATA);
        }
        
        @Override
        public void onClientChunkUnloaded(ClientLevel world, int chunkX, int chunkZ) {
            ChunkTrackerHolder.get(world)
                .onChunkStatusRemoved(chunkX, chunkZ, ChunkStatus.FLAG_HAS_BLOCK_DATA);
        }
    }
    
}
