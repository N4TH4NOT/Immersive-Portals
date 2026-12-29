package qouteall.imm_ptl.core.chunk_loading;

import qouteall.imm_ptl.core.ducks.IEWorld;
import qouteall.imm_ptl.core.ducks.IETrackedEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Portal;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl;
import net.fabricmc.fabric.impl.attachment.sync.AttachmentChange;
import net.fabricmc.fabric.impl.attachment.sync.AttachmentSync;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchStartPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.apache.commons.lang3.Validate;
import org.apache.commons.lang3.mutable.MutableInt;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.ducks.IEChunkMap;
import qouteall.imm_ptl.core.miscellaneous.IPVanillaCopy;
import qouteall.imm_ptl.core.network.PacketRedirection;
import qouteall.q_misc_util.Helper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Per-player chunk-loading related info.
 * Also do chunk packet sending throttling {@link PlayerChunkSender}
 */
@SuppressWarnings({"JavadocReference", "DanglingJavadoc", "UnstableApiUsage"})
public class PlayerChunkLoading {
    
    private static final Logger LOGGER = LogUtils.getLogger();
    
    /**
     * Gets cleared in {@link ImmPtlChunkTracking#updateForPlayer(ServerPlayer)} and re-calculated
     */
    public final Set<ResourceKey<Level>> visibleDimensions = new ObjectOpenHashSet<>();
    
    /**
     * Per-player chunk loaders. Added and removed via the API.
     */
    public final ArrayList<ChunkLoader> additionalChunkLoaders = new ArrayList<>();
    
    public final ArrayList<ObjectArrayList<ImmPtlChunkTracking.PlayerWatchRecord>> distanceToPendingChunks =
        new ArrayList<>();
    
    public int loadedChunks = 0;
    
    // normally chunk loading will update following to an interval
    // but if this is true, it will immediately update next tick
    public boolean shouldUpdateImmediately = false;
    
    public PerformanceLevel performanceLevel = PerformanceLevel.good;
    
    /**
     * Do similar functionality as {@link PlayerChunkSender},
     * but for multi-dim and non-near-loading-only
     */
    public final boolean isMemoryConnection;
    private float desiredChunksPerTick = 9.0F;
    
    /** In ticks. A chunk is sent after that time even if the destination of a portal can't be loaded. */
    private static final int MAX_WAITING_TIME = 60;
    
    private float batchQuota;
    private int unacknowledgedBatches;
    private int maxUnacknowledgedBatches = 1;
    
    public PlayerChunkLoading(boolean isMemoryConnection) {
        this.isMemoryConnection = isMemoryConnection;
    }
    
    /**
     * one chunk may mark pending loading multiple times with different distanceToSource
     */
    public void markPendingLoading(ImmPtlChunkTracking.PlayerWatchRecord record) {
        Helper.arrayListComputeIfAbsent(
            distanceToPendingChunks,
            record.distanceToSource,
            ObjectArrayList::new
        ).add(record);
    }
    
    /**
     * {@link PlayerChunkSender#sendNextChunks(ServerPlayer)}
     */
    @IPVanillaCopy
    public void doChunkSending(ServerPlayer serverPlayer) {
        if (this.unacknowledgedBatches >= this.maxUnacknowledgedBatches) {
            return;
        }
        
        if (isMemoryConnection) {
            this.batchQuota = 256;
        }
        else {
            this.batchQuota = Math.min(
                this.batchQuota + this.desiredChunksPerTick,
                Math.max(1.0F, this.desiredChunksPerTick)
            );
            
            if (this.batchQuota < 1.0F) {
                return;
            }
        }
        
        ServerGamePacketListenerImpl connection = serverPlayer.connection;
        MinecraftServer server = serverPlayer.level().getServer();
        
        int maxSendNum = (int) Math.floor(batchQuota);
        Validate.isTrue(maxSendNum != 0);
        
        MutableInt sentNum = new MutableInt(0);
        for (var recs : distanceToPendingChunks) {
            if (recs == null || recs.isEmpty()) {
                continue;
            }
            
            if (sentNum.getValue() >= maxSendNum) {
                break;
            }
            
            Helper.removeIfWithEarlyExit(recs, (record, shouldStop) -> {
                // chunk unloaded, remove
                if (!record.isValid) {
                    return true;
                }
                
                // already loaded to player, remove
                if (record.isLoadedToPlayer) {
                    return true;
                }
                
                ServerLevel world = server.getLevel(record.dimension);
                if (world == null) {
                    LOGGER.error(
                        "Missing dimension when flushing pending loading {}",
                        record.dimension.identifier()
                    );
                    return true;
                }
                
                ChunkMap chunkMap = world.getChunkSource().chunkMap;
                ChunkHolder chunkHolder = ((IEChunkMap) chunkMap).ip_getChunkHolder(record.chunkPos);
                
                if (chunkHolder == null) {
                    return false; // skip
                }
                
                LevelChunk tickingChunk = chunkHolder.getTickingChunk();
                
                // skip that chunk if not yet loaded
                if (tickingChunk == null) {
                    return false;
                }
                
                if (isWaitingForPortals(serverPlayer, world, record)) {
                    return false;
                }
                
                record.isLoadedToPlayer = true;
                
                if (sentNum.getValue() == 0) {
                    ++this.unacknowledgedBatches;
                    connection.send(ClientboundChunkBatchStartPacket.INSTANCE);
                }
                sentNum.increment();
                
                sendChunkPacket(
                    connection, world, tickingChunk
                );
                sendEntities(world, record);
                
                if (sentNum.getValue() >= maxSendNum) {
                    shouldStop.setValue(true);
                }
                
                return true; // remove from list
            });
        }
        
        if (sentNum.getValue() != 0) {
            connection.send(new ClientboundChunkBatchFinishedPacket(sentNum.getValue()));
        }
        
        this.batchQuota -= (float) sentNum.getValue();
    }
    
