package qouteall.imm_ptl.core.compat.sound_physics_compatibility;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.phys.Vec3;

@Environment(EnvType.CLIENT)
public class SoundPhysicsInterface {
    
    public static class Invoker {
        /** It's called on the main thread in every frame. */
        public void onUpdateListener(Vec3 cameraPos) {}
        
        /** How far a sound must move before its position is updated. */
        public double getPositionUpdateThreshold() {
            return 0.001;
        }
        
        /** It's called on the sound thread after a sound that does not move by itself was moved. */
        public void onSoundMoved(int source, Vec3 pos, SoundInstance sound) {}
    }
    
    public static Invoker invoker = new Invoker();
}
