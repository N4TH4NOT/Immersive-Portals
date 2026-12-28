package qouteall.imm_ptl.test.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.test.client.FrameTime;

@Mixin(ItemEntity.class)
public class MixinItemEntity {
    @ModifyExpressionValue(
        method = "<init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextFloat()F")
    )
    private float modifyRandomRotation(float original) {
        return ((Entity) (Object) this).level().isClientSide() ? FrameTime.getItemRotation(original) : original;
    }
}