    /**
     * The terrain, the portals in it and the terrain behind these portals should appear at the same time.
     * If the destination is also a chunk with a portal then both have to be loaded on the server but not sent.
     * So two chunks never wait for each other.
     */
    private boolean isWaitingForPortals(
        ServerPlayer player, ServerLevel level, ImmPtlChunkTracking.PlayerWatchRecord record
    ) {
        int time = level.getServer().getTickCount();
        if (record.waitingSince == -1) {
            record.waitingSince = time;
        }
        int waitingTime = time - record.waitingSince;
        if (waitingTime > MAX_WAITING_TIME) {
            return false;
        }
        if (!level.areEntitiesLoaded(record.chunkPos)) {
            return true;
        }
        
        for (Portal portal : getEntitiesInChunk(Portal.class, level, record.chunkPos)) {
            ServerLevel destLevel = level.getServer().getLevel(portal.getDestDim());
            if (destLevel == null || !portal.broadcastToPlayer(player)) {
                continue;
            }
            long destChunkPos = ChunkPos.pack(BlockPos.containing(portal.getDestPos()));
            var destRecords = ImmPtlChunkTracking.getWatchRecordForChunk(
                portal.getDestDim(), ChunkPos.getX(destChunkPos), ChunkPos.getZ(destChunkPos)
            );
            var destRecord = destRecords == null ? null : destRecords.get(player);
            if (destRecord == null) {
                // the portal was loaded after the last update of the visible chunks
                if (waitingTime < 2) {
                    shouldUpdateImmediately = true;
                    return true;
                }
            }
            else if (!destRecord.isLoadedToPlayer) {
                ChunkHolder chunkHolder =
                    ((IEChunkMap) destLevel.getChunkSource().chunkMap).ip_getChunkHolder(destChunkPos);
                if (chunkHolder == null || chunkHolder.getTickingChunk() == null) {
                    return true;
                }
            }
        }
        return false;
    }
    
    /** Normally it's updated only sometimes. {@link EntitySync#update(MinecraftServer)} */
    private static void sendEntities(ServerLevel level, ImmPtlChunkTracking.PlayerWatchRecord record) {
        var trackedEntities = ((IEChunkMap) level.getChunkSource().chunkMap).ip_getEntityTrackerMap();
        for (Entity entity : getEntitiesInChunk(Entity.class, level, record.chunkPos)) {
            if (trackedEntities.get(entity.getId()) instanceof IETrackedEntity trackedEntity) {
                trackedEntity.ip_updateEntityTrackingStatus();
            }
        }
    }
    
    private static <T extends Entity> List<T> getEntitiesInChunk(
        Class<T> entityClass, ServerLevel level, long chunkPos
    ) {
        int x = ChunkPos.getX(chunkPos);
        int z = ChunkPos.getZ(chunkPos);
        return McHelper.findEntities(
            entityClass, ((IEWorld) level).portal_getEntityLookup(),
            x, x, level.getMinSectionY(), level.getMaxSectionY(), z, z, entity -> true
        );
    }
    
    /**
     * {@link PlayerChunkSender#sendChunk(ServerGamePacketListenerImpl, ServerLevel, LevelChunk)}
     */
    @IPVanillaCopy
    private static void sendChunkPacket(
        ServerGamePacketListenerImpl serverGamePacketListenerImpl,
        ServerLevel serverLevel,
        LevelChunk levelChunk
    ) {
        PacketRedirection.withForceRedirect(
            serverLevel,
            () -> {
                serverGamePacketListenerImpl.send(
                    new ClientboundLevelChunkWithLightPacket(
                        levelChunk, serverLevel.getLightEngine(), null, null
                    )
                );
                
                onSendPacket(serverGamePacketListenerImpl, levelChunk);
            }
        );
    }
    
    /**
     * Fabric API's mixin {@link net.fabricmc.fabric.mixin.attachment.ChunkDataSenderMixin}
     * is cancelled in {@link qouteall.imm_ptl.core.mixin.common.chunk_sync.MixinPlayerChunkSender}.
     * So manually implement it here.
     * */
    @IPVanillaCopy
    private static void onSendPacket(ServerGamePacketListenerImpl listener, LevelChunk chunk) {
        ServerPlayer player = listener.player;
        
        List<AttachmentChange> changes = new ArrayList<>();
        ((AttachmentTargetImpl) chunk).fabric_computeInitialSyncChanges(player, changes::add);
        
        if (!changes.isEmpty()) {
            AttachmentSync.trySync(changes, player);
        }
    }
    
    /**
     * {@link PlayerChunkSender#onChunkBatchReceivedByClient(float)}
     */
    @IPVanillaCopy
    public void onChunkBatchReceivedByClient(float clientDesiredChunkPerTick) {
        --this.unacknowledgedBatches;
        this.desiredChunksPerTick = Double.isNaN((double) clientDesiredChunkPerTick) ?
            0.01F : Math.clamp(clientDesiredChunkPerTick, 0.01F, 64.0F);
        if (this.unacknowledgedBatches == 0) {
            this.batchQuota = 1.0F;
        }
        
        this.maxUnacknowledgedBatches = 10;
    }
}
