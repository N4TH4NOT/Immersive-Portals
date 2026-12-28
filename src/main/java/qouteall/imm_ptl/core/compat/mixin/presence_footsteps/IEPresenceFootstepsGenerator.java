package qouteall.imm_ptl.core.compat.mixin.presence_footsteps;

import eu.ha3.presencefootsteps.sound.generator.MotionTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "eu.ha3.presencefootsteps.sound.generator.TerrestrialStepSoundGenerator", remap = false)
public interface IEPresenceFootstepsGenerator {
    @Accessor("xMovec")
    double ip_getXMovec();
    
    @Accessor("xMovec")
    void ip_setXMovec(double value);
    
    @Accessor("zMovec")
    double ip_getZMovec();
    
    @Accessor("zMovec")
    void ip_setZMovec(double value);
    
    @Accessor("yPosition")
    double ip_getYPosition();
    
    @Accessor("yPosition")
    void ip_setYPosition(double value);
    
    @Accessor("motionTracker")
    MotionTracker ip_getMotionTracker();
}
