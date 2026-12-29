package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.model.light.smooth.SmoothLightPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SmoothLightPipeline.class, remap = false)
public interface IESodiumSmoothLightPipeline {
    @Accessor("cachedPos")
    void ip_setCachedPos(long pos);
}
