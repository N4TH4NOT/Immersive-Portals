package qouteall.imm_ptl.core.compat.sodium_compatibility;

public interface IESodiumWorldRenderer {
    SodiumNestedView.WorldRendererState ip_getState();
    
    void ip_setState(SodiumNestedView.WorldRendererState state);
    
    /**
     * @return true if it's the first time that it's called for this world renderer in the current frame.
     */
    boolean ip_beginFrameIfNeeded();
    
    void ip_onCameraTeleported();
    
    void ip_requestGraphUpdate();
}
