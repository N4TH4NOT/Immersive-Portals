package qouteall.imm_ptl.core.mixin.common.interaction;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.block_manipulation.CrossPortalInteraction;

@Mixin(Player.class)
public class MixinPlayer_Interaction {
    // for example, trading with a villager that is behind a portal
    @ModifyReturnValue(
        method = "isWithinEntityInteractionRange(Lnet/minecraft/world/phys/AABB;D)Z", at = @At("RETURN")
    )
    private boolean modifyIsWithinEntityInteractionRange(boolean original, AABB box, double buffer) {
        Player self = (Player) (Object) this;
        return original ||
            CrossPortalInteraction.canReachThroughPortals(self, null, box, self.entityInteractionRange() + buffer);
    }
}
