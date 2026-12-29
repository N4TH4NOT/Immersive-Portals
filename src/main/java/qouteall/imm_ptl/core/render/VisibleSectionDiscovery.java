package qouteall.imm_ptl.core.render;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.chunk_loading.PerformanceLevel;
import qouteall.imm_ptl.core.ducks.IERenderSection;
import qouteall.imm_ptl.core.miscellaneous.ClientPerformanceMonitor;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.nether_portal.BlockTraverse;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

import java.util.ArrayDeque;
import java.util.List;

/**
 * Discover visible sections by breadth-first traverse, for portal rendering.
 * Probably faster than vanilla (because no cave culling and garbage object allocation).
 * No multi-threading because portal rendering camera views are very dynamic which is not suitable for that.
 * No cave culling because vanilla has a multithreaded cave culling that's hard to integrate with portal rendering.
 * The cave culling is conditionally enabled with Sodium: {@link PortalRendering#shouldEnableSodiumCaveCulling()}
 */
@Environment(EnvType.CLIENT)
public class VisibleSectionDiscovery {
    /**
     * In vanilla, the sections in that distance are treated as nearby
     * {@link net.minecraft.client.renderer.SectionOcclusionGraph#addSectionsInFrustum}
     */
    private static final int nearbySectionDistance = 32 / 16;
    
    private static ClientLevel world;
    private static ImmPtlViewArea builtChunks;
    private static Frustum vanillaFrustum;
    private static List<RenderSection> resultHolder;
    private static List<RenderSection> nearbyResultHolder;
    private static final ArrayDeque<RenderSection> tempQueue = new ArrayDeque<>();
    private static SectionPos cameraSectionPos;
    private static long timeMark;
    private static int viewDistance;
    
    public static void discoverVisibleSections(
        ClientLevel world_,
        ImmPtlViewArea builtChunks_,
        Camera camera,
        Frustum vanillaFrustum_,
        List<RenderSection> resultHolder_,
        List<RenderSection> nearbyResultHolder_
    ) {
        world = world_;
        builtChunks = builtChunks_;
        vanillaFrustum = vanillaFrustum_;
        resultHolder = resultHolder_;
        nearbyResultHolder = nearbyResultHolder_;
        
        resultHolder.clear();
        nearbyResultHolder.clear();
        tempQueue.clear();
        
        Vec3 cameraPos = camera.position();
        updateViewDistance(cameraPos);
        
        timeMark = System.nanoTime();
        
        cameraSectionPos = SectionPos.of(BlockPos.containing(cameraPos));
        
        SectionPos modifiedVisibleSectionIterationOrigin = null;
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            modifiedVisibleSectionIterationOrigin = renderingPortal.getPortalShape()
                .getModifiedVisibleSectionIterationOrigin(renderingPortal, cameraPos);
        }
        
        if (modifiedVisibleSectionIterationOrigin != null) {
            checkSection(
                modifiedVisibleSectionIterationOrigin.getX(),
                modifiedVisibleSectionIterationOrigin.getY(),
                modifiedVisibleSectionIterationOrigin.getZ(),
                true
            );
        }
        else if (cameraPos.y < world.getMinY()) {
            discoverBottomOrTopLayerVisibleChunks(builtChunks.minSectionY);
        }
        else if (cameraPos.y > world.getMaxY() + 1) {
            discoverBottomOrTopLayerVisibleChunks(builtChunks.endSectionY - 1);
        }
        else {
            checkSection(
                cameraSectionPos.x(),
                cameraSectionPos.y(),
                cameraSectionPos.z(),
                true
            );
        }
        
        // breadth-first searching
        while (!tempQueue.isEmpty()) {
            long curr = tempQueue.poll().getSectionNode();
            int cx = SectionPos.x(curr);
            int cy = SectionPos.y(curr);
            int cz = SectionPos.z(curr);
            
            checkSection(cx + 1, cy, cz, false);
            checkSection(cx - 1, cy, cz, false);
            checkSection(cx, cy + 1, cz, false);
            checkSection(cx, cy - 1, cz, false);
            checkSection(cx, cy, cz + 1, false);
            checkSection(cx, cy, cz - 1, false);
        }
        
