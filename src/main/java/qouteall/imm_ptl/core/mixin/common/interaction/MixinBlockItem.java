package qouteall.imm_ptl.core.mixin.common.interaction;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.block_manipulation.PlacementAtPortal;

@Mixin(BlockItem.class)
public class MixinBlockItem {
    @WrapOperation(
        method = "useOn",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/item/context/BlockPlaceContext;"
        )
    )
    private BlockPlaceContext wrapNewContext(UseOnContext context, Operation<BlockPlaceContext> original) {
        return original.call(PlacementAtPortal.modifyContext(context));
    }
}
