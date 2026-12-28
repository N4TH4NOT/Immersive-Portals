package qouteall.imm_ptl.core.mixin.common.teleportation;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface IELivingEntity_Accessor {
    @Accessor("lerpYHeadRot")
    double ip_getLerpYHeadRot();
    
    @Accessor("lerpYHeadRot")
    void ip_setLerpYHeadRot(double value);
}
