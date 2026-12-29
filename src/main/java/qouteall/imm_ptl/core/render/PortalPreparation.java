package qouteall.imm_ptl.core.render;

import com.google.common.collect.MapMaker;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.q_misc_util.Helper;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Only the sections that are visible in a view get built. When the player turns around or comes around a corner and
 * then sees a portal for the first time, the world in the portal would be missing for a short time.
 * So the world in the portals that are not visible is rendered without displaying it, until its sections are built.
 * It's done for at most one portal per frame. If everything is built then nothing is rendered.
 *
 * @see DestinationPreparation it's for what the player sees after going through a portal
 */
@Environment(EnvType.CLIENT)
public class PortalPreparation {
    /** Only the sections in that distance to the destination are prepared. The unit is sections. */
    private static final int RADIUS = 2;
    /** The portals in that distance to the destination are also prepared. */
    private static final double NESTED_PORTAL_RANGE = 16;
    private static final int MAX_CHECKS_PER_FRAME = 4;
    
    private static final long CHECK_INTERVAL = Helper.secondToNano(0.5);
    /** The sections are built by other threads. */
    private static final long FIRST_RETRY_INTERVAL = Helper.secondToNano(0.02);
    private static final long MAX_RETRY_INTERVAL = Helper.secondToNano(2);
    
    private static class State {
        private long nextCheckTime = 0;
        private long retryInterval = FIRST_RETRY_INTERVAL;
    }
    
    /** @param cameraPos the position in front of the portal from which its world should be rendered */
    public record Task(Portal portal, Vec3 cameraPos) {
        public Vec3 getCameraPosInPortal() {
            return portal.transformPoint(cameraPos);
        }
        
        /** The camera looks at the center of the portal. */
        public Matrix4f getViewRotation() {
            Vec3 direction = portal.getDestPos().subtract(getCameraPosInPortal()).normalize();
            Vec3 up = Math.abs(direction.y) > 0.99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            return new Matrix4f().lookAlong(direction.toVector3f(), up.toVector3f());
        }
    }
    
    private static final Map<Portal, State> states = new MapMaker().weakKeys().makeMap();
    private static int lastFrame = -1;
    private static boolean isPreparing = false;
    
    /** @return whether the view that is being rendered is not displayed */
    public static boolean isPreparing() {
        return isPreparing;
    }
    
    public static void run(Runnable rendering) {
        isPreparing = true;
        try {
            rendering.run();
        }
        finally {
            isPreparing = false;
        }
    }
    
    /**
     * @param portals the portals that are not visible in the current view
     * @return what should be rendered now, or null if there is nothing to do in this frame
     */
    public static @Nullable Task findTask(List<Portal> portals, Vec3 eyePos) {
        if (portals.isEmpty() || isPreparing || lastFrame == RenderStates.frameIndex) {
            return null;
        }
        long now = System.nanoTime();
        List<Portal> portalsToCheck = portals.stream()
            .filter(portal -> getState(portal).nextCheckTime <= now)
            .sorted(Comparator.comparingDouble(portal -> portal.getDistanceToNearestPointInPortal(eyePos)))
            .limit(MAX_CHECKS_PER_FRAME)
            .toList();
        for (Portal portal : portalsToCheck) {
            State state = getState(portal);
            Vec3 cameraPos = findCameraPos(portal, eyePos, true);
            if (cameraPos != null) {
                state.nextCheckTime = now + state.retryInterval;
                state.retryInterval = Math.min(state.retryInterval * 2, MAX_RETRY_INTERVAL);
                lastFrame = RenderStates.frameIndex;
                return new Task(portal, cameraPos);
            }
            state.nextCheckTime = now + CHECK_INTERVAL;
            state.retryInterval = FIRST_RETRY_INTERVAL;
        }
        return null;
    }
    
    private static State getState(Portal portal) {
        return states.computeIfAbsent(portal, key -> new State());
    }
    
    /** @return whether a portal in the view that is being prepared should also be prepared */
    public static boolean isUnprepared(Portal portal, Vec3 eyePos) {
        return findCameraPos(portal, eyePos, false) != null;
    }
    
    /** @return a position from which sections are visible that are not built, or null if everything is built */
    private static @Nullable Vec3 findCameraPos(Portal portal, Vec3 eyePos, boolean checksNestedPortals) {
        // The player can also come from another direction. In front of the portal, more of its world is visible.
        double distance = Math.max(portal.getWidth(), portal.getHeight()) / 2;
        Vec3 nearPos = portal.getOriginPos().add(portal.getNormal().scale(distance));
        for (Vec3 pos : new Vec3[]{eyePos, nearPos}) {
            if (hasUnbuiltSections(portal, pos)) {
                return pos;
            }
        }
        if (!checksNestedPortals || ClientWorldLoader.getOptionalWorld(portal.getDestDim()) == null) {
            return null;
        }
        List<Portal> nestedPortals = McHelper.findEntitiesRough(
            Portal.class, ClientWorldLoader.getWorld(portal.getDestDim()), portal.getDestPos(),
            1, nested -> nested.isVisible() && nested.isPortalValid()
        );
        for (Vec3 pos : new Vec3[]{eyePos, nearPos}) {
            Vec3 posInPortal = portal.transformPoint(pos);
            for (Portal nested : nestedPortals) {
                Vec3 center = nested.getOriginPos();
                if (center.distanceTo(portal.getDestPos()) < NESTED_PORTAL_RANGE &&
                    center.subtract(portal.getDestPos()).dot(portal.getContentDirection()) > 0.1 &&
                    nested.isRoughlyVisibleTo(posInPortal) && hasUnbuiltSections(nested, posInPortal)
                ) {
                    return pos;
                }
            }
        }
        return null;
    }
    
    private static boolean hasUnbuiltSections(Portal portal, Vec3 cameraPos) {
        ClientLevel level = ClientWorldLoader.getOptionalWorld(portal.getDestDim());
        if (level == null) {
            return false;
        }
        SectionPos center = SectionPos.of(BlockPos.containing(portal.getDestPos()));
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                if (!PortalArrival.canBeBuilt(level, SectionPos.asLong(center.x() + x, 0, center.z() + z))) {
                    continue;
                }
                for (int y = -RADIUS; y <= RADIUS; y++) {
                    long section = SectionPos.asLong(center.x() + x, center.y() + y, center.z() + z);
                    if (PortalArrival.hasBlocks(level, section) && !PortalArrival.isBuilt(level, section) &&
                        !PortalArrival.isHeldBack(level, section) &&
                        PortalArrival.isVisibleThrough(portal, section, cameraPos)
                    ) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
