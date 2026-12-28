package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.ducks.IERenderSection;

@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class MixinRenderSection implements IERenderSection {
    
    @Unique
    private long portal_mark;
    
    /**
     * See {@link qouteall.imm_ptl.core.render.ImmPtlSectionUpdateTracker}
     */
    @Unique
    private SectionUpdateTracker.SectionDirtyState ip_dirtyState;
    
    @Shadow
    public abstract void reset();
    
    @Shadow
    public abstract long getSectionNode();
    
    @Override
    public void portal_fullyReset() {
        reset();
        ip_getDirtyState().setDirty(false);
    }
    
    @Override
    public long portal_getMark() {
        return portal_mark;
    }
    
    @Override
    public void portal_setMark(long arg) {
        portal_mark = arg;
    }
    
    @Override
    public SectionUpdateTracker.SectionDirtyState ip_getDirtyState() {
        if (ip_dirtyState == null) {
            ip_dirtyState = new SectionUpdateTracker.SectionDirtyState(true, false, getSectionNode());
        }
        return ip_dirtyState;
    }
}
