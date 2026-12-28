package qouteall.imm_ptl.core.chunk_loading;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.entity.Entity;
import qouteall.dimlib.api.DimensionAPI;
import qouteall.imm_ptl.core.ducks.IEChunkMap;
import qouteall.imm_ptl.core.ducks.IETrackedEntity;
import qouteall.imm_ptl.core.network.PacketRedirection;

public class EntitySync {
    
    public static void init() {
        DimensionAPI.SERVER_PRE_REMOVE_DIMENSION_EVENT.register(EntitySync::forceRemoveDimension);
    }
    
    /**
     * Replace the entity part of {@link ChunkMap#tick()}
     * regarding the players in all dimensions
     */
    public static void update(MinecraftServer server) {
        Profiler.get().push("ip_entity_tracking_update");
        
        for (ServerLevel world : server.getAllLevels()) {
            PacketRedirection.withForceRedirect(
                world,
                () -> {
                    ChunkMap chunkMap = world.getChunkSource().chunkMap;
                    Int2ObjectMap<ChunkMap.TrackedEntity> entityTrackerMap =
                        ((IEChunkMap) chunkMap).ip_getEntityTrackerMap();
                    
                    for (ChunkMap.TrackedEntity trackedEntity : entityTrackerMap.values()) {
                        IETrackedEntity ieTrackedEntity = (IETrackedEntity) trackedEntity;
                        ieTrackedEntity.ip_updateEntityTrackingStatus();
                    }
                }
            );
        }
        
        Profiler.get().pop();
    }
    
    /**
     * Replace {@link ChunkMap#sendEntityChanges()}
     */
    public static void tick(MinecraftServer server) {
        Profiler.get().push("ip_entity_tracking_tick");
        
        for (ServerLevel world : server.getAllLevels()) {
            PacketRedirection.withForceRedirect(
                world,
                () -> {
                    ChunkMap chunkMap = world.getChunkSource().chunkMap;
                    Int2ObjectMap<ChunkMap.TrackedEntity> entityTrackerMap =
                        ((IEChunkMap) chunkMap).ip_getEntityTrackerMap();
                    DistanceManager distanceManager = chunkMap.getDistanceManager();
                    
                    for (ChunkMap.TrackedEntity trackedEntity : entityTrackerMap.values()) {
                        IETrackedEntity ieTrackedEntity = (IETrackedEntity) trackedEntity;
                        Entity entity = ieTrackedEntity.ip_getEntity();
                        
                        SectionPos sectionPos = SectionPos.of(entity);
                        boolean sectionPosChanged = !sectionPos.equals(ieTrackedEntity.ip_getLastSectionPos());
                        if (sectionPosChanged) {
                            ieTrackedEntity.ip_setLastSectionPos(sectionPos);
                        }
                        
                        if (sectionPosChanged || entity.needsSync ||
                            distanceManager.inEntityTickingRange(entity.chunkPosition().pack())
                        ) {
                            ieTrackedEntity.ip_sendChanges();
                        }
                    }
                }
            );
        }
        
        Profiler.get().pop();
    }
    
    private static void forceRemoveDimension(ServerLevel world) {
    
    }
    
}
