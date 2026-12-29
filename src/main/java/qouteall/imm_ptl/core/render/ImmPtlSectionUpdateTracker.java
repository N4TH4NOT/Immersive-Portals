package qouteall.imm_ptl.core.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LevelHeightAccessor;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ducks.IERenderSection;

/**
 * Vanilla only tracks the sections around the camera that need to be rebuilt.
 * The sections around the portal destinations also need to be tracked.
 * The information is stored in the sections, so it lives as long as the sections of {@link ImmPtlViewArea}.
 */
@Environment(EnvType.CLIENT)
public class ImmPtlSectionUpdateTracker extends SectionUpdateTracker {
    private final LevelRenderer levelRenderer;
    
    public ImmPtlSectionUpdateTracker(LevelHeightAccessor level, LevelRenderer levelRenderer) {
        // the vanilla storage is not used, so keep that small
        super(level, 0);
        
        this.levelRenderer = levelRenderer;
    }
    
    @Override
    public void setDirty(int sectionX, int sectionY, int sectionZ, boolean playerChanged) {
        SectionDirtyState state = getDirtyState(SectionPos.asLong(sectionX, sectionY, sectionZ));
        
        // a newly created section is always dirty
        if (state != null) {
            state.setDirty(playerChanged);
        }
    }
    
    @Override
    public void repositionCamera(SectionPos cameraSectionPos) {
        // the sections are not related to the camera position
    }
    
    /** It's only used for the sections that are not displayed yet. */
    @Override
    public boolean hasAllNeighbors(ClientLevel level, long sectionNode) {
        return !PortalArrival.isHeldBack(level, sectionNode) && super.hasAllNeighbors(level, sectionNode);
    }
    
    @Override
    public int size() {
        return levelRenderer.viewArea() instanceof ImmPtlViewArea viewArea ? viewArea.getManagedSectionNum() : 0;
    }
    
    @Override
    public @Nullable SectionDirtyState getDirtyState(long sectionNode) {
        if (levelRenderer.viewArea() instanceof ImmPtlViewArea viewArea) {
            RenderSection section = viewArea.rawGet(sectionNode);
            if (section != null) {
                return ((IERenderSection) section).ip_getDirtyState();
            }
        }
        return null;
    }
}
