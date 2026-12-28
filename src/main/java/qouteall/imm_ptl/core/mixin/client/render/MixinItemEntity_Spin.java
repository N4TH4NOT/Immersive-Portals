package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.ducks.IERotatedItem;

/**
 * A dropped item spins around the vertical axis. If the portal rotates it then the spinning should continue
 * at the rotated angle. {@link qouteall.imm_ptl.core.teleportation.EntityPortalTransformation}
 */
@Mixin(ItemEntity.class)
public class MixinItemEntity_Spin implements IERotatedItem {
    @Unique
    private float ip_additionalSpin = 0;
    
    @Override
    public float ip_getAdditionalSpin() {
        return ip_additionalSpin;
    }
    
    @Override
    public void ip_setAdditionalSpin(float spin) {
        ip_additionalSpin = spin;
    }
}
