package qouteall.imm_ptl.core.render.particle;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.NoRenderParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.collision.CollisionHelper;
import qouteall.imm_ptl.core.collision.PortalCollisionHandler;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.ducks.IEPortalParticleLevel;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.q_misc_util.my_util.Plane;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets the particles go through portals.
 * <p>
 * A particle belongs to the side of the portal where its center is. The things that emit particles only know
 * their own side, so a particle that appears behind a portal, seen from its source, is moved to the other side.
 * The drawing is in {@link PortalParticleRendering}.
 * It doesn't handle global portals and mirrors.
 */
@Environment(EnvType.CLIENT)
public class PortalParticles {
    private static final double VISIBLE_DISTANCE = 32;
    private static final double AMBIENT_PORTAL_DISTANCE = 10;
    private static final int MAX_AMBIENT_PORTALS = 3;
    
    private static Map<ClientLevel, List<Portal>> portalsOfLevel = new IdentityHashMap<>();
    private static Map<ClientLevel, List<Portal>> nextPortalsOfLevel = new IdentityHashMap<>();
    
    private static @Nullable Source source;
    
    /**
     * @param expectedPortal If it's not null then the source is behind the portal,
     *                       because it's not yet known that it went through.
     */
    private record Source(ClientLevel level, Vec3 pos, @Nullable Portal expectedPortal) {}
    
    public static void init() {
        Portal.CLIENT_PORTAL_TICK_SIGNAL.register(portal -> {
            if (portal.level() instanceof ClientLevel level && isUsable(portal)) {
                nextPortalsOfLevel.computeIfAbsent(level, l -> new ArrayList<>()).add(portal);
            }
        });
        IPGlobal.POST_CLIENT_TICK_EVENT.register(() -> {
            if (!Minecraft.getInstance().isPaused()) {
                portalsOfLevel = nextPortalsOfLevel;
                nextPortalsOfLevel = new IdentityHashMap<>();
            }
        });
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(PortalParticles::cleanUp);
        ClientWorldLoader.CLIENT_DIMENSION_DYNAMIC_REMOVE_EVENT.register(dim -> cleanUp());
    }
    
    private static void cleanUp() {
        portalsOfLevel = new IdentityHashMap<>();
        nextPortalsOfLevel = new IdentityHashMap<>();
        source = null;
    }
    
    private static boolean isUsable(Portal portal) {
        return !portal.isRemoved() && portal.isVisible() && portal.isTeleportable() &&
            !(portal instanceof Mirror) && !portal.getIsGlobal();
    }
    
    /** The usable portals that are loaded in the level */
    public static List<Portal> getPortals(ClientLevel level) {
        return portalsOfLevel.getOrDefault(level, List.of());
    }
    
    /** The particles that are created in the action come from the position. */
    public static void withSource(ClientLevel level, Vec3 pos, Runnable action) {
        withSource(new Source(level, pos, null), action);
    }
    
    public static void withSource(Entity entity, @Nullable Portal expectedPortal, Runnable action) {
        if (entity.level() instanceof ClientLevel level && !getPortals(level).isEmpty()) {
            withSource(new Source(level, entity.getBoundingBox().getCenter(), expectedPortal), action);
        }
        else {
            action.run();
        }
    }
    
    private static void withSource(@Nullable Source newSource, Runnable action) {
        Source oldSource = source;
        source = newSource;
        try {
            action.run();
        }
        finally {
            source = oldSource;
        }
    }
    
    private static @Nullable Portal getPortalBetweenSourceAnd(ClientLevel level, Vec3 pos) {
        if (source == null || source.level != level) {
            return null;
        }
        Portal expectedPortal = source.expectedPortal;
        if (expectedPortal != null) {
            return expectedPortal.isInFrontOfPortal(pos) ? null : expectedPortal;
        }
        return getPortalBetween(level, source.pos, pos);
    }
    
    private static @Nullable Portal getPortalBetween(ClientLevel level, Vec3 from, Vec3 to) {
        List<Portal> portals = getPortals(level);
        if (portals.isEmpty()) {
            return null;
        }
        
        Portal nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        AABB box = new AABB(from, to);
        for (Portal portal : portals) {
            if (portal.getThinBoundingBox().intersects(box) && !portal.isRemoved()) {
                Vec3 hit = portal.rayTrace(from, to);
                if (hit != null && hit.distanceToSqr(from) < nearestDistance) {
                    nearest = portal;
                    nearestDistance = hit.distanceToSqr(from);
                }
            }
        }
        return nearest;
    }
    
