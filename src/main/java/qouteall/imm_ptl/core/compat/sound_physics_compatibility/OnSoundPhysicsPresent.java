package qouteall.imm_ptl.core.compat.sound_physics_compatibility;

import com.sonicether.soundphysics.SoundPhysics;
import com.sonicether.soundphysics.SoundPhysicsMod;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

/**
 * Sound Physics Remastered evaluates the sounds on the sound thread.
 * It uses the camera and the level of the client, which are switched while rendering portals.
 * So it needs values that were recorded on the main thread.
 */
@Environment(EnvType.CLIENT)
public class OnSoundPhysicsPresent extends SoundPhysicsInterface.Invoker {
    private static final Minecraft client = Minecraft.getInstance();
    
    /** null if there is no portal nearby */
    private static volatile @Nullable PerceivedLevel perceivedLevel;
    private static volatile @Nullable Vec3 listenerPos;
    
    public OnSoundPhysicsPresent() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> {
            perceivedLevel = null;
            listenerPos = null;
            LevelCopies.clear();
        });
    }
    
    public static @Nullable PerceivedLevel getPerceivedLevel() {
        return perceivedLevel;
    }
    
    public static @Nullable Vec3 getListenerPos() {
        return listenerPos;
    }
    
    @Override
    public void onUpdateListener(Vec3 cameraPos) {
        listenerPos = cameraPos;
        if (client.player == null || !IPGlobal.enableCrossPortalSound || !SoundPhysicsMod.CONFIG.enabled.get()) {
            perceivedLevel = null;
        }
        else {
            perceivedLevel = PerceivedLevel.create(client.player.level(), CrossPortalSound.getListenerPos(client.player));
        }
    }
    
    @Override
    public double getPositionUpdateThreshold() {
        // it has to evaluate the sound again
        return 0.5;
    }
    
    @Override
    public void onSoundMoved(int source, Vec3 pos, SoundInstance sound) {
        SoundPhysics.processSound(source, pos.x, pos.y, pos.z, sound.getSource(), sound.getIdentifier());
    }
}
