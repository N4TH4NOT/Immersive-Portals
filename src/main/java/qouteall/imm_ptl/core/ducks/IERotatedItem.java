package qouteall.imm_ptl.core.ducks;

/** Implemented by item entities and their render states. */
public interface IERotatedItem {
    /** In radians. It's added to the spinning of the displayed item. */
    float ip_getAdditionalSpin();
    
    void ip_setAdditionalSpin(float spin);
}
