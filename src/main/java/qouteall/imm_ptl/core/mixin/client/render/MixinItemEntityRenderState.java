package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.ducks.IERotatedItem;

@Mixin(ItemEntityRenderState.class)
public class MixinItemEntityRenderState implements IERotatedItem {
    @Unique
    private float ip_additionalSpin = 0;
    
    @Override
    public float ip_getAdditionalSpin() {
        return ip_additionalSpin;
    }
    
    @Override
    public void ip_setAdditionalSpin(float spin) {
        ip_additionalSpin = spin;
    }
}
