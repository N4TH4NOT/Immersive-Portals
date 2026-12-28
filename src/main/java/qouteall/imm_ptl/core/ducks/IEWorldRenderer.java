package qouteall.imm_ptl.core.ducks;

public interface IEWorldRenderer {
    /**
     * Compile the sections whose compiling was requested while rendering the world inside portals.
     */
    void ip_compileDeferredSections();
    
    /**
     * It should be called when the extracted state is not going to be rendered.
     * It does the things that vanilla does along with the rendering.
     */
    void ip_updateWithoutRendering();
}
