package qouteall.imm_ptl.core.teleportation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ducks.IEProjectile;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalUtils;

/**
 * A projectile moves far in one tick, and it's teleported after it moved through the portal.
 * It should neither hit the things that are hidden behind the portal
 * nor skip the things that are right behind the portal on the other side.
 */
public class CrossPortalProjectile {
    
    public static BlockHitResult clip(Projectile projectile, ClipContext context, Clip clip) {
        BlockHitResult result = clip.clip(context);
        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        
        // the teleportation depends on the eye position
        Vec3 eyeOffset = McHelper.getEyeOffset(projectile);
        // the surface of a block can be exactly on the portal
        Vec3 end = result.getLocation().add(to.subtract(from).normalize().scale(0.01));
        PortalUtils.raytracePortals(
            projectile.level(), from.add(eyeOffset), end.add(eyeOffset), true,
            portal -> portal.canTeleportEntity(projectile)
        ).ifPresent(hit -> ignoreHitsBehind(projectile, hit.getFirst()));
        
        IEProjectile.IgnoredSide ignoredSide = ((IEProjectile) projectile).ip_getIgnoredSide();
        if (ignoredSide == null || result.getType() == HitResult.Type.MISS ||
            !ignoredSide.contains(result.getLocation())
        ) {
            return result;
        }
        
        double fromDistance = ignoredSide.getDistance(from);
        double toDistance = ignoredSide.getDistance(to);
        if (fromDistance < 0 && toDistance > 0) {
            // it comes out of the ignored side
            Vec3 start = from.lerp(to, Math.min(1, (0.001 - fromDistance) / (toDistance - fromDistance)));
            return clip.clip(new ClipContext(
                start, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile
            ));
        }
        
        Vec3 delta = to.subtract(from);
        return BlockHitResult.miss(
            to, Direction.getApproximateNearest(delta.x, delta.y, delta.z), BlockPos.containing(to)
        );
    }
    
    @FunctionalInterface
    public interface Clip {
        BlockHitResult clip(ClipContext context);
    }
    
    private static void ignoreHitsBehind(Projectile projectile, Portal portal) {
        ((IEProjectile) projectile).ip_ignoreHitsBehind(portal.getOriginPos(), portal.getNormal());
    }
    
    public static boolean isHitIgnored(@Nullable Entity entity, Vec3 pos) {
        if (!(entity instanceof IEProjectile projectile)) {
            return false;
        }
        IEProjectile.IgnoredSide ignoredSide = projectile.ip_getIgnoredSide();
        return ignoredSide != null && ignoredSide.contains(pos);
    }
    
    /**
     * The projectile may not have reached the portal yet on the client.
     * Then it's behind the exit of the portal for a short time.
     */
    public static void onCrossed(Entity entity, Portal portal) {
        if (entity instanceof IEProjectile projectile) {
            projectile.ip_ignoreHitsBehind(portal.getDestPos(), portal.getContentDirection());
        }
    }
    
    /**
     * @param eyePos the position before being transformed by the portal
     * @return the new position. If something is between the exit and that position,
     *         it's right behind the exit, then the projectile hits that thing in the next tick.
     */
    public static Vec3 getEyePosAfterCrossing(Projectile projectile, Portal portal, Vec3 eyePos) {
        Vec3 newEyePos = portal.transformPoint(eyePos);
        Vec3 velocity = McHelper.getWorldVelocity(projectile);
        if (velocity.lengthSqr() < 1.0E-6) {
            return newEyePos;
        }
        
        Vec3 crossingPoint = portal.rayTrace(eyePos.subtract(velocity.scale(3)), eyePos);
        if (crossingPoint == null) {
            return newEyePos;
        }
        
        Vec3 eyeOffset = McHelper.getEyeOffset(projectile);
        Vec3 exitEyePos = portal.transformPoint(crossingPoint)
            .add(portal.transformLocalVecNonScale(velocity.normalize()).scale(0.01));
        Vec3 from = exitEyePos.subtract(eyeOffset);
        Vec3 to = newEyePos.subtract(eyeOffset);
        Level level = portal.getDestinationWorld();
        
        boolean isBlocked = level.clip(new ClipContext(
            from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile
        )).getType() != HitResult.Type.MISS;
        
        if (!isBlocked) {
            float margin = ProjectileUtil.computeMargin(projectile);
            isBlocked = ProjectileUtil.getEntityHitResult(
                level, projectile, from, to, new AABB(from, to).inflate(1),
                entity -> entity.canBeHitByProjectile() && entity != projectile, margin
            ) != null;
        }
        
        return isBlocked ? exitEyePos : newEyePos;
    }
}
