package qouteall.imm_ptl.core.compat.mixin.presence_footsteps;

import eu.ha3.presencefootsteps.sound.player.ImmediateSoundPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(value = ImmediateSoundPlayer.UncappedSoundInstance.class, remap = false)
public class MixinPresenceFootstepsSoundInstance {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(
        Identifier soundId, float volume, float pitch, Entity entity, double distance, CallbackInfo ci
    ) {
        CrossPortalSound.recordSoundWorld((SoundInstance) this, entity.level());
    }
}
