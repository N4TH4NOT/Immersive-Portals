package qouteall.imm_ptl.core.teleportation;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.compat.sound_physics_compatibility.SoundPhysicsInterface;
import qouteall.imm_ptl.core.ducks.IESoundEngine;
import qouteall.imm_ptl.core.mixin.client.sound.IESoundManager;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Moves the sounds from behind portals to the place where they seem to come from.
 * If the source is visible, it's the place where the source is seen.
 * Otherwise the sound goes around the edge of the portal.
 */
@Environment(EnvType.CLIENT)
public class CrossPortalSound {
    private static final Minecraft client = Minecraft.getInstance();
    
    /** Most sounds are audible within 16 blocks. Jukeboxes are audible within 64 blocks. */
    private static final double MAX_DISTANCE = 64;
    private static final int MAX_PORTALS = 3;
    
    /** The middle of an entity that goes through a portal can still be on the other side of the plane. */
    private static final double ENTITY_TOLERANCE = 1;
    private static final double POINT_TOLERANCE = 0.1;
    
    private static final Vec3 INAUDIBLE_POS = new Vec3(0, 1.0E6, 0);
    
    /** The dimensions of the sounds that don't belong to an entity */
    private static final Map<SoundInstance, ClientLevel> soundWorlds = new WeakHashMap<>();
    
    /** The portals that the player went through since the listener was updated */
    private static final List<PointTransformation> crossings = new ArrayList<>();
    private static boolean isListenerForceMoved = false;
    
