package qouteall.imm_ptl.core.ducks;

import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

/** Implemented by the class of Sodium that draws the blocks of sections. */
public interface IESodiumBlockRenderer {
    @Nullable PortalNeighbors ip_getPortalNeighbors();
    
    /** The same block will be drawn again with other neighbors. */
    void ip_beginPart();
}
