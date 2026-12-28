package qouteall.imm_ptl.core.mixin.common.teleportation;

import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MoveControl.class)
public interface IEMoveControl {
    @Accessor("wantedX")
    double ip_getWantedX();
    
    @Accessor("wantedX")
    void ip_setWantedX(double value);
    
    @Accessor("wantedY")
    double ip_getWantedY();
    
    @Accessor("wantedY")
    void ip_setWantedY(double value);
    
    @Accessor("wantedZ")
    double ip_getWantedZ();
    
    @Accessor("wantedZ")
    void ip_setWantedZ(double value);
}
