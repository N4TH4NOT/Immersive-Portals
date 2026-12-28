package qouteall.imm_ptl.test.mixin;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface HudAccessor {
    @Accessor("toolHighlightTimer")
    void ip_setToolHighlightTimer(int value);
}
