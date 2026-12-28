package qouteall.imm_ptl.core.ducks;

import net.minecraft.world.phys.Vec3;

import java.util.function.UnaryOperator;

public interface IEClientAvatarState {
    /** The cape follows the player slowly, so its position is stored */
    void ip_transformCloak(UnaryOperator<Vec3> transformation);
}
