package qouteall.imm_ptl.core.render.lighting;

import net.minecraft.core.BlockPos;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface;

import java.util.function.ToDoubleFunction;

/** Some moving lights only exist for those who look through a portal, see {@link DynamicLightsInterface.ViewLights} */
public interface LitView {
    /**
     * @param dynamicLight the light of the other moving lights
     * @return the level of all moving lights
     */
    double getMovingLightLevel(BlockPos pos, ToDoubleFunction<BlockPos> dynamicLight);
}
