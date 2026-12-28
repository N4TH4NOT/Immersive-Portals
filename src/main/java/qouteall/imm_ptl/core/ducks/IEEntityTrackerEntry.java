package qouteall.imm_ptl.core.ducks;

import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.List;

public interface IEEntityTrackerEntry {
    /** What the clients know about the movement of the entity, and when they will be told more. */
    record SyncState(
        int tickCount, int teleportDelay, boolean wasOnGround, boolean needsSync,
        Vec3 sentPos, float sentYRot, float sentXRot, float sentYHeadRot,
        List<PositionStep> unsentSteps, int ticksSinceLastStep
    ) {}
    
    void ip_updateTrackedEntityPosition();
    
    void ip_onCrossPortal(Portal portal);
    
    SyncState ip_getSyncState();
    
    /** Another entry was used before the entity went through the portal. */
    void ip_continueSync(SyncState state, Portal portal);
}
