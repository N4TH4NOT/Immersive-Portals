package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.entity.ClientAvatarState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.ducks.IEClientAvatarState;

import java.util.function.UnaryOperator;

@Mixin(ClientAvatarState.class)
public class MixinClientAvatarState implements IEClientAvatarState {
    @Shadow
    private double xCloak;
    @Shadow
    private double yCloak;
    @Shadow
    private double zCloak;
    @Shadow
    private double xCloakO;
    @Shadow
    private double yCloakO;
    @Shadow
    private double zCloakO;
    
    @Override
    public void ip_transformCloak(UnaryOperator<Vec3> transformation) {
        Vec3 pos = transformation.apply(new Vec3(xCloak, yCloak, zCloak));
        Vec3 lastTickPos = transformation.apply(new Vec3(xCloakO, yCloakO, zCloakO));
        xCloak = pos.x;
        yCloak = pos.y;
        zCloak = pos.z;
        xCloakO = lastTickPos.x;
        yCloakO = lastTickPos.y;
        zCloakO = lastTickPos.z;
    }
}
