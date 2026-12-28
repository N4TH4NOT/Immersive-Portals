package qouteall.imm_ptl.core.mixin.client.sound;

import net.minecraft.client.resources.sounds.MinecartSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(MinecartSoundInstance.class)
public class MixinMinecartSoundInstance implements CrossPortalSound.EntitySound {
    @Shadow
    @Final
    private AbstractMinecart minecart;
    
    @Override
    public Entity ip_getEntity() {
        return minecart;
    }
}
