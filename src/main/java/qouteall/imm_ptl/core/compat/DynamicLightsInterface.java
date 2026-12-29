package qouteall.imm_ptl.core.compat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.List;

/** For mods that let entities emit light */
public class DynamicLightsInterface {
    public static Invoker invoker = new Invoker();
    
    /**
     * The light sources on the side of the viewer also shine on what is seen through a portal that only works in one
     * direction. The light is not in the meshes of the sections, because without looking through the portal
     * nothing at the destination may tell that there is a light.
     */
    public interface ViewLights {
        /** @return the additional light in that view, between 0 and 15 */
        double getLevel(BlockPos pos);
        
        /** @return whether the additional light can change how that block looks */
        boolean canReach(BlockPos pos);
        
        /** @return the blocks that the additional light can reach, or null if there is no such light */
        @Nullable AABB getBox();
        
        /** @return true if the meshes of the sections will soon contain the light */
        boolean isTemporary();
        
        /** @return whether a mesh that was created for the other one can still be used */
        boolean isSimilarTo(ViewLights other);
    }
    
    public static class Invoker {
        /** @return the block light that an entity gets when it's displayed in that place */
        public int getBlockLight(Entity entity, ClientLevel level, BlockPos pos, int blockLight) {
            return blockLight;
        }
        
        /** @param portals the portals that the view goes through, beginning with the one that is near the player */
        public @Nullable ViewLights getViewLights(List<Portal> portals) {
            return null;
        }
        
        /** Call it after the player moved to the other side. */
        public void onPlayerTeleported(Portal portal) {}
    }
}
