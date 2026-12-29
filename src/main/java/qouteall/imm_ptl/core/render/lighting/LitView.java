package qouteall.imm_ptl.core.render.lighting;

import net.minecraft.core.BlockPos;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface;

/** Some moving lights only exist for those who look through a portal, see {@link DynamicLightsInterface.ViewLights} */
public interface LitView {
    /** @return the light level including these lights */
    double addViewLight(BlockPos pos, double dynamicLight);
}
