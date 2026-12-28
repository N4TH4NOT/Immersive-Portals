package qouteall.imm_ptl.core.mixin.common.teleportation;

import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.entity.SteppedInterpolationTracker;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.ducks.IEInterpolationTracker;

import java.util.List;
import java.util.function.UnaryOperator;

@Mixin(SteppedInterpolationTracker.class)
public class MixinSteppedInterpolationTracker implements IEInterpolationTracker {
    @Shadow
    @Final
    private List<PositionStep> trackedSteps;
    
    @Shadow
    private int ticksSinceLastStep;
    
    @Override
    public void ip_transformSteps(UnaryOperator<Vec3> transformation) {
        trackedSteps.replaceAll(step -> new PositionStep(transformation.apply(step.position()), step.tickOffset()));
    }
    
    @Override
    public List<PositionStep> ip_getSteps() {
        return trackedSteps;
    }
    
    @Override
    public int ip_getTicksSinceLastStep() {
        return ticksSinceLastStep;
    }
    
    @Override
    public void ip_setSteps(List<PositionStep> steps, int newTicksSinceLastStep) {
        trackedSteps.clear();
        trackedSteps.addAll(steps);
        ticksSinceLastStep = newTicksSinceLastStep;
    }
}
