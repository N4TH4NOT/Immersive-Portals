package qouteall.imm_ptl.core.mixin.client.sound;

import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(EntityBoundSoundInstance.class)
public class MixinEntityBoundSoundInstance implements CrossPortalSound.EntitySound {
    @Shadow
    @Final
    private Entity entity;
    
    @Override
    public Entity ip_getEntity() {
        return entity;
    }
}
