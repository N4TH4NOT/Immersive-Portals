package qouteall.imm_ptl.core.mixin.common.projectile;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.teleportation.CrossPortalProjectile;

import java.util.function.Predicate;

@Mixin(ProjectileUtil.class)
public class MixinProjectileUtil {
    @WrapOperation(
        method = "getHitResult",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clipIncludingBorder(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
        )
    )
    private static BlockHitResult wrapClip(
        Level level, ClipContext context, Operation<BlockHitResult> original,
        @Local(argsOnly = true) Entity source
    ) {
        if (source instanceof Projectile projectile) {
            return CrossPortalProjectile.clip(projectile, context, c -> original.call(level, c));
        }
        return original.call(level, context);
    }
    
    @WrapOperation(
        method = "getHitResult",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;"
        )
    )
    private static EntityHitResult wrapGetEntityHitResult(
        Level level, Entity source, Vec3 from, Vec3 to, AABB box, Predicate<Entity> matching, float margin,
        Operation<EntityHitResult> original
    ) {
        EntityHitResult result = original.call(level, source, from, to, box, matching, margin);
        if (result != null && CrossPortalProjectile.isHitIgnored(source, result.getLocation())) {
            return null;
        }
        return result;
    }
}
