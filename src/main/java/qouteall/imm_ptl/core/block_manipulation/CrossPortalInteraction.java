package qouteall.imm_ptl.core.block_manipulation;

import com.mojang.logging.LogUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.network.PacketRedirection;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Attacks entities and interacts with entities that are seen through portals. */
public class CrossPortalInteraction {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    /** The number of portals between the player and the target */
    public static final int MAX_PORTALS = 4;
    
    /** Vanilla also accepts 3 more blocks because the client and the server are not exactly in sync. */
    private static final double RANGE_TOLERANCE = 3;
    
    /**
     * @param targetWorld null if it's not known
     * @return whether the distance to the box is small enough when looking through the nearby portals
     */
    public static boolean canReachThroughPortals(
        Player player, @Nullable Level targetWorld, AABB box, double range
    ) {
        return BlockManipulationServer.canDoCrossPortalInteractionEvent.invoker().test(player) &&
            canReachThroughPortals(player, targetWorld, player.level(), player.getEyePosition(), box, range, MAX_PORTALS);
    }
    
    private static boolean canReachThroughPortals(
        Player player, @Nullable Level targetWorld,
        Level world, Vec3 eyePos, AABB box, double range, int remainingPortals
    ) {
        if (remainingPortals == 0) {
            return false;
        }
        
        return getReachablePortals(player, world, eyePos, range).stream().anyMatch(portal -> {
            Vec3 newEyePos = portal.transformPoint(eyePos);
            double newRange = range * portal.getScaling();
            Level newWorld = portal.getDestWorld();
            if ((targetWorld == null || targetWorld == newWorld) &&
                box.distanceToSqr(newEyePos) < newRange * newRange
            ) {
                return true;
            }
            return newWorld != null &&
                canReachThroughPortals(player, targetWorld, newWorld, newEyePos, box, newRange, remainingPortals - 1);
        });
    }
    
    static List<Portal> getReachablePortals(Player player, Level world, Vec3 eyePos, double range) {
        return IPMcHelper.getNearbyPortals(world, eyePos, range)
            .filter(portal -> portal.isInteractableBy(player) &&
                portal.isInFrontOfPortal(eyePos) &&
                portal.getDistanceToNearestPointInPortal(eyePos) < range)
            .toList();
    }
    
