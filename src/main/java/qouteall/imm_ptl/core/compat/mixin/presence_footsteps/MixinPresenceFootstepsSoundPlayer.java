package qouteall.imm_ptl.core.compat.mixin.presence_footsteps;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import eu.ha3.presencefootsteps.sound.player.ImmediateSoundPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

@Mixin(value = ImmediateSoundPlayer.class, remap = false)
public class MixinPresenceFootstepsSoundPlayer {
    /** The sounds that are far away are delayed. */
    @WrapOperation(
        method = "playSound",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"
        )
    )
    private double wrapDistance(
        Vec3 cameraPos, Vec3 entityPos, Operation<Double> original, @Local(argsOnly = true) LivingEntity entity
    ) {
        Vec3 apparentPos = CrossPortalSound.getApparentPosition(entity);
        return original.call(cameraPos, apparentPos == null ? entityPos : apparentPos);
    }
}
