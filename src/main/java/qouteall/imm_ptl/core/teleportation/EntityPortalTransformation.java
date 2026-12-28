package qouteall.imm_ptl.core.teleportation;

import net.minecraft.core.PositionAndRotation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ducks.IERotatedItem;
import qouteall.imm_ptl.core.ducks.IETransformableInterpolation;
import qouteall.imm_ptl.core.mixin.common.teleportation.IELivingEntity_Accessor;
import qouteall.imm_ptl.core.mixin.common.teleportation.IEMoveControl;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.Optional;

/**
 * An entity that goes through a portal should keep its pose.
 * So everything that depends on the coordinate is transformed, not only the position.
 */
public class EntityPortalTransformation {
    
    /**
     * @return how much the portal increases the yaw of something that looks towards that direction
     */
    public static float getYawChange(Portal portal, float yaw) {
        if (portal.getRotation() == null) {
            return 0;
        }
        
        if (isUpDirectionKept(portal)) {
            // then the result does not depend on the yaw
            yaw = 0;
        }
        
        Vec3 direction = portal.transformLocalVecNonScale(Vec3.directionFromRotation(0, yaw));
        if (direction.horizontalDistanceSqr() < 1.0E-6) {
            return 0;
        }
        double newYaw = Math.toDegrees(Math.atan2(-direction.x, direction.z));
        // the rotation of the portal has floating point error
        newYaw = Math.round(newYaw * 1.0E4) / 1.0E4;
        return (float) Mth.wrapDegrees(newYaw - yaw);
    }
    
    /** @param yaw the value of the entity. For some projectiles the yaw has the opposite direction. */
    public static float getYawChange(Entity entity, Portal portal, float yaw) {
        return isYawInverted(entity) ? -getYawChange(portal, -yaw) : getYawChange(portal, yaw);
    }
    
    /**
     * {@link Projectile#updateRotation()}
     * {@link ProjectileUtil#rotateTowardsMovement(Entity, float)}
     */
    private static boolean isYawInverted(Entity entity) {
        return entity instanceof Projectile &&
            !(entity instanceof AbstractHurtingProjectile) && !(entity instanceof ShulkerBullet);
    }
    
    public static boolean isUpDirectionKept(Portal portal) {
        return portal.getRotation() == null ||
            portal.transformLocalVecNonScale(new Vec3(0, 1, 0)).y > 0.9999;
    }
    
    public static void rotateYaw(Entity entity, Portal portal) {
        addYaw(entity, getYawChange(entity, portal, entity.getYRot()));
    }
    
    /**
     * The friction depends on the block that the entity stands on.
     * The remembered block is on the original side, it may even be in a chunk that is not loaded.
     */
    public static void forgetSupportingBlock(Entity entity) {
        entity.mainSupportingBlockPos = Optional.empty();
    }
    
    private static void addYaw(Entity entity, float change) {
        if (change == 0) {
            return;
        }
        
        entity.setYRot(entity.getYRot() + change);
        entity.yRotO += change;
        rotateBody(entity, change);
        if (entity instanceof IERotatedItem item) {
            // the yaw increases clockwise
            item.ip_setAdditionalSpin(item.ip_getAdditionalSpin() - (float) Math.toRadians(change));
        }
    }
    
    /** It does not change the direction that a player looks to. */
    public static void rotateBody(Entity entity, float change) {
        if (entity instanceof LivingEntity livingEntity) {
            livingEntity.yBodyRot += change;
            livingEntity.yBodyRotO += change;
            livingEntity.yHeadRot += change;
            livingEntity.yHeadRotO += change;
            IELivingEntity_Accessor accessor = (IELivingEntity_Accessor) livingEntity;
            accessor.ip_setLerpYHeadRot(accessor.ip_getLerpYHeadRot() + change);
        }
    }
    
    /**
     * The movement on client is interpolated. Continue the interpolation on the other side of the portal.
     */
    public static void transformInterpolation(Entity entity, Portal portal, Vec3 eyeOffset) {
        if (entity.getInterpolation() instanceof IETransformableInterpolation interpolation) {
            interpolation.ip_transform(positionAndRotation -> positionAndRotation.set(
                portal.transformPoint(positionAndRotation.position().add(eyeOffset)).subtract(eyeOffset),
                positionAndRotation.yRot() + getYawChange(entity, portal, positionAndRotation.yRot()),
                positionAndRotation.xRot()
            ));
        }
    }
    
    /** The client calculates the movement of some entities, for example arrows and items. */
    public static boolean isSimulatedByClient(Entity entity) {
        return entity.getInterpolation() == InterpolationHandler.NO_OP;
    }
    
    /**
     * A mob should continue walking instead of trying to go back.
     */
    public static void transformMovementTarget(Entity entity, Portal portal) {
        if (entity instanceof Mob mob) {
            // the path contains positions on the original side
            mob.getNavigation().stop();
            if (mob.getMoveControl().hasWanted()) {
                IEMoveControl moveControl = (IEMoveControl) mob.getMoveControl();
                Vec3 target = portal.transformPoint(new Vec3(
                    moveControl.ip_getWantedX(), moveControl.ip_getWantedY(), moveControl.ip_getWantedZ()
                ));
                moveControl.ip_setWantedX(target.x);
                moveControl.ip_setWantedY(target.y);
                moveControl.ip_setWantedZ(target.z);
            }
        }
    }
    
    @FunctionalInterface
    public interface Transformer {
        void transform(PositionAndRotation.Mutable positionAndRotation);
    }
}
