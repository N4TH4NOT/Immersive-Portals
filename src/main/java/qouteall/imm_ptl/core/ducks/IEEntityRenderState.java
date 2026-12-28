package qouteall.imm_ptl.core.ducks;

import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;

public interface IEEntityRenderState {
    /**
     * @return Null if the entity does not cross a portal.
     */
    @Nullable CrossPortalEntityRenderer.CrossingInfo ip_getCrossingInfo();
    
    void ip_setCrossingInfo(@Nullable CrossPortalEntityRenderer.CrossingInfo arg);
}
