package qouteall.imm_ptl.core.ducks;

import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

/** Implemented by the views of the blocks that are used when building the meshes of sections. */
public interface IEPortalNeighborHolder {
    @Nullable PortalNeighbors ip_getPortalNeighbors();
    
    void ip_setPortalNeighbors(@Nullable PortalNeighbors neighbors);
    
    /** Null if it's not known */
    default @Nullable ClientLevel ip_getClientLevel() {
        return null;
    }
    
    static @Nullable PortalNeighbors get(Object view) {
        return view instanceof IEPortalNeighborHolder holder ? holder.ip_getPortalNeighbors() : null;
    }
}
