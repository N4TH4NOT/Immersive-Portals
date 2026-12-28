package qouteall.imm_ptl.test.client;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ducks.IEChunkMap;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;
import qouteall.imm_ptl.test.mixin.ServerEntityAccessor;
import qouteall.imm_ptl.test.mixin.ServerGamePacketListenerAccessor;
import qouteall.imm_ptl.test.mixin.TrackedEntityAccessor;

import java.util.UUID;
import java.util.function.Predicate;

/** A player without a client. It's moved like by the packets of a client. */
public class OtherPlayer {
    public static final UUID ID = new UUID(1, 2);
    
    public final ServerPlayer player;
    
    public OtherPlayer(MinecraftServer server) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
            new GameProfile(ID, "other_player"), false
        );
        player = new ServerPlayer(
            server, server.overworld(), cookie.gameProfile(), cookie.clientInformation()
        );
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
    }
    
    /** Moves it to the start without a portal. */
    public void place(ServerLevel level, Vec3 pos, float yaw) {
        if (player.level() != level) {
            player.teleport(new TeleportTransition(
                level, Vec3.ZERO, Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING
            ));
        }
        player.setPos(pos);
        player.setDeltaMovement(Vec3.ZERO);
        // it has no client that confirms the position
        ((ServerGamePacketListenerAccessor) player.connection).ip_setAwaitingPositionFromClient(null);
        player.setXRot(0);
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setOnGround(true);
    }
    
    public void move(Vec3 pos, float yaw) {
        player.setPos(pos);
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
    }
    
    /** It should already be behind the portal. */
    public void cross(Predicate<Portal> filter) {
        Portal portal = player.level().getEntitiesOfClass(
            Portal.class, player.getBoundingBox().inflate(1), filter
        ).getFirst();
        ServerTeleportationManager.of(player.level().getServer()).onPlayerTeleportedInClient(
            player, player.level().dimension(), player.getEyePosition(), portal.getUUID()
        );
    }
    
    /** The position of most entities is not sent in every tick. */
    public static void alignPackets(Entity entity) {
        ChunkMap.TrackedEntity trackedEntity = ((IEChunkMap) ((ServerLevel) entity.level()).getChunkSource().chunkMap)
            .ip_getEntityTrackerMap().get(entity.getId());
        ((ServerEntityAccessor) ((TrackedEntityAccessor) trackedEntity).ip_getServerEntity()).ip_setTickCount(0);
    }
}
