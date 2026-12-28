package qouteall.imm_ptl.core.render;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.state.level.SectionUpdateRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Only the sections that are visible through a portal get built.
 * If the player goes through it and immediately looks into another direction, the other sections would be missing
 * for a short time. So build all sections around the destination when the player is near the portal.
 */
public class DestinationPreparation {
    private static final double PORTAL_DISTANCE = 12;
    private static final int MAX_PORTAL_NUM = 3;
    private static final int MAX_RADIUS = 12;
    private static final int SECTIONS_TO_BUILD_PER_TICK = 40;
    
    /** The offsets of sections, the near ones first. */
    private static final LongArrayList offsets = new LongArrayList();
    private static int offsetsRadius = -1;
    
    public static void init() {
        IPGlobal.POST_CLIENT_TICK_EVENT.register(DestinationPreparation::tick);
    }
    
    private static void tick() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null || !ClientWorldLoader.getIsInitialized() ||
            // it has its own section management
            SodiumInterface.invoker.isSodiumPresent()
        ) {
            return;
        }
        
        updateOffsets(Math.clamp(client.options.getEffectiveRenderDistance(), 2, MAX_RADIUS));
        
        Vec3 eyePos = client.player.getEyePosition();
        List<Vec3> preparedPositions = new ArrayList<>();
        CHelper.getClientNearbyPortals(PORTAL_DISTANCE)
            .filter(portal -> portal.isVisible() && portal.canTeleportEntity(client.player))
            .sorted(Comparator.comparingDouble(portal -> portal.getDistanceToNearestPointInPortal(eyePos)))
            .forEach(portal -> {
                Vec3 destination = portal.transformPoint(eyePos);
                // a portal with two faces consists of two portals that lead to the same place
                if (preparedPositions.size() < MAX_PORTAL_NUM &&
                    preparedPositions.stream().noneMatch(pos -> pos.distanceTo(destination) < 0.1)
                ) {
                    preparedPositions.add(destination);
                    prepare(portal, destination);
                }
            });
    }
    
    private static void updateOffsets(int radius) {
        if (offsetsRadius == radius) {
            return;
        }
        offsetsRadius = radius;
        offsets.clear();
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    if (x * x + y * y + z * z <= radius * radius) {
                        offsets.add(SectionPos.asLong(x, y, z));
                    }
                }
            }
        }
        offsets.sort((a, b) -> Integer.compare(getLengthSquared(a), getLengthSquared(b)));
    }
    
    private static int getLengthSquared(long offset) {
        int x = SectionPos.x(offset);
        int y = SectionPos.y(offset);
        int z = SectionPos.z(offset);
        return x * x + y * y + z * z;
    }
    
    private static void prepare(Portal portal, Vec3 destination) {
        ClientLevel world = ClientWorldLoader.getWorld(portal.getDestDim());
        LevelRenderer levelRenderer = ClientWorldLoader.getWorldRenderer(portal.getDestDim());
        SectionUpdateTracker tracker =
            ClientWorldLoader.getWorldExtractor(portal.getDestDim()).sectionUpdateTracker;
        if (tracker == null || !(levelRenderer.viewArea() instanceof ImmPtlViewArea viewArea)) {
            return;
        }
        
        BlockPos center = BlockPos.containing(destination);
        long centerSection = SectionPos.asLong(center);
        RenderRegionCache regionCache = new RenderRegionCache();
        int num = 0;
        for (int i = 0; i < offsets.size() && num < SECTIONS_TO_BUILD_PER_TICK; i++) {
            long offset = offsets.getLong(i);
            long sectionPos = SectionPos.offset(
                centerSection, SectionPos.x(offset), SectionPos.y(offset), SectionPos.z(offset)
            );
            int sectionY = SectionPos.y(sectionPos);
            if (sectionY < viewArea.minSectionY || sectionY >= viewArea.endSectionY) {
                continue;
            }
            
            ImmPtlViewArea.Column column = viewArea.provideColumn(
                ChunkPos.pack(SectionPos.x(sectionPos), SectionPos.z(sectionPos))
            );
            // avoid being purged
            column.mark = System.nanoTime();
            SectionUpdateTracker.SectionDirtyState dirtyState = tracker.getDirtyState(sectionPos);
            if (dirtyState == null || !dirtyState.isDirty() || !tracker.hasAllNeighbors(world, sectionPos) ||
                !VisibleSectionDiscovery.hasSomethingToRender(
                    world.getChunk(SectionPos.x(sectionPos), SectionPos.z(sectionPos)),
                    column.sections[sectionY - viewArea.minSectionY], sectionY - viewArea.minSectionY
                )
            ) {
                continue;
            }
            
            ((IEWorldRenderer) levelRenderer).ip_deferSectionUpdate(new DeferredSectionUpdate(
                new SectionUpdateRenderState(
                    sectionPos, dirtyState.isDirtyFromPlayer(), regionCache.createRegion(world, sectionPos)
                ),
                // don't build it in the render thread
                null
            ));
            dirtyState.setNotDirty();
            num++;
        }
    }
}
