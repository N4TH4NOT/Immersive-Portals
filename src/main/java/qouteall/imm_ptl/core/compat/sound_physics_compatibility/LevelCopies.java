package qouteall.imm_ptl.core.compat.sound_physics_compatibility;

import com.sonicether.soundphysics.SoundPhysicsMod;
import com.sonicether.soundphysics.world.ClonedClientLevel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Sound Physics Remastered only copies the surroundings of the player.
 * The surroundings of the other sides of the portals are also needed.
 */
@Environment(EnvType.CLIENT)
class LevelCopies {
    private static final int MAX_COPIES = 24;
    
    private record Copy(ClientLevel level, ClonedClientLevel content, int range) {
        boolean covers(ClientLevel level, BlockPos pos, int range) {
            return this.level == level && this.range >= range && content.getOrigin().distSqr(pos) <= 8 * 8;
        }
        
        boolean isOutdated() {
            long age = level.getGameTime() - content.getTick();
            return age < 0 || age >= SoundPhysicsMod.CONFIG.levelCloneMaxRetainTicks.get();
        }
    }
    
    /** The recently used ones are at the end. */
    private static final List<Copy> copies = new ArrayList<>();
    
    static void clear() {
        copies.clear();
    }
    
    static ClonedClientLevel get(ClientLevel level, Vec3 center, int range) {
        BlockPos pos = BlockPos.containing(center);
        for (int i = copies.size() - 1; i >= 0; i--) {
            Copy copy = copies.get(i);
            if (copy.covers(level, pos, range)) {
                copies.remove(i);
                if (!copy.isOutdated()) {
                    copies.add(copy);
                    return copy.content;
                }
            }
        }
        
        ClonedClientLevel content = new ClonedClientLevel(level, pos, level.getGameTime(), range);
        copies.add(new Copy(level, content, range));
        if (copies.size() > MAX_COPIES) {
            copies.removeFirst();
        }
        return content;
    }
}
