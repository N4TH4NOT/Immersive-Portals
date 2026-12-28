package qouteall.imm_ptl.core.mixin.client.particle;

import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TrackingEmitter.class)
public interface IETrackingEmitter {
    @Accessor("entity")
    Entity ip_getEntity();
}
