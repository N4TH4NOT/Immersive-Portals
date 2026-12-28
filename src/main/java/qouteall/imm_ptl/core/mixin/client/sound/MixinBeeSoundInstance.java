package qouteall.imm_ptl.core.mixin.client.sound;

import net.minecraft.client.resources.sounds.BeeSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(BeeSoundInstance.class)
public class MixinBeeSoundInstance implements CrossPortalSound.EntitySound {
    @Shadow
    @Final
    protected Bee bee;
    
    @Override
    public Entity ip_getEntity() {
        return bee;
    }
}
