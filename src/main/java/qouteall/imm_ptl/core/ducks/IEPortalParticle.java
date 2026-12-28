package qouteall.imm_ptl.core.ducks;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.List;

/** Implemented by {@link net.minecraft.client.particle.Particle} */
public interface IEPortalParticle {
    ClientLevel ip_getLevel();
    
    void ip_setLevel(ClientLevel level);
    
    Vec3 ip_getPos();
    
    Vec3 ip_getOldPos();
    
    Vec3 ip_getVelocity();
    
    void ip_setMovement(Vec3 oldPos, Vec3 pos, Vec3 velocity);
    
    /**
     * The portals whose plane may cut the picture of this particle. It's in front of them.
     */
    List<Portal> ip_getTouchedPortals();
    
    void ip_setTouchedPortals(List<Portal> portals);
}
