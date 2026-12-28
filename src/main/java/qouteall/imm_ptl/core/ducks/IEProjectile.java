package qouteall.imm_ptl.core.ducks;

import net.minecraft.world.phys.Vec3;

public interface IEProjectile {
    /**
     * For the next ticks, the projectile cannot hit something behind the plane.
     * The normal points to the side where the projectile can hit something.
     */
    void ip_ignoreHitsBehind(Vec3 planePos, Vec3 planeNormal);
    
    /** @return null if there is no plane */
    IgnoredSide ip_getIgnoredSide();
    
    record IgnoredSide(Vec3 planePos, Vec3 planeNormal, int endTick) {
        // the surface of a block can be exactly on the plane
        private static final double TOLERANCE = 1.0E-3;
        
        public double getDistance(Vec3 pos) {
            return pos.subtract(planePos).dot(planeNormal);
        }
        
        public boolean contains(Vec3 pos) {
            return getDistance(pos) < TOLERANCE;
        }
    }
}
