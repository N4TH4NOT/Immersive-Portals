package qouteall.imm_ptl.core.chunk_loading;

import qouteall.q_misc_util.Helper;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;
import java.util.PriorityQueue;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.q_misc_util.my_util.LimitedLogger;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class ChunkVisibility {
    private static final LimitedLogger limitedLogger = new LimitedLogger(1);
    
    private static final int portalLoadingRange = 48;
    /** The chunks at the edge of the loaded area are not displayed, so one chunk would not be enough. */
    private static final int MIN_RADIUS = 2;
    /**
     * The other destinations are not loaded for one player. The nearest ones have priority.
     * The two sides of a portal and the portals next to each other often lead to the same chunk.
     */
    private static final int MAX_DESTINATION_NUM = 100;
    private static final int MAX_PORTAL_NUM = 400;
    public static final int secondaryPortalLoadingRange = 16;
    
    public static ChunkLoader playerDirectLoader(ServerPlayer player) {
        return new ChunkLoader(
            new DimensionalChunkPos(
                player.level().dimension(),
                player.chunkPosition()
            ),
            McHelper.getPlayerLoadDistance(player)
        );
    }
    
    private static int getDirectLoadingDistance(int renderDistance, double distanceToPortal) {
        if (distanceToPortal < 5) {
            return renderDistance;
        }
        if (distanceToPortal < 15) {
            return (renderDistance * 2) / 3;
        }
        return Math.max(MIN_RADIUS, renderDistance / 3);
    }
    
    private static int getCappedLoadingDistance(
        Portal portal, ServerPlayer player, int targetLoadingDistance
    ) {
        PerformanceLevel performanceLevel =
            ImmPtlChunkTracking.getPlayerInfo(player).performanceLevel;
        int cap1 = PerformanceLevel.getIndirectLoadingRadiusCap(performanceLevel);
        int cap2 = IPGlobal.indirectLoadingRadiusCap;
        int cap3 = PerformanceLevel.getIndirectLoadingRadiusCap(ServerPerformanceMonitor.getLevel());
        
        int cap = Math.min(cap1, cap2);
        
        // load more for scaling portal
        if (portal.getScale() > 2) {
            cap *= 2;
        }
        
        int cappedLoadingDistance = Math.min(targetLoadingDistance, cap);
        
        return cappedLoadingDistance;
    }
    
    public static List<Portal> getNearbyPortals(
        ServerLevel world, Vec3 pos, Predicate<Portal> predicate,
        int radiusChunks, int radiusChunksForGlobalPortals
    ) {
        List<Portal> result = McHelper.findEntitiesRough(
            Portal.class,
            world,
            pos,
            radiusChunks,
            predicate
        );
        
        for (Portal globalPortal : GlobalPortalStorage.getGlobalPortals(world)) {
            double distance = globalPortal.getDistanceToNearestPointInPortal(pos);
            if (distance < radiusChunksForGlobalPortals * 16) {
                result.add(globalPortal);
            }
        }
        
        return result;
    }
    
    private static ChunkLoader getGeneralDirectPortalLoader(
        ServerPlayer player, Portal portal
    ) {
        if (portal.getIsGlobal()) {
            int renderDistance = Math.min(
                IPGlobal.indirectLoadingRadiusCap * 2,
                //load a little more to make dimension stack more complete
                Math.max(
                    2,
                    McHelper.getPlayerLoadDistance(player) -
                        Math.floorDiv((int) portal.getDistanceToNearestPointInPortal(player.position()), 16)
                )
            );
            
            return new ChunkLoader(
                new DimensionalChunkPos(
                    portal.getDestDim(),
                    ChunkPos.containing(BlockPos.containing(
                        portal.transformPoint(player.position())
                    ))
                ),
                renderDistance
            );
        }
        else {
            int loadDistance = McHelper.getPlayerLoadDistance(player);
            double distance = portal.getDistanceToNearestPointInPortal(player.position());
            
            // load more for up scaling portal
            if (portal.getScaling() > 2 && distance < 5) {
                loadDistance = (int) ((portal.getDestAreaRadiusEstimation() * 1.4) / 16);
            }
            
            return new ChunkLoader(
                new DimensionalChunkPos(
                    portal.getDestDim(),
                    ChunkPos.containing(BlockPos.containing(portal.getDestPos()))
                ),
                getCappedLoadingDistance(
                    portal, player,
                    getDirectLoadingDistance(loadDistance, distance)
                )
            );
        }
    }
    
    private static ChunkLoader getGeneralPortalIndirectLoader(
        ServerPlayer player,
        Vec3 transformedPos,
        Portal portal
    ) {
        int loadDistance = McHelper.getPlayerLoadDistance(player);
        
        if (portal.getIsGlobal()) {
            int renderDistance = Math.min(
                IPGlobal.indirectLoadingRadiusCap,
                loadDistance / 3
            );
            return new ChunkLoader(
                new DimensionalChunkPos(
                    portal.getDestDim(),
                    ChunkPos.containing(BlockPos.containing(transformedPos))
                ),
                renderDistance
            );
        }
        else {
            return new ChunkLoader(
                new DimensionalChunkPos(
                    portal.getDestDim(),
                    ChunkPos.containing(BlockPos.containing(portal.getDestPos()))
                ),
                getCappedLoadingDistance(
                    portal, player, Math.max(MIN_RADIUS, loadDistance / 4)
                )
            );
        }
    }
    
    /** @param layer 1 if the player can see the portal without looking through another one */
    private record VisiblePortal(Portal portal, Vec3 viewPos, double distance, int layer) {}
    
    //includes:
    //1.player direct loader
    //2.loaders from the portals that are directly visible
    //3.loaders from the portals that are indirectly visible through portals
    public static void foreachBaseChunkLoaders(
        ServerPlayer player, Consumer<ChunkLoader> func
    ) {
        func.accept(playerDirectLoader(player));
        
        // The nearest ones first. The distance of an indirectly visible portal is the distance that it seems to have.
        PriorityQueue<VisiblePortal> queue = new PriorityQueue<>(
            Comparator.comparingDouble(VisiblePortal::distance)
        );
        Set<Portal> visited = new ReferenceOpenHashSet<>();
        Set<DimensionalChunkPos> destinations = new HashSet<>();
        
        addVisiblePortals(
            player, (ServerLevel) player.level(), player.position(),
            McHelper.getPlayerLoadDistance(player), 256, 1, portal -> true, queue
        );
        
        int nestedRangeChunks = PerformanceLevel.getIndirectVisiblePortalRangeChunks(
            ImmPtlChunkTracking.getPlayerInfo(player).performanceLevel, ServerPerformanceMonitor.getLevel()
        );
        
        while (!queue.isEmpty()) {
            VisiblePortal visiblePortal = queue.poll();
            Portal portal = visiblePortal.portal;
            if (!visited.add(portal)) {
                continue;
            }
            
            Vec3 transformedViewPos = portal.transformPoint(visiblePortal.viewPos);
            ChunkLoader chunkLoader = visiblePortal.layer == 1 ?
                getGeneralDirectPortalLoader(player, portal) :
                getGeneralPortalIndirectLoader(player, transformedViewPos, portal);
            destinations.add(chunkLoader.getCenter());
            if (destinations.size() > MAX_DESTINATION_NUM || visited.size() > MAX_PORTAL_NUM) {
                limitedLogger.log(
                    "There are many portals near %s in %s. The destinations of the farthest ones are not loaded."
                        .formatted(player.position(), player.level().dimension().identifier())
                );
                break;
            }
            func.accept(chunkLoader);
            
            if (nestedRangeChunks > 0 && visiblePortal.layer < IPGlobal.maxPortalLayer) {
                Vec3 destPos = portal.getDestPos();
                Vec3 contentDirection = portal.getContentDirection();
                addVisiblePortals(
                    player, (ServerLevel) portal.getDestinationWorld(), transformedViewPos,
                    nestedRangeChunks, 32, visiblePortal.layer + 1,
                    inner -> !visited.contains(inner) && (
                        inner.getIsGlobal() ||
                            Arrays.stream(Helper.eightVerticesOf(inner.getThinBoundingBox())).anyMatch(
                                pos -> pos.subtract(destPos).dot(contentDirection) > 0.1
                            )
                    ), queue
                );
            }
        }
    }
    
    private static void addVisiblePortals(
        ServerPlayer player, ServerLevel level, Vec3 viewPos,
        int radiusChunks, int radiusChunksForGlobalPortals, int layer,
        Predicate<Portal> predicate, PriorityQueue<VisiblePortal> queue
    ) {
        List<Portal> portals = getNearbyPortals(
            level, viewPos, portal -> portal.broadcastToPlayer(player),
            radiusChunks, radiusChunksForGlobalPortals
        );
        for (Portal portal : portals) {
            if (portal.getDestinationWorld() != null && predicate.test(portal)) {
                queue.add(new VisiblePortal(portal, viewPos, portal.getDistanceToNearestPointInPortal(viewPos), layer));
            }
        }
    }
    
}
