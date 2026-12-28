package qouteall.imm_ptl.core.mixin.client.sound;

import net.minecraft.client.resources.sounds.GuardianAttackSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Guardian;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(GuardianAttackSoundInstance.class)
public class MixinGuardianAttackSoundInstance implements CrossPortalSound.EntitySound {
    @Shadow
    @Final
    private Guardian guardian;
    
    @Override
    public Entity ip_getEntity() {
        return guardian;
    }
}
