package qouteall.imm_ptl.core.teleportation;

import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * What a portal does to a position.
 * Unlike the portal itself, it can be used in other threads.
 */
public record PointTransformation(Vec3 origin, Vec3 destination, Vec3 x, Vec3 y, Vec3 z) {
    public static PointTransformation of(Portal portal) {
        return new PointTransformation(
            portal.getOriginPos(), portal.getDestPos(),
            portal.transformLocalVec(new Vec3(1, 0, 0)),
            portal.transformLocalVec(new Vec3(0, 1, 0)),
            portal.transformLocalVec(new Vec3(0, 0, 1))
        );
    }
    
    public Vec3 apply(Vec3 pos) {
        Vec3 offset = pos.subtract(origin);
        return destination
            .add(x.scale(offset.x))
            .add(y.scale(offset.y))
            .add(z.scale(offset.z));
    }
}
