package qouteall.imm_ptl.core.mixin.common.projectile;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.teleportation.CrossPortalProjectile;

import java.util.Collection;

@Mixin(AbstractArrow.class)
public abstract class MixinAbstractArrow {
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clipIncludingBorder(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
        )
    )
    private BlockHitResult wrapClip(Level level, ClipContext context, Operation<BlockHitResult> original) {
        return CrossPortalProjectile.clip(
            (AbstractArrow) (Object) this, context, c -> original.call(level, c)
        );
    }
    
    // don't get stuck in a block that is hidden behind the portal
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
        )
    )
    private BlockState wrapGetBlockState(Level level, BlockPos pos, Operation<BlockState> original) {
        AbstractArrow this_ = (AbstractArrow) (Object) this;
        if (CrossPortalProjectile.isHitIgnored(this_, this_.position())) {
            return Blocks.AIR.defaultBlockState();
        }
        return original.call(level, pos);
    }
    
    @ModifyReturnValue(method = "findHitEntities", at = @At("RETURN"))
    private Collection<EntityHitResult> modifyHitEntities(Collection<EntityHitResult> original) {
        AbstractArrow this_ = (AbstractArrow) (Object) this;
        return original.stream()
            .filter(hit -> !CrossPortalProjectile.isHitIgnored(this_, hit.getLocation()))
            .toList();
    }
}
