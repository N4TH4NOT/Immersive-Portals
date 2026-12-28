package qouteall.imm_ptl.core.compat.sodium_compatibility;

public interface IESodiumRenderSectionManager {
    SodiumNestedView.SectionManagerState ip_getState();
    
    void ip_setState(SodiumNestedView.SectionManagerState state);
    
    void ip_discardVisibilityInfo();
}
