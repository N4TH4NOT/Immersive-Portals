package qouteall.imm_ptl.core.ducks;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

/** Implemented by {@link net.minecraft.client.multiplayer.ClientLevel} */
public interface IEPortalLitLevel {
    /**
     * The key is the section. The array is not modified after being put there, because it's used by many threads.
     * {@link qouteall.imm_ptl.core.render.lighting.PortalLighting}
     */
    Long2ObjectMap<byte[]> ip_getPortalLight();
    
    void ip_setPortalLight(Long2ObjectMap<byte[]> portalLight);
}
