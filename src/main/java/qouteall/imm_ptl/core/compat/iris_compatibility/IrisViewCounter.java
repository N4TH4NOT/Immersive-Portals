package qouteall.imm_ptl.core.compat.iris_compatibility;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import qouteall.imm_ptl.core.compat.mixin.iris.IEIrisFrameCounter;

/**
 * Iris assumes that the world is rendered only once per frame.
 * It updates the uniforms of a shader program only if its frame counter is different to the last time.
 * On Vulkan, it uses the same descriptor set during the whole frame.
 * When rendering multiple views in one frame, every view needs its own.
 */
@Environment(EnvType.CLIENT)
public class IrisViewCounter {
    /**
     * The frame counter of Iris is in [0, PERIOD). The period is divisible by all numbers from 1 to 16.
     * Shader packs use the remainder of the frame counter for dithering and anti-aliasing patterns.
     * Adding multiples of the period does not change the remainder.
     */
    private static final int PERIOD = 720720;
    
    /**
     * Shader packs may convert the counter to float, which is only accurate below 2^24.
     */
    private static final int MAX_OFFSET = (1 << 24) / PERIOD - 1;
    
    private static int lastOffset = 0;
    
    private static long lastViewId = 0;
    
    private static long currentViewId = 0;
    
    /**
     * @return 0 for the outermost view. Otherwise, a number that's never reused.
     */
    public static long getCurrentViewId() {
        return currentViewId;
    }
    
    public static void withNewView(Runnable runnable) {
        int oldCount = SystemTimeUniforms.COUNTER.getAsInt();
        long oldViewId = currentViewId;
        
        currentViewId = ++lastViewId;
        
        lastOffset = lastOffset % MAX_OFFSET + 1;
        setCount(oldCount % PERIOD + lastOffset * PERIOD);
        
        try {
            runnable.run();
        }
        finally {
            // Nothing of the outer view is rendered after the views inside it.
            setCount(oldCount);
            currentViewId = oldViewId;
        }
    }
    
    private static void setCount(int count) {
        ((IEIrisFrameCounter) SystemTimeUniforms.COUNTER).ip_setCount(count);
    }
}
