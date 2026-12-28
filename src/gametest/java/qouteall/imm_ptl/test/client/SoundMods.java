package qouteall.imm_ptl.test.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;

/** Looks into the sound mods without needing them for compiling. Use {@code -Penable_sound_mods=true} */
public class SoundMods {
    public static final boolean IS_SOUND_PHYSICS_LOADED =
        FabricLoader.getInstance().isModLoaded("sound_physics_remastered");
    public static final boolean IS_PRESENCE_FOOTSTEPS_LOADED =
        FabricLoader.getInstance().isModLoaded("presencefootsteps");
    
    /** How much is between the sound and the listener according to Sound Physics Remastered */
    public static double getOcclusion(Vec3 soundPos, Vec3 listenerPos) {
        try {
            Method method = Class.forName("com.sonicether.soundphysics.SoundPhysics").getDeclaredMethod(
                "runOcclusion", Vec3.class, Vec3.class
            );
            method.setAccessible(true);
            return (double) method.invoke(null, soundPos, listenerPos);
        }
        catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
    
    /** The speed that Presence Footsteps thinks the entity has */
    public static double getFootstepSpeed(Entity entity) {
        try {
            Class<?> mod = Class.forName("eu.ha3.presencefootsteps.PresenceFootsteps");
            Object engine = mod.getMethod("getEngine").invoke(mod.getMethod("getInstance").invoke(null));
            Object generator = Class.forName("eu.ha3.presencefootsteps.sound.StepSoundSource")
                .getMethod("getStepGenerator", engine.getClass()).invoke(entity, engine);
            if (generator == null) {
                return -1;
            }
            Object tracker = Class.forName("eu.ha3.presencefootsteps.sound.generator.StepSoundGenerator")
                .getMethod("getMotionTracker").invoke(generator);
            return (double) tracker.getClass().getMethod("getHorizontalSpeed").invoke(tracker);
        }
        catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
