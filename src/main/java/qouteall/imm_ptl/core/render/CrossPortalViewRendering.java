package qouteall.imm_ptl.core.render;

import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import com.mojang.datafixers.util.Pair;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalUtils;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.q_misc_util.my_util.RayTraceResult;

import java.util.ArrayList;
import java.util.List;

/**
 * The camera is not always on the same side of the portals as the head of the player:
 * in third person view, or when the view bobbing moves the camera through a portal
 * before the player goes through it.
 * The camera position of vanilla is the end of a straight line that starts at the head.
 * If that line goes through portals, the world is rendered from the other side of them.
 */
public class CrossPortalViewRendering {
    public static final Minecraft client = Minecraft.getInstance();
    
    private static final int MAX_PORTAL_NUM = 8;
    
    /** Near the last portal the view bobbing can still move the camera back. */
    private static final double MIN_EXIT_DISTANCE = 0.5;
    
    /**
     * Leads back through the last portal of the player if that portal only works in one direction.
     * In third person view the camera still has to follow the player through it.
     */
    private static @Nullable Portal exitPortal;
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> exitPortal = null);
    }
    
    public static void onPlayerTeleported(Portal portal) {
        exitPortal = PortalManipulation.createMissingReversePortal(portal);
    }
    
    private static void updateExitPortal(Vec3 headPos, Path path) {
        if (exitPortal != null && !path.portals.contains(exitPortal) && (
            exitPortal.level() != client.level ||
                headPos.subtract(exitPortal.getOriginPos()).dot(exitPortal.getNormal()) > MIN_EXIT_DISTANCE
        )) {
            exitPortal = null;
        }
    }
    
    /**
     * In third person view the camera looks back at the player.
     * It would only see the back of a portal that doesn't lead back.
     */
    private static boolean canCameraGoThrough(Portal portal) {
        return client.options.getCameraType().isFirstPerson() || portal instanceof Mirror ||
            PortalManipulation.findReversePortal(portal) != null;
    }
    
    /** Follows a straight line through portals. */
    private static class Path {
        final Entity entity;
        final List<Portal> portals = new ArrayList<>();
        Level level;
        Vec3 pos;
        
        Path(Entity entity, Level level, Vec3 pos) {
            this.entity = entity;
            this.level = level;
            this.pos = pos;
        }
        
        /** Applies the portals that were passed to a point that is relative to the start of the path. */
        Vec3 transform(Vec3 point) {
            for (Portal portal : portals) {
                point = portal.transformPoint(point);
            }
            return point;
        }
        
        /**
         * @param target      relative to the start of the path
         * @param checkBlocks stop at the first block that blocks the view
         * @return how much of the way was gone, between 0 and 1
         */
        double moveTo(Vec3 target, boolean checkBlocks) {
            double progress = 0;
            while (true) {
                Vec3 end = transform(target);
                double length = pos.distanceTo(end);
                if (length < 1e-7) {
                    pos = end;
                    return 1;
                }
                
                Pair<Portal, RayTraceResult> portalHit = portals.size() >= MAX_PORTAL_NUM ? null :
                    PortalUtils.raytracePortals(
                        level, pos, end, true, CrossPortalViewRendering::canCameraGoThrough
                    ).orElse(null);
                if (portalHit != null && !portalHit.getFirst().canTeleportEntity(entity)) {
                    portalHit = null;
                }
                Portal portal = portalHit == null ? null : portalHit.getFirst();
                Vec3 segmentEnd = portalHit == null ? end : portalHit.getSecond().hitPos();
                
                if (portals.isEmpty() && exitPortal != null && exitPortal.level() == level) {
                    Vec3 exitHit = exitPortal.rayTrace(pos, end);
                    if (exitHit != null && exitHit.distanceToSqr(pos) <= segmentEnd.distanceToSqr(pos)) {
                        portal = exitPortal;
                        segmentEnd = exitHit;
                    }
                }
                
                if (checkBlocks) {
                    // the surface of a block behind the portal can be exactly on the portal
                    Vec3 blockCheckEnd = portal == null ? segmentEnd : segmentEnd.lerp(
                        pos, Math.min(1, 0.0001 / Math.max(0.0001, segmentEnd.distanceTo(pos)))
                    );
                    BlockHitResult blockHit = level.clip(new ClipContext(
                        pos, blockCheckEnd, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity
                    ));
                    if (blockHit.getType() == HitResult.Type.BLOCK) {
                        double ratio = blockHit.getLocation().distanceTo(pos) / length;
                        pos = blockHit.getLocation();
                        return progress + (1 - progress) * ratio;
                    }
                }
                
                if (portal == null) {
                    pos = end;
                    return 1;
                }
                
                progress += (1 - progress) * (segmentEnd.distanceTo(pos) / length);
                portals.add(portal);
                level = portal.getDestinationWorld();
                Vec3 direction = transform(target).subtract(portal.transformPoint(segmentEnd)).normalize();
                // avoid touching the portal on the other side
                pos = portal.transformPoint(segmentEnd).add(direction.scale(0.0001));
            }
        }
    }
    
    /**
     * Vanilla only checks the blocks in the dimension of the player. It would collide with blocks behind portals.
     * @param head the start of the straight line to the camera
     * @param from a point near the head
     */
    public static BlockHitResult clipCameraPath(
        Entity entity, Level level, Vec3 head, Vec3 from, Vec3 to, BlockHitResult vanillaResult
    ) {
        if (!IPGlobal.enableCrossPortalView) {
            return vanillaResult;
        }
        
        Path path = new Path(entity, level, head);
        path.moveTo(from, false);
        double progress = path.moveTo(to, true);
        
        if (path.portals.isEmpty()) {
            boolean startsInsideWall = PortalUtils.raytracePortals(
                level, head, from, true, portal -> !canCameraGoThrough(portal)
            ).isPresent();
            // the wall can be directly behind the portal
            return !startsInsideWall ? vanillaResult : level.clip(new ClipContext(
                head, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity
            ));
        }
        
        Vec3 location = from.lerp(to, progress);
        if (progress >= 1) {
            return BlockHitResult.miss(location, vanillaResult.getDirection(), BlockPos.containing(location));
        }
        return new BlockHitResult(
            location, vanillaResult.getDirection(), BlockPos.containing(location), false
        );
    }
    
    // if rendered, return true
    public static boolean renderCrossPortalView() {
        if (!IPGlobal.enableCrossPortalView) {
            return false;
        }
        
        Entity cameraEntity = client.getCameraEntity();
        if (cameraEntity == null) {
            return false;
        }
        
        // vanilla has already updated it in this frame
        Camera camera = RenderStates.originalCamera;
        
        Vec3 realCameraPos = camera.position();
        Vec3 headPos = cameraEntity.getEyePosition(RenderStates.getPartialTick());
        
        Path path = new Path(cameraEntity, client.level, headPos);
        path.moveTo(TransformationManager.getIsometricAdjustedCameraPos(camera), false);
        updateExitPortal(headPos, path);
        
        if (path.portals.isEmpty()) {
            return false;
        }
        
        Vec3 renderingCameraPos = path.transform(realCameraPos);
        
        Matrix4f transformation = new Matrix4f();
        for (Portal portal : path.portals) {
            Matrix4f portalTransformation = portal.getAdditionalCameraTransformation();
            if (portalTransformation != null) {
                transformation.mul(portalTransformation);
            }
        }
        
        // the camera position of the portals in that view will be calculated from it
        camera.setPosition(renderingCameraPos);
        
        WorldRenderInfo worldRenderInfo = new WorldRenderInfo.Builder()
            .setWorld((ClientLevel) path.level)
            .setCameraPos(renderingCameraPos)
            .setCameraTransformation(transformation)
            .setOverwriteCameraTransformation(false)
            .setDescription(null)
            .setRenderDistance(client.options.getEffectiveRenderDistance())
            .setDoRenderHand(client.options.getCameraType().isFirstPerson())
            .build();
        
        PortalRendering.setCameraPath(path.portals);
        try {
            IPCGlobal.renderer.invokeWorldRendering(
                worldRenderInfo, client.gameRenderer.mainRenderTarget(), null
            );
        }
        finally {
            PortalRendering.setCameraPath(List.of());
        }
        
        camera.setPosition(realCameraPos);
        
        return true;
    }
}