    /**
     * Runs vanilla code as if the player was at the side of the target, without any portal in between.
     * So the distance, the direction of the knockback and the position of the sounds are right.
     */
    public static void runBehindPortals(Player player, List<Portal> portals, Runnable action) {
        if (portals.isEmpty()) {
            action.run();
            return;
        }
        
        Level oldWorld = player.level();
        Vec3 oldPos = player.position();
        AABB oldBox = player.getBoundingBox();
        Vec3 oldVelocity = player.getDeltaMovement();
        float oldYaw = player.getYRot();
        float oldPitch = player.getXRot();
        float oldHeadYaw = player.getYHeadRot();
        
        Vec3 eyePos = player.getEyePosition();
        Vec3 viewVector = Vec3.directionFromRotation(oldPitch, oldYaw);
        Vec3 velocity = oldVelocity;
        for (Portal portal : portals) {
            eyePos = portal.transformPoint(eyePos);
            viewVector = portal.transformLocalVecNonScale(viewVector);
            velocity = portal.transformLocalVecNonScale(velocity);
        }
        Vec3 pos = eyePos.subtract(McHelper.getEyeOffset(player));
        float yaw = (float) Math.toDegrees(Math.atan2(-viewVector.x, viewVector.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(viewVector.y, viewVector.horizontalDistance()));
        Level world = portals.getLast().getDestWorld();
        
        ((IEEntity) player).ip_setWorld(world);
        ((IEEntity) player).ip_setPositionWithoutTriggeringCallback(pos);
        player.setBoundingBox(oldBox.move(pos.subtract(oldPos)));
        player.setDeltaMovement(velocity);
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.setYHeadRot(yaw);
        
        if (player instanceof ServerPlayer) {
            serverPlayerBehindPortals = player;
        }
        
        try {
            action.run();
        }
        finally {
            if (player instanceof ServerPlayer) {
                serverPlayerBehindPortals = null;
            }
            
            Vec3 newVelocity = player.getDeltaMovement();
            if (newVelocity.equals(velocity)) {
                newVelocity = oldVelocity;
            }
            else {
                for (Portal portal : portals.reversed()) {
                    newVelocity = portal.inverseTransformLocalVecNonScale(newVelocity);
                }
            }
            
            ((IEEntity) player).ip_setWorld(oldWorld);
            ((IEEntity) player).ip_setPositionWithoutTriggeringCallback(oldPos);
            player.setBoundingBox(oldBox);
            player.setDeltaMovement(newVelocity);
            player.setYRot(oldYaw);
            player.setXRot(oldPitch);
            player.setYHeadRot(oldHeadYaw);
            
            if (player instanceof ServerPlayer serverPlayer && vehicleToRide != null) {
                Entity vehicle = vehicleToRide;
                vehicleToRide = null;
                ServerTeleportationManager.of(serverPlayer.level().getServer()).forceTeleportPlayer(
                    serverPlayer, vehicle.level().dimension(), vehicle.position()
                );
                serverPlayer.startRiding(vehicle, false, true);
            }
        }
    }
    
    // only used by the server thread
    private static @Nullable Player serverPlayerBehindPortals;
    private static @Nullable Entity vehicleToRide;
    
    /**
     * Riding something behind a portal moves the player to the other side.
     * It's delayed because the player is only temporarily there.
     */
    public static boolean delayRiding(ServerPlayer player, Entity vehicle) {
        if (player != serverPlayerBehindPortals) {
            return false;
        }
        vehicleToRide = vehicle;
        return true;
    }
    
    static void writePortals(FriendlyByteBuf buf, List<Portal> portals) {
        buf.writeVarInt(portals.size());
        portals.forEach(portal -> buf.writeUUID(portal.getUUID()));
    }
    
    /** @return the portals between the player and the target. It's empty if the player can't reach them. */
    static List<Portal> readPortals(FriendlyByteBuf buf, ServerPlayer player, double range) {
        int portalNum = buf.readVarInt();
        if (portalNum <= 0 || portalNum > MAX_PORTALS) {
            LOGGER.error("Invalid cross-portal interaction packet from {}", player);
            return List.of();
        }
        List<UUID> portalIds = new ArrayList<>();
        for (int i = 0; i < portalNum; i++) {
            portalIds.add(buf.readUUID());
        }
        List<Portal> portals = findPortals(player, portalIds, range + RANGE_TOLERANCE);
        if (portals == null) {
            LOGGER.error("Reject cross-portal interaction of {} through {}", player, portalIds);
            return List.of();
        }
        return portals;
    }
    
    private static @Nullable List<Portal> findPortals(ServerPlayer player, List<UUID> portalIds, double range) {
        if (!BlockManipulationServer.canDoCrossPortalInteractionEvent.invoker().test(player)) {
            return null;
        }
        
        List<Portal> result = new ArrayList<>();
        Level world = player.level();
        Vec3 eyePos = player.getEyePosition();
        for (UUID portalId : portalIds) {
            Portal portal = IPMcHelper.findPortal(world, portalId);
            if (portal == null || !portal.isInteractableBy(player) ||
                portal.getDistanceToNearestPointInPortal(eyePos) > range
            ) {
                return null;
            }
            result.add(portal);
            eyePos = portal.transformPoint(eyePos);
            range *= portal.getScaling();
            world = portal.getDestWorld();
            if (world == null) {
                return null;
            }
        }
        return result;
    }
    
    public enum PacketType {
        ATTACK, INTERACT, STAB, PICK_ITEM
    }
    
    public static class RemoteCallables {
        /**
         * The packet contains the portals between the player and the target, and then a vanilla packet.
         */
        public static void processEntityInteractionPacket(ServerPlayer player, byte[] packetBytes) {
            FriendlyByteBuf buf = IPMcHelper.bytesToBuf(packetBytes);
            PacketType type = buf.readEnum(PacketType.class);
            List<Portal> portals = readPortals(buf, player, Math.max(
                player.entityInteractionRange(),
                player.getAttackRangeWith(player.getMainHandItem()).effectiveMaxRange(player)
            ));
            if (portals.isEmpty()) {
                return;
            }
            
            // The handlers of vanilla check the distance
            Runnable handling = switch (type) {
                case ATTACK -> {
                    var packet = ServerboundAttackPacket.STREAM_CODEC.decode(buf);
                    yield () -> player.connection.handleAttack(packet);
                }
                case INTERACT -> {
                    var packet = ServerboundInteractPacket.STREAM_CODEC.decode(buf);
                    yield () -> player.connection.handleInteract(packet);
                }
                case STAB -> {
                    var packet = ServerboundPlayerActionPacket.STREAM_CODEC.decode(buf);
                    yield packet.getAction() == ServerboundPlayerActionPacket.Action.STAB ?
                        () -> player.connection.handlePlayerAction(packet) : () -> {};
                }
                case PICK_ITEM -> {
                    var packet = ServerboundPickItemFromEntityPacket.STREAM_CODEC.decode(buf);
                    yield () -> player.connection.handlePickItemFromEntity(packet);
                }
            };
            
            runBehindPortals(player, portals, () -> PacketRedirection.withForceRedirect(
                (ServerLevel) player.level(), handling
            ));
        }
        
    }
}
