package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.ducks.IEEntityRenderState;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;

@Mixin(EntityRenderState.class)
public class MixinEntityRenderState implements IEEntityRenderState {
    @Unique
    private @Nullable CrossPortalEntityRenderer.CrossingInfo ip_crossingInfo;
    
    @Override
    public @Nullable CrossPortalEntityRenderer.CrossingInfo ip_getCrossingInfo() {
        return ip_crossingInfo;
    }
    
    @Override
    public void ip_setCrossingInfo(@Nullable CrossPortalEntityRenderer.CrossingInfo arg) {
        ip_crossingInfo = arg;
    }
}
