package qouteall.imm_ptl.core.mixin.common.other_sync;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.network.PacketRedirection;

@Mixin(ServerLevel.class)
public class MixinServerLevel_Particle {
    /** Minecraft only sends it to the players that are near. Also send it to the ones that see it through a portal. */
    @Inject(
        method = "sendParticles(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDIDDDDDDLnet/minecraft/network/protocol/game/ClientboundLevelParticlesPacket$RandomizationType;)I",
        at = @At("RETURN")
    )
    private void onSendParticles(
        ParticleOptions particle, boolean overrideLimiter, boolean alwaysShow,
        double x, double y, double z, int count, double xDist, double yDist, double zDist,
        double xSpeed, double ySpeed, double zSpeed,
        ClientboundLevelParticlesPacket.RandomizationType randomizationType,
        CallbackInfoReturnable<Integer> cir, @Local ClientboundLevelParticlesPacket packet
    ) {
        ServerLevel level = (ServerLevel) (Object) this;
        Vec3 pos = new Vec3(x, y, z);
        ChunkPos chunkPos = ChunkPos.containing(BlockPos.containing(pos));
        var records = ImmPtlChunkTracking.getWatchRecordForChunk(level.dimension(), chunkPos.x(), chunkPos.z());
        if (records == null) {
            return;
        }
        
        double range = overrideLimiter ? 512 : 32;
        for (ServerPlayer player : records.keySet()) {
            boolean isAlreadySent = player.level() == level && player.blockPosition().closerToCenterThan(pos, range);
            if (!isAlreadySent && ImmPtlChunkTracking.isPlayerWatchingChunkWithinRadius(
                player, level.dimension(), chunkPos.x(), chunkPos.z(), (int) range + 16
            )) {
                PacketRedirection.sendRedirectedMessage(player, level.dimension(), packet);
            }
        }
    }
}
