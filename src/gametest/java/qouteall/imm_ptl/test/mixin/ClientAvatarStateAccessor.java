package qouteall.imm_ptl.test.mixin;

import net.minecraft.client.entity.ClientAvatarState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientAvatarState.class)
public interface ClientAvatarStateAccessor {
    @Accessor("walkDist")
    void ip_setWalkDist(float value);
    
    @Accessor("walkDistO")
    void ip_setWalkDistO(float value);
}
