package qouteall.imm_ptl.core.platform_specific.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ClientWorldLoader;

@Mixin(value = InvalidateRenderStateCallback.class, remap = false)
public interface MixinFabricInvalidateRenderStateCallback {
    /**
     * Creating the renderer of a remote dimension is not a reload of the current one.
     * Don't invoke the event in that case.
     */
    @WrapOperation(
        method = "<clinit>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/fabricmc/fabric/api/event/EventFactory;create(Ljava/lang/Class;)Lnet/fabricmc/fabric/api/event/Event;"
        )
    )
    private static Event<InvalidateRenderStateCallback> wrapCreateEvent(
        Class<InvalidateRenderStateCallback> type,
        Operation<Event<InvalidateRenderStateCallback>> original
    ) {
        return EventFactory.createArrayBacked(
            type,
            listeners -> () -> {
                if (ClientWorldLoader.getIsCreatingClientWorld()) {
                    return;
                }
                
                for (InvalidateRenderStateCallback listener : listeners) {
                    listener.onInvalidate();
                }
            }
        );
    }
}
