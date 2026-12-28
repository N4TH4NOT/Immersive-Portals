package qouteall.imm_ptl.core.mixin.client;

import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.ImmPtlDebugScreenEntry;

import java.util.Map;

@Mixin(DebugScreenEntryList.class)
public class MixinDebugScreenEntryList {
    @Shadow
    @Final
    private Map<ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus> allStatuses;
    
    // show the debug text in the F3 screen by default
    @Inject(method = "resetStatuses", at = @At("RETURN"))
    private void onResetStatuses(CallbackInfo ci) {
        allStatuses.putIfAbsent(ImmPtlDebugScreenEntry.KEY, DebugScreenEntryStatus.IN_OVERLAY);
    }
}
