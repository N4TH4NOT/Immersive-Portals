package qouteall.imm_ptl.core.teleportation;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.compat.presence_footsteps_compatibility.PresenceFootstepsInterface;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.collision.PortalCollisionHandler;
import qouteall.imm_ptl.core.ducks.IEClientAvatarState;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Displays the other players and the entities going through portals without any interruption.
 * The server tells the client which portal the entity goes through,
 * then the client transforms everything that it displays.
 * The movement of the local player is handled by {@link ClientTeleportationManager}.
 */
@Environment(EnvType.CLIENT)
public class ClientEntityCrossing {
    private static final Minecraft client = Minecraft.getInstance();
    
    private static final int MAX_WAITING_TICKS = 5;
    
    private record CrossingToOtherDimension(Entity entity, Portal portal, long tickTime) {}
    
    /**
     * When an entity goes to another dimension, the server removes it and then adds a new one with the same id.
     * Use the original object again, to keep its animations.
     */
    private static final Map<Integer, CrossingToOtherDimension> crossingToOtherDimension = new HashMap<>();
    
    private record ExpectedCrossing(Portal portal, int entityAge) {}
    
    /**
     * The client calculates the movement of some entities. Such an entity goes behind the portal
     * before the server tells that it teleported.
     */
    private static final Map<Entity, ExpectedCrossing> expectedCrossings = new WeakHashMap<>();
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> {
            crossingToOtherDimension.clear();
            expectedCrossings.clear();
        });
    }
    
    /** It's called in every tick when the entity is near the portal. */
    public static void checkMovement(Entity entity, Portal portal) {
        if (EntityPortalTransformation.isSimulatedByClient(entity) &&
            portal.canCollideWithEntity(entity) &&
            portal.isMovedThroughPortal(McHelper.getLastTickEyePos(entity), McHelper.getEyePos(entity))
        ) {
            expectedCrossings.put(entity, new ExpectedCrossing(portal, entity.tickCount));
        }
    }
    
    /** @return the portal that the entity already went into although it did not teleport yet */
    public static @Nullable Portal getExpectedPortal(Entity entity) {
        ExpectedCrossing crossing = expectedCrossings.get(entity);
        if (crossing == null) {
            return null;
        }
        Portal portal = crossing.portal;
        if (portal.isRemoved() || portal.level() != entity.level() ||
            entity.tickCount - crossing.entityAge > MAX_WAITING_TICKS ||
            portal.getThisSideState().transformGlobalToLocal(McHelper.getEyePos(entity)).z() > 0
        ) {
            expectedCrossings.remove(entity);
            return null;
        }
        return portal;
    }
    
    /**
     * @return null if a new entity should be created
     */
    public static @Nullable Entity takeEntityFromOtherDimension(ClientLevel newLevel, ClientboundAddEntityPacket packet) {
        CrossingToOtherDimension crossing = crossingToOtherDimension.remove(packet.getId());
        if (crossing == null) {
            return null;
        }
        
        Entity entity = crossing.entity;
        if (!entity.getUUID().equals(packet.getUUID()) ||
            entity.getType() != packet.getType() ||
            crossing.portal.getDestDim() != newLevel.dimension() ||
            ClientTeleportationManager.tickTimeForTeleportation - crossing.tickTime > MAX_WAITING_TICKS
        ) {
            return null;
        }
        
        if (!entity.isRemoved()) {
            ((ClientLevel) entity.level()).removeEntity(entity.getId(), Entity.RemovalReason.CHANGED_DIMENSION);
        }
        ((IEEntity) entity).ip_setWorld(newLevel);
        ((IEEntity) entity).ip_unsetRemoved();
        transformEntity(entity, crossing.portal);
        return entity;
    }
    
    public static void updateReusedEntity(Entity entity, ClientboundAddEntityPacket packet) {
        Vec3 pos = new Vec3(packet.getX(), packet.getY(), packet.getZ());
        entity.syncPacketPositionCodec(pos.x, pos.y, pos.z);
        
        if (EntityPortalTransformation.isSimulatedByClient(entity)) {
            // the calculation of the client may be one tick ahead or behind
            return;
        }
        
        PositionAndRotation target = entity.getInterpolation().target();
        if (target == null) {
            target = entity.storePositionAndRotation();
        }
        // the packets round the yaw
        if (target.position().distanceTo(pos) < 0.001 &&
            Math.abs(Mth.wrapDegrees(target.yRot() - packet.getYRot())) < 3
        ) {
            // it's already going there
            return;
        }
        
        entity.moveOrInterpolateTo(pos, packet.getYRot(), packet.getXRot());
        entity.lerpHeadTo(packet.getYHeadRot());
    }
    
    private static void transformEntity(Entity entity, Portal portal) {
        expectedCrossings.remove(entity);
        
        Vec3 eyePos = McHelper.getEyePos(entity);
        Vec3 lastTickEyePos = McHelper.getLastTickEyePos(entity);
        Vec3 eyeOffset = McHelper.getEyeOffset(entity);
        
        EntityPortalTransformation.transformInterpolation(entity, portal, eyeOffset);
        EntityPortalTransformation.rotateYaw(entity, portal);
        Vec3 newVelocity = portal.transformLocalVec(McHelper.getWorldVelocity(entity));
        Vec3 newEyePos = entity instanceof Projectile projectile ?
            CrossPortalProjectile.getEyePosAfterCrossing(projectile, portal, eyePos) : portal.transformPoint(eyePos);
        McHelper.setWorldVelocity(entity, newVelocity);
        PortalCollisionHandler.updateCollidingPortalAfterTeleportation(
            entity, portal, newEyePos, portal.transformPoint(lastTickEyePos), 1
        );
        CrossPortalProjectile.onCrossed(entity, portal);
        transformCloak(entity, portal);
        PresenceFootstepsInterface.invoker.onEntityCrossed(entity, portal, eyePos);
        
        CrossPortalEntityRenderer.onEntityCrossed(entity, portal);
    }
    
    public static void transformCloak(Entity entity, Portal portal) {
        if (entity instanceof ClientAvatarEntity avatar) {
            ((IEClientAvatarState) avatar.avatarState()).ip_transformCloak(portal::transformPoint);
        }
    }
    
    public static class RemoteCallables {
        /**
         * It's sent before the entity teleports on the server.
         * @param newPos the position after teleporting. Only used if the portal is not loaded on the client.
         */
        public static void onEntityCrossPortal(
            ResourceKey<Level> dimension, int entityId, UUID portalId, Vec3 newPos
        ) {
            ClientLevel world = ClientWorldLoader.getOptionalWorld(dimension);
            if (world == null) {
                return;
            }
            
            Entity entity = world.getEntity(entityId);
            LocalPlayer player = client.player;
            if (entity == null || player == null || entity.getRootVehicle() == player.getRootVehicle()) {
                return;
            }
            
            Portal portal = IPMcHelper.findPortal(world, portalId);
            
            if (portal == null) {
                // avoid interpolating into unloaded chunks
                entity.setPos(newPos);
                entity.getInterpolation().cancel();
                entity.setPos(newPos);
            }
            else if (portal.getDestDim() == dimension) {
                transformEntity(entity, portal);
            }
            else {
                crossingToOtherDimension.put(entityId, new CrossingToOtherDimension(
                    entity, portal, ClientTeleportationManager.tickTimeForTeleportation
                ));
            }
        }
    }
}
