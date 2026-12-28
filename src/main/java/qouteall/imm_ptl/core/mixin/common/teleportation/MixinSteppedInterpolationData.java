package qouteall.imm_ptl.core.mixin.common.teleportation;

import net.minecraft.core.PositionAndRotation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.ducks.IETransformableInterpolation;
import qouteall.imm_ptl.core.teleportation.EntityPortalTransformation;

import java.util.List;

@Mixin(targets = "net.minecraft.world.entity.SteppedInterpolationHandler$InterpolationData")
public class MixinSteppedInterpolationData implements IETransformableInterpolation {
    // the elements are private objects that extend PositionAndRotation.Mutable
    @Shadow
    @Final
    private List<? extends PositionAndRotation.Mutable> remainingSteps;
    
    @Shadow
    @Final
    private PositionAndRotation.Mutable currentStepPosRot;
    
    @Override
    public void ip_transform(EntityPortalTransformation.Transformer transformer) {
        transformer.transform(currentStepPosRot);
        remainingSteps.forEach(transformer::transform);
    }
}
