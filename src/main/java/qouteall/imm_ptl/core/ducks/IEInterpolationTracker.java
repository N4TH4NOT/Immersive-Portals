package qouteall.imm_ptl.core.ducks;

import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.UnaryOperator;

/** It contains the positions that were not yet sent to the clients */
public interface IEInterpolationTracker {
    void ip_transformSteps(UnaryOperator<Vec3> transformation);
    
    List<PositionStep> ip_getSteps();
    
    int ip_getTicksSinceLastStep();
    
    void ip_setSteps(List<PositionStep> steps, int ticksSinceLastStep);
}
