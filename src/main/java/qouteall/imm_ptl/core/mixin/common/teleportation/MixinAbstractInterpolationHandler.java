package qouteall.imm_ptl.core.mixin.common.teleportation;

import net.minecraft.core.PositionAndRotation;
import net.minecraft.world.entity.AbstractInterpolationHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.ducks.IETransformableInterpolation;
import qouteall.imm_ptl.core.teleportation.EntityPortalTransformation;

@Mixin(AbstractInterpolationHandler.class)
public abstract class MixinAbstractInterpolationHandler implements IETransformableInterpolation {
    @Shadow
    @Final
    protected PositionAndRotation.Mutable lastPositionAndRotation;
    
    @Shadow
    protected abstract PositionAndRotation.Mutable interpolationData();
    
    @Override
    public void ip_transform(EntityPortalTransformation.Transformer transformer) {
        transformer.transform(lastPositionAndRotation);
        PositionAndRotation.Mutable data = interpolationData();
        transformer.transform(data);
        if (data instanceof IETransformableInterpolation steps) {
            steps.ip_transform(transformer);
        }
    }
}
