package qouteall.imm_ptl.core.mixin.client.sound;

import com.mojang.blaze3d.audio.Channel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IEChannel;
import qouteall.imm_ptl.core.teleportation.PointTransformation;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(Channel.class)
public abstract class MixinChannel implements IEChannel {
    @Shadow
    @Final
    private int source;
    
    @Shadow
    @Final
    private AtomicBoolean initialized;
    
    @Shadow
    public abstract void setSelfPosition(Vec3 newPosition);
    
    @Unique
    private @Nullable Vec3 ip_position;
    
    @Inject(method = "setSelfPosition", at = @At("HEAD"))
    private void onSetSelfPosition(Vec3 newPosition, CallbackInfo ci) {
        ip_position = newPosition;
    }
    
    @Override
    public int ip_getSource() {
        return source;
    }
    
    @Override
    public void ip_transformPosition(List<PointTransformation> transformations) {
        if (ip_position == null || !initialized.get() ||
            AL10.alGetSourcei(source, AL10.AL_SOURCE_RELATIVE) == AL10.AL_TRUE
        ) {
            return;
        }
        
        // another mod may have changed the position that is being used
        float[] x = new float[1];
        float[] y = new float[1];
        float[] z = new float[1];
        AL10.alGetSource3f(source, AL10.AL_POSITION, x, y, z);
        Vec3 usedPosition = new Vec3(x[0], y[0], z[0]);
        boolean isChanged = usedPosition.distanceToSqr(
            (float) ip_position.x, (float) ip_position.y, (float) ip_position.z
        ) > 1.0E-6;
        
        Vec3 newPosition = ip_position;
        for (PointTransformation transformation : transformations) {
            newPosition = transformation.apply(newPosition);
            usedPosition = transformation.apply(usedPosition);
        }
        setSelfPosition(newPosition);
        if (isChanged) {
            AL10.alSource3f(
                source, AL10.AL_POSITION, (float) usedPosition.x, (float) usedPosition.y, (float) usedPosition.z
            );
        }
    }
}
