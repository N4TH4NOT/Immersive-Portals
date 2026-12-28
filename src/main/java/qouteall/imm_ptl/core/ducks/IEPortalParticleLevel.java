package qouteall.imm_ptl.core.ducks;

import net.minecraft.core.particles.ParticleOptions;

/** Implemented by {@link net.minecraft.client.multiplayer.ClientLevel} */
public interface IEPortalParticleLevel {
    void ip_doAddParticle(
        ParticleOptions options, boolean overrideLimiter, boolean alwaysShow,
        double x, double y, double z, double xd, double yd, double zd
    );
}
