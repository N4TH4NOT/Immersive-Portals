package qouteall.imm_ptl.core.compat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** For mods that let entities emit light */
public class DynamicLightsInterface {
    public static Invoker invoker = new Invoker();
    
    public static class Invoker {
        /** @return the block light that an entity gets when it's displayed in that place */
        public int getBlockLight(Entity entity, ClientLevel level, BlockPos pos, int blockLight) {
            return blockLight;
        }
    }
}
