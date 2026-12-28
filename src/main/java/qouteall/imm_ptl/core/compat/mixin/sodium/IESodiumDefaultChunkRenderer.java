package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = DefaultChunkRenderer.class, remap = false)
public interface IESodiumDefaultChunkRenderer {
    @Accessor("shouldDraw")
    boolean[] ip_getShouldDraw();
}
