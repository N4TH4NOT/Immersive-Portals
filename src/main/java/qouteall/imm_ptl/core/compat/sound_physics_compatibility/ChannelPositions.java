package qouteall.imm_ptl.core.compat.sound_physics_compatibility;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The positions of the OpenAL sources before Sound Physics Remastered changes them */
public class ChannelPositions {
    private static final Map<Integer, Vec3> positions = new ConcurrentHashMap<>();
    
    public static void set(int source, Vec3 pos) {
        positions.put(source, pos);
    }
    
    public static void remove(int source) {
        positions.remove(source);
    }
    
    public static @Nullable Vec3 get(int source) {
        return positions.get(source);
    }
}
