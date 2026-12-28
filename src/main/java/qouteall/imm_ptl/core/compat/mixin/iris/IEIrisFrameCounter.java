package qouteall.imm_ptl.core.compat.mixin.iris;

import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SystemTimeUniforms.FrameCounter.class, remap = false)
public interface IEIrisFrameCounter {
    @Accessor("count")
    void ip_setCount(int count);
}
