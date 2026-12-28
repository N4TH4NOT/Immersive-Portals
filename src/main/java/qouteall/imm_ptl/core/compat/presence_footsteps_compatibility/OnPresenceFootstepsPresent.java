package qouteall.imm_ptl.core.compat.presence_footsteps_compatibility;

import eu.ha3.presencefootsteps.PresenceFootsteps;
import eu.ha3.presencefootsteps.sound.StepSoundSource;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.compat.mixin.presence_footsteps.IEPresenceFootstepsGenerator;
import qouteall.imm_ptl.core.compat.mixin.presence_footsteps.IEPresenceFootstepsMotionTracker;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Presence Footsteps compares the position of an entity with its last position.
 * Going through a portal should not look like a fast movement.
 */
@Environment(EnvType.CLIENT)
public class OnPresenceFootstepsPresent extends PresenceFootstepsInterface.Invoker {
    @Override
    public void onEntityCrossed(Entity entity, Portal portal, Vec3 oldEyePos) {
        if (!(entity instanceof StepSoundSource source) || !PresenceFootsteps.getInstance().getEngine().hasData()) {
            return;
        }
        if (!(source.getStepGenerator(PresenceFootsteps.getInstance().getEngine())
            instanceof IEPresenceFootstepsGenerator generator)
        ) {
            return;
        }
        
        Vec3 eyeOffset = McHelper.getEyeOffset(entity);
        IEPresenceFootstepsMotionTracker tracker =
            (IEPresenceFootstepsMotionTracker) generator.ip_getMotionTracker();
        Vec3 lastPos = portal.transformPoint(
            new Vec3(tracker.ip_getLastX(), tracker.ip_getLastY(), tracker.ip_getLastZ()).add(eyeOffset)
        ).subtract(eyeOffset);
        tracker.ip_setLastX(lastPos.x);
        tracker.ip_setLastY(lastPos.y);
        tracker.ip_setLastZ(lastPos.z);
        
        Vec3 movement = portal.transformLocalVecNonScale(
            new Vec3(generator.ip_getXMovec(), 0, generator.ip_getZMovec())
        );
        generator.ip_setXMovec(movement.x);
        generator.ip_setZMovec(movement.z);
        
        // the height of the last step
        generator.ip_setYPosition(
            generator.ip_getYPosition() + portal.transformPoint(oldEyePos).y - oldEyePos.y
        );
    }
}
