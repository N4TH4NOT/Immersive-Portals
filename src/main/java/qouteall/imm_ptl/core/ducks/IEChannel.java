package qouteall.imm_ptl.core.ducks;

import qouteall.imm_ptl.core.teleportation.PointTransformation;

import java.util.List;

public interface IEChannel {
    int ip_getSource();
    
    void ip_transformPosition(List<PointTransformation> transformations);
}
