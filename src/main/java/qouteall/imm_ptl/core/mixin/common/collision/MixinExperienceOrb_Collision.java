package qouteall.imm_ptl.core.mixin.common.collision;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEEntity;

@Mixin(ExperienceOrb.class)
public class MixinExperienceOrb_Collision {
    // don't push the orb out of the blocks that are behind the portal
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/phys/AABB;)Z"
        )
    )
    private boolean wrapNoCollision(Level level, AABB box, Operation<Boolean> original) {
        AABB activeBox = ((IEEntity) this).ip_getActiveCollisionBox(box);
        if (activeBox == null) {
            return true;
        }
        return original.call(level, activeBox == box ? box : activeBox.deflate(1.0E-7));
    }
}
