package qouteall.imm_ptl.core.mixin.common.debug;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.debug.DebugSubscription;
import net.minecraft.util.debug.LevelDebugSynchronizers;
import net.minecraft.util.debug.ServerDebugSubscribers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.network.PacketRedirection;

/**
 * The debug information of a dimension can be sent to players that see it through a portal.
 */
@Mixin(LevelDebugSynchronizers.class)
public class MixinLevelDebugSynchronizers {
    @Shadow
    @Final
    private ServerLevel level;
    
    @WrapMethod(method = "tick")
    private void wrapTick(ServerDebugSubscribers serverSubscribers, Operation<Void> original) {
        PacketRedirection.withForceRedirect(level, () -> original.call(serverSubscribers));
    }
    
    @WrapMethod(method = "startTrackingChunk")
    private void wrapStartTrackingChunk(ServerPlayer player, ChunkPos chunkPos, Operation<Void> original) {
        PacketRedirection.withForceRedirect(level, () -> original.call(player, chunkPos));
    }
    
    @WrapMethod(method = "startTrackingEntity")
    private void wrapStartTrackingEntity(ServerPlayer player, Entity entity, Operation<Void> original) {
        PacketRedirection.withForceRedirect(level, () -> original.call(player, entity));
    }
    
    @WrapMethod(
        method = "broadcastToTracking(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/util/debug/DebugSubscription;Lnet/minecraft/network/protocol/Packet;)V"
    )
    private void wrapBroadcastToTracking(
        ChunkPos trackedChunk, DebugSubscription<?> subscription,
        Packet<? super ClientGamePacketListener> packet, Operation<Void> original
    ) {
        PacketRedirection.withForceRedirect(level, () -> original.call(trackedChunk, subscription, packet));
    }
}