        cleanUp();
    }
    
    private static void updateViewDistance(Vec3 cameraPos) {
        int distance = WorldRenderInfo.getRenderDistance();
        if (!PortalRendering.isRendering()) {
            viewDistance = distance;
            return;
        }
        Portal portal = PortalRendering.getRenderingPortal();
        double distanceToPortal = portal.getDistanceToNearestPointInPortal(
            portal.inverseTransformPoint(cameraPos)
        ) * Math.max(1, portal.getScale());
        viewDistance = PerformanceLevel.getPortalRenderingDistance(
            ClientPerformanceMonitor.level, distance, (int) Math.ceil(distanceToPortal / 16)
        );
    }
    
    // NOTE the vanilla frustum culling code may wrongly cull the first section
    private static boolean isVisible(RenderSection builtChunk) {
        return vanillaFrustum.isVisible(builtChunk.getBoundingBox());
    }
    
    private static void discoverBottomOrTopLayerVisibleChunks(int cy) {
        BlockTraverse.<Object>searchOnPlane(
            cameraSectionPos.x(),
            cameraSectionPos.z(),
            viewDistance - 1,
            (cx, cz) -> {
                checkSection(cx, cy, cz, false);
                return null;
            }
        );
    }
    
    private static void checkSection(int cx, int cy, int cz, boolean skipFrustumTest) {
        if (Math.abs(cx - cameraSectionPos.x()) > viewDistance) {
            return;
        }
        if (Math.abs(cy - cameraSectionPos.y()) > viewDistance) {
            return;
        }
        if (Math.abs(cz - cameraSectionPos.z()) > viewDistance) {
            return;
        }
        if (cy < builtChunks.minSectionY || cy >= builtChunks.endSectionY) {
            return;
        }
        
        ImmPtlViewArea.Column column = builtChunks.provideColumn(ChunkPos.pack(cx, cz));
        if (column.mark != timeMark) {
            column.mark = timeMark;
            column.chunk = getLoadedChunk(cx, cz);
        }
        
        int sectionIndex = cy - builtChunks.minSectionY;
        RenderSection builtChunk = column.sections[sectionIndex];
        IERenderSection ieRenderSection = (IERenderSection) builtChunk;
        if (ieRenderSection.portal_getMark() != timeMark) {
            ieRenderSection.portal_setMark(timeMark);// mark it checked
            if (skipFrustumTest || isVisible(builtChunk)) {
                tempQueue.add(builtChunk);
                if (hasSomethingToRender(column.chunk, builtChunk, sectionIndex)) {
                    addToResult(cx, cy, cz, builtChunk);
                }
            }
        }
    }
    
    private static @Nullable LevelChunk getLoadedChunk(int cx, int cz) {
        return world.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
    }
    
    /**
     * Same as {@link net.minecraft.client.renderer.SectionOcclusionGraph}, the sections that only contain air
     * are not built. They are treated as being built, otherwise the entities in them would not be rendered.
     */
    static boolean hasSomethingToRender(
        @Nullable LevelChunk chunk, RenderSection builtChunk, int sectionIndex
    ) {
        if (chunk == null) {
            return false;
        }
        
        SectionMesh mesh = builtChunk.getSectionMesh();
        if (mesh == CompiledSectionMesh.UNCOMPILED || mesh == CompiledSectionMesh.EMPTY) {
            if (chunk.getSection(sectionIndex).hasOnlyAir()) {
                if (builtChunk.sectionMesh.compareAndSet(
                    CompiledSectionMesh.UNCOMPILED, CompiledSectionMesh.EMPTY
                )) {
                    builtChunk.updateUploadTime();
                }
                return false;
            }
        }
        
        return true;
    }
    
    private static void addToResult(int cx, int cy, int cz, RenderSection builtChunk) {
        resultHolder.add(builtChunk);
        
        if (Math.abs(cx - cameraSectionPos.x()) <= nearbySectionDistance &&
            Math.abs(cy - cameraSectionPos.y()) <= nearbySectionDistance &&
            Math.abs(cz - cameraSectionPos.z()) <= nearbySectionDistance
        ) {
            nearbyResultHolder.add(builtChunk);
        }
    }
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(VisibleSectionDiscovery::cleanUp);
        
        ClientWorldLoader.CLIENT_DIMENSION_DYNAMIC_REMOVE_EVENT.register((dim) -> {
            cleanUp();
        });
    }
    
    // avoid memory leak
    private static void cleanUp() {
        world = null;
        resultHolder = null;
        nearbyResultHolder = null;
        builtChunks = null;
        vanillaFrustum = null;
    }
    
}
