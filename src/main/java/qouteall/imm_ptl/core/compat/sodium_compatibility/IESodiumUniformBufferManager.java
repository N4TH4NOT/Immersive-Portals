package qouteall.imm_ptl.core.compat.sodium_compatibility;

public interface IESodiumUniformBufferManager {
    SodiumNestedView.UniformState ip_getState();
    
    void ip_setState(SodiumNestedView.UniformState state);
}
