package qouteall.imm_ptl.core.mixin.client.render.lighting;

import qouteall.imm_ptl.core.render.PortalOcclusion;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IEPortalLitLevel;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;

@Mixin(ClientLevel.class)
public abstract class MixinClientLevel_Light implements IEPortalLitLevel, BlockAndLightGetter {
    @Unique
    private volatile Long2ObjectMap<byte[]> ip_portalLight = Long2ObjectMaps.emptyMap();
    
    @Override
    public Long2ObjectMap<byte[]> ip_getPortalLight() {
        return ip_portalLight;
    }
    
    @Override
    public void ip_setPortalLight(Long2ObjectMap<byte[]> portalLight) {
        ip_portalLight = portalLight;
    }
    
    /**
     * It overrides the method of the interface. On the client it's used for rendering,
     * for example of entities and particles.
     */
    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        int light = getLightEngine().getLayerListener(layer).getLightValue(pos);
        return PortalLighting.combine((ClientLevel) (Object) this, layer, pos, light);
    }
    
    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void onSetBlocksDirty(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        PortalLighting.onBlockChanged((ClientLevel) (Object) this, pos);
        PortalOcclusion.onBlockChanged((ClientLevel) (Object) this, pos, newState);
    }
    
    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
    private void onSetSectionDirtyWithNeighbors(int x, int y, int z, CallbackInfo ci) {
        PortalLighting.onSectionsChanged((ClientLevel) (Object) this, x - 1, y - 1, z - 1, x + 1, y + 1, z + 1);
    }
    
    @Inject(method = "setSectionRangeDirty", at = @At("HEAD"))
    private void onSetSectionRangeDirty(
        int minX, int minY, int minZ, int maxX, int maxY, int maxZ, CallbackInfo ci
    ) {
        PortalLighting.onSectionsChanged((ClientLevel) (Object) this, minX, minY, minZ, maxX, maxY, maxZ);
    }
}
