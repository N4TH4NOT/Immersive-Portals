package qouteall.imm_ptl.core.mixin.common.collision;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEEntity;

@Mixin(ItemEntity.class)
public class MixinItemEntity_Collision {
    // don't push the item out of the blocks that are behind the portal
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"
        )
    )
    private boolean wrapNoCollision(Level level, Entity entity, AABB box, Operation<Boolean> original) {
        AABB activeBox = ((IEEntity) entity).ip_getActiveCollisionBox(box);
        if (activeBox == null) {
            return true;
        }
        return original.call(level, entity, activeBox == box ? box : activeBox.deflate(1.0E-7));
    }
}
