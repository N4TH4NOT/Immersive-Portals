package qouteall.imm_ptl.core.mixin.common.interaction;

import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.CushionItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import qouteall.imm_ptl.core.block_manipulation.PlacementAtPortal;

@Mixin({ArmorStandItem.class, CushionItem.class})
public class MixinEntityPlacingItem {
    @ModifyVariable(method = "useOn", at = @At("HEAD"), argsOnly = true)
    private UseOnContext modifyContext(UseOnContext context) {
        return PlacementAtPortal.modifyContext(context);
    }
}
