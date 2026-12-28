package qouteall.imm_ptl.core.compat.mixin.presence_footsteps;

import eu.ha3.presencefootsteps.sound.generator.MotionTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MotionTracker.class, remap = false)
public interface IEPresenceFootstepsMotionTracker {
    @Accessor("lastX")
    double ip_getLastX();
    
    @Accessor("lastX")
    void ip_setLastX(double value);
    
    @Accessor("lastY")
    double ip_getLastY();
    
    @Accessor("lastY")
    void ip_setLastY(double value);
    
    @Accessor("lastZ")
    double ip_getLastZ();
    
    @Accessor("lastZ")
    void ip_setLastZ(double value);
}
