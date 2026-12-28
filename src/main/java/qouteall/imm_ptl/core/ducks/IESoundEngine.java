package qouteall.imm_ptl.core.ducks;

import qouteall.imm_ptl.core.teleportation.PointTransformation;

import java.util.List;

public interface IESoundEngine {
    /** Finds the positions of all sounds again. */
    void ip_updatePositions();
    
    /** Moves the sounds that are being played in the same way as the listener. */
    void ip_transformPositions(List<PointTransformation> transformations);
}