    public interface EntitySound {
        Entity ip_getEntity();
    }
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> {
            soundWorlds.clear();
            crossings.clear();
            isListenerForceMoved = false;
        });
    }
    
    public static void recordSoundWorld(SoundInstance sound, Level world) {
        if (world instanceof ClientLevel clientLevel) {
            soundWorlds.putIfAbsent(sound, clientLevel);
        }
    }
    
    public static void onSoundStart(SoundInstance sound) {
        // the world is switched when handling packets of another dimension
        if (client.level != null) {
            recordSoundWorld(sound, client.level);
        }
    }
    
    /** @param portal null if the player was teleported without a portal */
    public static void onPlayerTeleported(@Nullable Portal portal) {
        if (portal == null) {
            isListenerForceMoved = true;
        }
        else {
            crossings.add(PointTransformation.of(portal));
        }
    }
    
    /**
     * The sounds that are being played move together with the listener when the player goes through a portal,
     * so nothing changes for the listener.
     */
    public static void onUpdateListener(Camera camera) {
        if (!camera.isInitialized()) {
            return;
        }
        SoundPhysicsInterface.invoker.onUpdateListener(camera.position());
        
        if (crossings.isEmpty() && !isListenerForceMoved) {
            return;
        }
        IESoundEngine soundEngine =
            (IESoundEngine) ((IESoundManager) client.getSoundManager()).ip_getSoundEngine();
        if (IPGlobal.enableCrossPortalSound) {
            if (isListenerForceMoved) {
                soundEngine.ip_updatePositions();
            }
            else {
                soundEngine.ip_transformPositions(List.copyOf(crossings));
            }
        }
        crossings.clear();
        isListenerForceMoved = false;
    }
    
    /** Between two frames, the player can already be behind the portal without being teleported yet. */
    public static Vec3 getListenerPos(LocalPlayer player) {
        Vec3 lastEyePos = ClientTeleportationManager.getLastPlayerEyePos();
        return lastEyePos == null ? player.getEyePosition() : lastEyePos;
    }
    
    /** @return the position that the sound engine should use */
    public static Vec3 getApparentPosition(SoundInstance sound) {
        Vec3 pos = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        if (!IPGlobal.enableCrossPortalSound || client.player == null ||
            sound.isRelative() || sound.getAttenuation() == SoundInstance.Attenuation.NONE
        ) {
            return pos;
        }
        
        Vec3 result;
        if (sound instanceof EntitySound entitySound) {
            result = getApparentPosition(entitySound.ip_getEntity().level(), pos, ENTITY_TOLERANCE);
        }
        else {
            ClientLevel world = soundWorlds.get(sound);
            result = world == null ? pos : getApparentPosition(world, pos, POINT_TOLERANCE);
        }
        return result == null ? INAUDIBLE_POS : result;
    }
    
    public static @Nullable Vec3 getApparentPosition(Level soundWorld, Vec3 soundPos) {
        return getApparentPosition(soundWorld, soundPos, POINT_TOLERANCE);
    }
    
    public static @Nullable Vec3 getApparentPosition(Entity entity) {
        return getApparentPosition(entity.level(), entity.position(), ENTITY_TOLERANCE);
    }
    
    /**
     * @return null if the sound cannot reach the player
     */
    private static @Nullable Vec3 getApparentPosition(Level soundWorld, Vec3 soundPos, double tolerance) {
        LocalPlayer player = client.player;
        if (player == null) {
            return soundPos;
        }
        
        Vec3 listenerPos = getListenerPos(player);
        Search search = new Search(soundWorld, soundPos, listenerPos, tolerance);
        if (soundWorld == player.level()) {
            // a sound of this dimension is never hidden, like in vanilla
            search.nearestPos = soundPos;
            search.nearestDistance = Math.min(MAX_DISTANCE, soundPos.distanceTo(listenerPos));
        }
        search.visit(player.level(), listenerPos, 1, List.of());
        return search.nearestPos;
    }
    
    /** The entities on the other side of portals, not including the ones that are near without portals. */
    public static Set<Entity> getEntitiesThroughPortals(double range, Predicate<? super Entity> predicate) {
        Set<Entity> result = new LinkedHashSet<>();
        LocalPlayer player = client.player;
        if (player != null) {
            visitEntities(player.level(), getListenerPos(player), range, 1, 0, predicate, result);
        }
        return result;
    }
    
    private static void visitEntities(
        Level world, Vec3 viewPos, double range, double scale, int depth,
        Predicate<? super Entity> predicate, Set<Entity> result
    ) {
        if (depth >= MAX_PORTALS) {
            return;
        }
        for (Portal portal : getPortalsInRange(world, viewPos, range * scale)) {
            Vec3 newViewPos = portal.transformPoint(viewPos);
            double newScale = scale * portal.getScaling();
            double newRange = range * newScale;
            for (Entity entity : portal.getDestWorld().getEntities(
                client.player, new AABB(newViewPos, newViewPos).inflate(newRange), predicate
            )) {
                if (portal.isOnDestinationSide(entity.position(), -ENTITY_TOLERANCE)) {
                    result.add(entity);
                }
            }
            visitEntities(portal.getDestWorld(), newViewPos, range, newScale, depth + 1, predicate, result);
        }
    }
    
    /** @param viewPos where the listener would be if there was no portal */
    public static List<Portal> getPortalsInRange(Level world, Vec3 viewPos, double range) {
        double limitedRange = Math.min(range, MAX_DISTANCE);
        return IPMcHelper.getNearbyPortalList(
            world, viewPos, Math.ceil(limitedRange),
            portal -> !(portal instanceof Mirror) && portal.isVisible() && portal.isInFrontOfPortal(viewPos) &&
                portal.getDistanceToNearestPointInPortal(viewPos) <= limitedRange
        );
    }
    
    private static class Search {
        private final Level soundWorld;
        private final Vec3 soundPos;
        private final Vec3 listenerPos;
        private final double tolerance;
        private double nearestDistance = MAX_DISTANCE;
        private @Nullable Vec3 nearestPos;
        
        private Search(Level soundWorld, Vec3 soundPos, Vec3 listenerPos, double tolerance) {
            this.soundWorld = soundWorld;
            this.soundPos = soundPos;
            this.listenerPos = listenerPos;
            this.tolerance = tolerance;
        }
        
        private void accept(Vec3 pos, double distance) {
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearestPos = pos;
            }
        }
        
        private void visit(Level world, Vec3 viewPos, double scale, List<Portal> portals) {
            if (portals.size() >= MAX_PORTALS) {
                return;
            }
            for (Portal portal : getPortalsInRange(world, viewPos, nearestDistance * scale)) {
                List<Portal> newPortals = new ArrayList<>(portals);
                newPortals.add(portal);
                Level newWorld = portal.getDestWorld();
                
                if (newWorld == soundWorld && portal.isOnDestinationSide(soundPos, -tolerance)) {
                    evaluate(newPortals);
                }
                visit(newWorld, portal.transformPoint(viewPos), scale * portal.getScaling(), newPortals);
            }
        }
        
        private void evaluate(List<Portal> portals) {
            // the position of the source, in the coordinate of every side
            List<Vec3> positions = new ArrayList<>();
            Vec3 pos = soundPos;
            for (Portal portal : portals.reversed()) {
                pos = portal.inverseTransformPoint(pos);
                positions.addFirst(pos);
            }
            
            boolean isVisible = true;
            double distance = 0;
            double scale = 1;
            Vec3 direction = Vec3.ZERO;
            Vec3 currentPos = listenerPos;
            for (int i = 0; i < portals.size(); i++) {
                Portal portal = portals.get(i);
                Vec3 straightPoint = getPointOnPlane(portal, currentPos, positions.get(i));
                Vec3 point = portal.getNearestPointInPortal(straightPoint);
                if (point.distanceToSqr(straightPoint) > 1.0E-6) {
                    isVisible = false;
                }
                if (i == 0) {
                    direction = point.subtract(listenerPos);
                }
                distance += point.distanceTo(currentPos) / scale;
                scale *= portal.getScaling();
                currentPos = portal.transformPoint(point);
            }
            distance += currentPos.distanceTo(soundPos) / scale;
            
            if (isVisible || direction.lengthSqr() < 1.0E-6) {
                accept(positions.getFirst(), distance);
            }
            else {
                accept(listenerPos.add(direction.normalize().scale(distance)), distance);
            }
        }
        
        private static Vec3 getPointOnPlane(Portal portal, Vec3 from, Vec3 to) {
            double fromDistance = portal.getDistanceToPlane(from);
            double toDistance = -portal.getDistanceToPlane(to);
            if (fromDistance > 0 && toDistance > 0) {
                return from.lerp(to, fromDistance / (fromDistance + toDistance));
            }
            // it's going through the portal
            return to.add(portal.getNormal().scale(toDistance));
        }
    }
}