    /**
     * @return whether the particle was created on the other side of a portal
     */
    public static boolean createOnOtherSide(
        ClientLevel level, ParticleOptions options, boolean overrideLimiter, boolean alwaysShow,
        Vec3 pos, Vec3 velocity
    ) {
        Portal portal = getPortalBetweenSourceAnd(level, pos);
        if (portal == null) {
            return false;
        }
        
        ClientLevel newLevel = (ClientLevel) portal.getDestWorld();
        Vec3 newPos = portal.transformPoint(pos);
        // the pitch of the note determines its color
        Vec3 newVelocity = options.getType() == ParticleTypes.NOTE ? velocity : portal.transformLocalVec(velocity);
        withSource((Source) null, () -> withEngineLevel(newLevel, () ->
            ((IEPortalParticleLevel) newLevel).ip_doAddParticle(
                options, overrideLimiter, alwaysShow, newPos.x, newPos.y, newPos.z,
                newVelocity.x, newVelocity.y, newVelocity.z
            )
        ));
        return true;
    }
    
    /** The particles that are created by other particles are in the level of the particle engine. */
    private static void withEngineLevel(ClientLevel level, Runnable action) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel oldLevel = client.particleEngine.level;
        client.particleEngine.level = level;
        try {
            action.run();
        }
        finally {
            client.particleEngine.level = oldLevel;
        }
    }
    
    public static void onParticleAdded(Particle particle) {
        IEPortalParticle ie = (IEPortalParticle) particle;
        if (particle instanceof NoRenderParticle) {
            return;
        }
        Portal portal = getPortalBetweenSourceAnd(ie.ip_getLevel(), ie.ip_getPos());
        if (portal != null) {
            goThroughPortal(particle, portal);
        }
        updateTouchedPortals(particle);
    }
    
    public static void tickParticle(Particle particle, Runnable action) {
        IEPortalParticle ie = (IEPortalParticle) particle;
        ClientLevel level = ie.ip_getLevel();
        Vec3 oldPos = ie.ip_getPos();
        
        if (level == Minecraft.getInstance().particleEngine.level && getPortals(level).isEmpty()) {
            action.run();
        }
        else {
            withEngineLevel(level, () -> withSource(new Source(level, oldPos, null), action));
        }
        
        if (particle.isAlive() && ie.ip_getLevel() == level) {
            Vec3 pos = ie.ip_getPos();
            Portal portal = pos.equals(oldPos) ? null : getPortalBetween(level, oldPos, pos);
            if (portal != null) {
                goThroughPortal(particle, portal);
            }
            updateTouchedPortals(particle);
        }
    }
    
    private static void goThroughPortal(Particle particle, Portal portal) {
        IEPortalParticle ie = (IEPortalParticle) particle;
        ie.ip_setLevel((ClientLevel) portal.getDestWorld());
        ie.ip_setMovement(
            portal.transformPoint(ie.ip_getOldPos()),
            portal.transformPoint(ie.ip_getPos()),
            portal.transformLocalVec(ie.ip_getVelocity())
        );
        if (portal.getScale() != 1 && particle instanceof SingleQuadParticle quad) {
            quad.quadSize *= (float) portal.getScale();
        }
    }
    
    private static void updateTouchedPortals(Particle particle) {
        IEPortalParticle ie = (IEPortalParticle) particle;
        List<Portal> portals = getPortals(ie.ip_getLevel());
        List<Portal> result = List.of();
        if (!portals.isEmpty() && particle instanceof SingleQuadParticle quad) {
            Vec3 pos = ie.ip_getPos();
            // the diagonal of the picture. some particles grow
            double radius = Math.max(quad.getQuadSize(0), quad.getQuadSize(1)) * 1.5 + 0.05;
            AABB box = new AABB(ie.ip_getOldPos(), pos).inflate(radius);
            for (Portal portal : portals) {
                double distance = portal.getDistanceToPlane(pos);
                if (portal.getThinBoundingBox().intersects(box) && !portal.isRemoved() && distance > -1.0E-6) {
                    if (result.isEmpty()) {
                        result = new ArrayList<>(1);
                    }
                    result.add(portal);
                }
            }
        }
        ie.ip_setTouchedPortals(result);
    }
    
    /**
     * The blocks behind a portal are not there for a particle in front of it. The blocks on the other side are.
     *
     * @return null if there is no portal
     */
    public static @Nullable Vec3 collide(Particle particle, Vec3 movement) {
        IEPortalParticle ie = (IEPortalParticle) particle;
        ClientLevel level = ie.ip_getLevel();
        List<Portal> nearbyPortals = getPortals(level);
        if (nearbyPortals.isEmpty()) {
            return null;
        }
        
        AABB box = particle.getBoundingBox();
        AABB stretchedBox = box.expandTowards(movement).inflate(0.01);
        Vec3 pos = ie.ip_getPos();
        List<Portal> portals = nearbyPortals.stream().filter(portal ->
            portal.getThinBoundingBox().intersects(stretchedBox) && !portal.isRemoved() &&
                portal.getPortalShape().canCollideWith(portal, portal.getThisSideState(), pos, stretchedBox)
        ).toList();
        if (portals.isEmpty()) {
            return null;
        }
        
        Vec3 result = CollisionHelper.collideBoundingBox(
            null, movement, box, level, List.of(),
            shape -> PortalCollisionHandler.processThisSideCollisionShape(shape, portals)
        );
        for (Portal portal : portals) {
            AABB otherSideBox = CollisionHelper.transformBox(portal, box);
            if (!portal.getDestWorld().hasChunkAt(BlockPos.containing(otherSideBox.getCenter()))) {
                continue;
            }
            Plane clipping = portal.getInnerClipping();
            result = portal.inverseTransformLocalVec(CollisionHelper.collideBoundingBox(
                null, portal.transformLocalVec(result), otherSideBox, portal.getDestWorld(), List.of(),
                shape -> clipping == null ? shape :
                    CollisionHelper.clipVoxelShape(shape, clipping.pos(), clipping.normal())
            ));
        }
        return new Vec3(
            CollisionHelper.fixCoordinateFloatingPointError(movement.x, result.x),
            CollisionHelper.fixCoordinateFloatingPointError(movement.y, result.y),
            CollisionHelper.fixCoordinateFloatingPointError(movement.z, result.z)
        );
    }
    
    /**
     * The particles that are far from the camera are not created.
     *
     * @return the square of the shortest distance, which may go through a portal
     */
    public static double getSqrDistanceToCamera(ClientLevel level, Vec3 pos, double sqrDistance) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !(player.level() instanceof ClientLevel cameraLevel)) {
            return sqrDistance;
        }
        
        double result = level == cameraLevel ? sqrDistance : Double.MAX_VALUE;
        if (result <= VISIBLE_DISTANCE * VISIBLE_DISTANCE) {
            return result;
        }
        
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.mainCamera().position();
        for (Portal portal : getPortals(cameraLevel)) {
            if (portal.getDestDim() == level.dimension() &&
                portal.getThinBoundingBox().distanceToSqr(cameraPos) < VISIBLE_DISTANCE * VISIBLE_DISTANCE
            ) {
                double scale = portal.getScale();
                result = Math.min(result, portal.transformPoint(cameraPos).distanceToSqr(pos) / (scale * scale));
            }
        }
        return result;
    }
    
    /**
     * Minecraft only does it around the player.
     * The torches on the other side of a portal should have flames too.
     */
    public static void tickAmbientParticles() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        
        Vec3 playerPos = player.position();
        record Place(ClientLevel level, Vec3 center) {}
        List<Place> places = new ArrayList<>();
        places.add(new Place((ClientLevel) player.level(), playerPos));
        
        CHelper.getClientNearbyPortals(AMBIENT_PORTAL_DISTANCE)
            .sorted((a, b) -> Double.compare(
                a.getDistanceToNearestPointInPortal(playerPos), b.getDistanceToNearestPointInPortal(playerPos)
            ))
            .forEach(portal -> {
                Place place = new Place((ClientLevel) portal.getDestWorld(), portal.transformPoint(playerPos));
                if (places.size() <= MAX_AMBIENT_PORTALS && places.stream().noneMatch(other ->
                    other.level == place.level && other.center.distanceToSqr(place.center) < 16 * 16
                )) {
                    places.add(place);
                }
            });
        
        for (Place place : places.subList(1, places.size())) {
            BlockPos center = BlockPos.containing(place.center);
            ClientWorldLoader.withSwitchedWorld(
                place.level, () -> place.level.animateTick(center.getX(), center.getY(), center.getZ())
            );
        }
    }
    
    /**
     * An item flies to the player that picks it up. The player may go through a portal in the meantime.
     *
     * @return the position of the target seen from the particle
     */
    public static Vec3 getTargetPos(Particle particle, Entity target, Vec3 targetPos) {
        IEPortalParticle ie = (IEPortalParticle) particle;
        Vec3 pos = ie.ip_getPos();
        double maxSqrDistance = 8 * 8;
        if (target.level() == ie.ip_getLevel() && targetPos.distanceToSqr(pos) < maxSqrDistance) {
            return targetPos;
        }
        for (Portal portal : getPortals(ie.ip_getLevel())) {
            if (portal.getDestWorld() == target.level()) {
                Vec3 result = portal.inverseTransformPoint(targetPos);
                if (result.distanceToSqr(pos) < maxSqrDistance) {
                    return result;
                }
            }
        }
        return targetPos;
    }
}
