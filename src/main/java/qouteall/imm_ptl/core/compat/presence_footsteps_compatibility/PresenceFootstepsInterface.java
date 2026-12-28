package qouteall.imm_ptl.core.compat.presence_footsteps_compatibility;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

@Environment(EnvType.CLIENT)
public class PresenceFootstepsInterface {
    
    public static class Invoker {
        /** @param oldEyePos the eye position before going through the portal */
        public void onEntityCrossed(Entity entity, Portal portal, Vec3 oldEyePos) {}
    }
    
    public static Invoker invoker = new Invoker();
}
