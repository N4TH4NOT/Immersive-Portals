package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSectionCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(value = LevelSlice.class, remap = false)
public class MixinSodiumLevelSlice implements IEPortalNeighborHolder {
    @Shadow
    @Final
    private ClientLevel level;
    
    @Unique
    private @Nullable PortalNeighbors ip_portalNeighbors;
    
    @Override
    public @Nullable PortalNeighbors ip_getPortalNeighbors() {
        return ip_portalNeighbors;
    }
    
    @Override
    public void ip_setPortalNeighbors(@Nullable PortalNeighbors neighbors) {
        ip_portalNeighbors = neighbors;
    }
    
    @Override
    public ClientLevel ip_getClientLevel() {
        return level;
    }
    
    // it's done in the render thread
    @ModifyReturnValue(method = "prepare", at = @At("RETURN"))
    private static ChunkRenderContext modifyContext(
        ChunkRenderContext context, Level level, SectionPos pos, ClonedChunkSectionCache cache
    ) {
        if (context != null) {
            ((IEPortalNeighborHolder) context).ip_setPortalNeighbors(
                PortalNeighbors.create((ClientLevel) level, pos)
            );
        }
        return context;
    }
    
    @Inject(method = "copyData", at = @At("HEAD"))
    private void onCopyData(ChunkRenderContext context, CallbackInfo ci) {
        ip_portalNeighbors = ((IEPortalNeighborHolder) context).ip_getPortalNeighbors();
    }
    
    @ModifyReturnValue(
        method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN")
    )
    private BlockState modifyBlockState(BlockState original, int x, int y, int z) {
        PortalNeighbors.Neighbor neighbor = ip_portalNeighbors == null ? null : ip_portalNeighbors.get(x, y, z);
        return neighbor == null ? original : neighbor.state();
    }
    
    @ModifyReturnValue(method = "getBrightness", at = @At("RETURN"))
    private int modifyBrightness(int original, LightLayer layer, BlockPos pos) {
        PortalNeighbors.Neighbor neighbor = ip_portalNeighbors == null ? null :
            ip_portalNeighbors.get(pos.getX(), pos.getY(), pos.getZ());
        if (neighbor != null) {
            return layer == LightLayer.SKY ? neighbor.skyLight() : neighbor.blockLight();
        }
        return PortalLighting.combine(level, layer, pos, original);
    }
}
