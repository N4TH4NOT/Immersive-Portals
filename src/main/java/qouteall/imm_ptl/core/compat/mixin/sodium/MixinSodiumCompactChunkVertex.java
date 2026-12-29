package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.impl.CompactChunkVertex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumFaceDirection;

@Mixin(value = CompactChunkVertex.class, remap = false)
public class MixinSodiumCompactChunkVertex {
    @ModifyReturnValue(method = "getEncoder", at = @At("RETURN"))
    private ChunkVertexEncoder modifyEncoder(ChunkVertexEncoder original) {
        return (pointer, materialBits, vertices, section) ->
            original.write(pointer, SodiumFaceDirection.encode(materialBits, vertices), vertices, section);
    }
}
