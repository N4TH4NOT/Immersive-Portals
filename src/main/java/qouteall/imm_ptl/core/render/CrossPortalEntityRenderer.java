package qouteall.imm_ptl.core.render;

import java.util.Set;
import java.util.LinkedHashSet;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.util.LightCoordsUtil;
import qouteall.imm_ptl.core.teleportation.ClientEntityCrossing;
import qouteall.imm_ptl.core.teleportation.EntityPortalTransformation;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import java.util.ArrayList;
import qouteall.imm_ptl.core.ScaleUtils;
import qouteall.imm_ptl.core.collision.CollisionHelper;
import org.joml.Vector4fc;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface;
import qouteall.imm_ptl.core.ducks.IEEntityRenderState;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.q_misc_util.Helper;
import qouteall.q_misc_util.my_util.Plane;

import java.util.List;
import java.util.Objects;
import java.util.WeakHashMap;

@Environment(EnvType.CLIENT)
public class CrossPortalEntityRenderer {
    private static final Minecraft client = Minecraft.getInstance();
    
    /**
     * The model of an entity can be larger than its bounding box, such as the swinging arms.
     */
    private static final double MODEL_MARGIN = 1.0;
    
    /**
     * The portals that a part of the model may go through. Updated in every tick.
     * It's a superset. See {@link #getCrossingPortals}
     */
    private static final WeakHashMap<Entity, List<Portal>> nearbyPortals = new WeakHashMap<>();
    
    /**
     * The movement of other entities is displayed later than on the server.
     * After crossing, the entity is still displayed behind the portal that leads back.
     * It lasts until both the displayed position and the one of the last tick are in front of that portal.
     *
     * @param isOneWay No portal leads back. Then it lasts until the whole entity is in front of it.
     */
    private record RecentCrossing(
        @Nullable Portal reversePortal, boolean isOneWay, Vec3 destPos, Vec3 contentDirection, int entityAge
    ) {
        boolean isInFront(Vec3 pos) {
            return pos.subtract(destPos).dot(contentDirection) > 0;
        }
        
        /**
         * The entity came out of the plane of that portal but it didn't touch that portal.
         * Its last position makes it look like it.
         */
        boolean isBackFace(Portal portal) {
            return portal.getNormal().dot(contentDirection) < -0.999 &&
                Math.abs(portal.getOriginPos().subtract(destPos).dot(contentDirection)) < 0.01;
        }
    }
    
    private static final WeakHashMap<Entity, RecentCrossing> recentCrossings = new WeakHashMap<>();
    
    private static final int RECENT_CROSSING_TICKS = 20;
    
    /**
     * The entity that's being extracted will be rendered on the other side of this portal.
     */
    private static @Nullable Portal extractingProjectionOf;
    
    /**
     * @param clippings            The parts of the entity on the negative side of any plane will not be rendered.
     * @param transformingPortal   The portal that transforms the entity to its other side.
     *                             Null if the entity is rendered in its original place.
     */
    public record CrossingInfo(
        List<Plane> clippings,
        @Nullable Portal transformingPortal
    ) {}
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(CrossPortalEntityRenderer::cleanUp);
        
        ClientWorldLoader.CLIENT_DIMENSION_DYNAMIC_REMOVE_EVENT.register(dim -> cleanUp());
    }
    
    public static void cleanUp() {
        clearNearbyPortals();
        recentCrossings.clear();
    }
    
    /** They are collected again in every tick. */
    public static void clearNearbyPortals() {
        nearbyPortals.clear();
    }
    
    /**
     * It's normally done in every tick. Do it immediately after teleporting.
     */
    public static void updateNearbyPortals(Entity entity) {
        nearbyPortals.remove(entity);
        AABB box = getModelBox(CollisionHelper.getStretchedBoundingBox(entity), entity);
        McHelper.foreachEntitiesByBox(
            Portal.class, entity.level(), box, IPGlobal.maxNormalPortalRadius,
            Portal::isTeleportable, portal -> addNearbyPortal(entity, portal)
        );
        for (Portal portal : GlobalPortalStorage.getGlobalPortals(entity.level())) {
            if (box.intersects(portal.getBoundingBox())) {
                addNearbyPortal(entity, portal);
            }
        }
    }
    
    public static void onEntityCrossed(Entity entity, Portal portal) {
        Portal missingPortal = PortalManipulation.createMissingReversePortal(portal);
        Portal reversePortal = missingPortal != null ? missingPortal :
            portal instanceof Mirror ? null : PortalManipulation.findReversePortal(portal);
        recentCrossings.put(entity, new RecentCrossing(
            reversePortal, missingPortal != null, portal.getDestPos(), portal.getContentDirection(), entity.tickCount
        ));
        updateNearbyPortals(entity);
    }
    
    public static AABB getModelBox(AABB boundingBox, Entity entity) {
        return boundingBox.inflate(MODEL_MARGIN * Math.max(1, ScaleUtils.getScale(entity)));
    }
    
    public static void addNearbyPortal(Entity entity, Portal portal) {
        List<Portal> portals = nearbyPortals.computeIfAbsent(entity, e -> new ArrayList<>());
        if (!portals.contains(portal)) {
            portals.add(portal);
        }
    }
    
    /**
     * @return the portals that split the entity in the current frame.
     * The part that is behind the portal is rendered on its other side.
     */
    private static List<Portal> getCrossingPortals(Entity entity) {
        Vec3 eyePos = entity.getEyePosition(RenderStates.getPartialTick());
        Vec3 lastTickEyePos = entity.getEyePosition(0);
        
        RecentCrossing recentCrossing = getRecentCrossing(entity, eyePos, lastTickEyePos);
        Portal justLeftPortal = recentCrossing == null ? null : recentCrossing.reversePortal;
        
        List<Portal> portals = nearbyPortals.getOrDefault(entity, List.of());
        if (justLeftPortal != null && !portals.contains(justLeftPortal)) {
            portals = new ArrayList<>(portals);
            portals.add(justLeftPortal);
        }
        if (portals.isEmpty()) {
            return List.of();
        }
        
        AABB box = getRenderedBoundingBox(entity);
        Portal expectedPortal = ClientEntityCrossing.getExpectedPortal(entity);
        
        return portals.stream().filter(portal -> {
            if (portal.isRemoved() || portal.level() != entity.level()) {
                return false;
            }
            if (recentCrossing != null && recentCrossing.isBackFace(portal)) {
                return false;
            }
            if (expectedPortal != null) {
                if (portal == expectedPortal) {
                    return true;
                }
                if (CollisionHelper.isBackFace(expectedPortal, portal)) {
                    return false;
                }
            }
            if (portal == justLeftPortal) {
                return portal.canCollideWithEntity(entity) &&
                    portal.getPortalShape().isBoxInPortalProjection(portal.getThisSideState(), box);
            }
            // The movement of other entities is displayed later than their teleportation or earlier than it.
            // While the entity goes behind the portal, it's displayed on the other side.
            return CollisionHelper.mayEntityCollideWithPortal(entity, portal, eyePos, box) ||
                CollisionHelper.mayEntityCollideWithPortal(entity, portal, lastTickEyePos, box);
        }).toList();
    }
    
    private static @Nullable RecentCrossing getRecentCrossing(Entity entity, Vec3 eyePos, Vec3 lastTickEyePos) {
        RecentCrossing recentCrossing = recentCrossings.get(entity);
        if (recentCrossing == null) {
            return null;
        }
        // an entity that is created in the other dimension may have another age
        boolean isOutdated = Math.abs(entity.tickCount - recentCrossing.entityAge) > RECENT_CROSSING_TICKS;
        if (recentCrossing.isOneWay) {
            AABB box = getModelBox(getRenderedBoundingBox(entity), entity);
            boolean isPartlyBehind = Arrays.stream(Helper.eightVerticesOf(box))
                .anyMatch(vertex -> !recentCrossing.isInFront(vertex));
            if (isPartlyBehind && entity.level() == recentCrossing.reversePortal.level()) {
                return recentCrossing;
            }
        }
        // the end of the interpolation is not reached yet
        boolean isDisplayedAtItsPosition = recentCrossing.isInFront(entity.getEyePosition());
        if (isOutdated || (
            recentCrossing.isInFront(eyePos) && recentCrossing.isInFront(lastTickEyePos) && isDisplayedAtItsPosition
        )) {
            recentCrossings.remove(entity);
            return null;
        }
        return recentCrossing;
    }
    
    private static AABB getRenderedBoundingBox(Entity entity) {
        return entity.getBoundingBox().move(
            entity.getPosition(RenderStates.getPartialTick()).subtract(entity.position())
        );
    }
    
    private static boolean isCrossPortalRenderingEnabled() {
        if (IrisInterface.invoker.isShaders()) {
            return false;
        }
        return IPGlobal.correctCrossPortalEntityRendering;
    }
    
    /**
     * If the entity is crossing a portal, the part that goes beyond the portal plane should not be rendered.
     */
    public static void onEntityExtracted(Entity entity, EntityRenderState state) {
        if (!isCrossPortalRenderingEnabled()) {
            return;
        }
        
        List<Portal> crossingPortals = getCrossingPortals(entity);
        List<Plane> clippings = crossingPortals.stream()
            .map(portal -> portal.getPortalShape().getOuterClipping(portal.getThisSideState()))
            .filter(Objects::nonNull)
            .toList();
        
        if (!clippings.isEmpty()) {
            ((IEEntityRenderState) state).ip_setCrossingInfo(new CrossingInfo(clippings, null));
        }
        
        for (Portal portal : crossingPortals) {
            if (isEyeBehind(entity, portal)) {
                // the head is displayed on the other side
                state.lightCoords = getLightOnOtherSide(entity, portal, state.lightCoords);
                if (!isClipped(portal.getPortalShape().getOuterClipping(portal.getThisSideState()))) {
                    state.nameTag = null;
                    state.scoreText = null;
                }
            }
        }
    }
    
    /**
     * The name tag faces the camera, so a part of it can be on the other side of the portal plane than the head.
     * It's split like the body, otherwise it's only displayed on the side of the head.
     */
    private static boolean isClipped(@Nullable Plane clipping) {
        return clipping != null && IPCGlobal.useFrontClipping && IPGlobal.enableClippingMechanism;
    }
    
    private static boolean isEyeBehind(Entity entity, Portal portal) {
        Vec3 eyePos = entity.getEyePosition(RenderStates.getPartialTick());
        return portal.getThisSideState().transformGlobalToLocal(eyePos).z() < 0;
    }
    
    private static int getLightOnOtherSide(Entity entity, Portal portal, int originalLight) {
        BlockPos pos = BlockPos.containing(
            portal.transformPoint(entity.getLightProbePosition(RenderStates.getPartialTick()))
        );
        ClientLevel world = ClientWorldLoader.getWorld(portal.getDestDim());
        if (!world.hasChunkAt(pos)) {
            return originalLight;
        }
        int blockLight = entity.isOnFire() ? 15 : world.getBrightness(LightLayer.BLOCK, pos);
        blockLight = DynamicLightsInterface.invoker.getBlockLight(entity, world, pos, blockLight);
        DynamicLightsInterface.ViewLights viewLights =
            DynamicLightsInterface.invoker.getViewLights(List.of(portal));
        if (viewLights != null) {
            blockLight = Math.max(blockLight, (int) viewLights.getLevel(pos));
        }
        return LightCoordsUtil.pack(blockLight, world.getBrightness(LightLayer.SKY, pos));
    }
    
    //if an entity is in overworld but halfway through a nether portal
    //then it has a projection in nether
    public static void extractEntityProjections(List<EntityRenderState> output) {
        if (!isCrossPortalRenderingEnabled()) {
            return;
        }
        
        ResourceKey<Level> clientDim = client.level.dimension();
        
        Set<Entity> entities = new LinkedHashSet<>(nearbyPortals.keySet());
        entities.addAll(recentCrossings.keySet());
        for (Entity entity : entities) {
            if (entity.isRemoved()) {
                continue;
            }
            for (Portal portal : getCrossingPortals(entity)) {
                if (!(portal instanceof Mirror) && clientDim == portal.getDestDim()) {
                    extractProjectedEntity(entity, portal, output);
                }
            }
        }
    }
    
    public static boolean hasIntersection(
        Vec3 outerPlanePos, Vec3 outerPlaneNormal,
        Vec3 entityPos, Vec3 collidingPortalNormal
    ) {
        return entityPos.subtract(outerPlanePos).dot(outerPlaneNormal) > 0.01 &&
            outerPlanePos.subtract(entityPos).dot(collidingPortalNormal) > 0.01;
    }
    
    private static void extractProjectedEntity(
        Entity entity,
        Portal collidingPortal,
        List<EntityRenderState> output
    ) {
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            
            if (!Portal.isFlippedPortal(renderingPortal, collidingPortal)
                && !Portal.isReversePortal(renderingPortal, collidingPortal)
            ) {
                Vec3 cameraPos = client.gameRenderer.mainCamera().position();
                
                Plane innerClipping = collidingPortal.getInnerClipping();
                
                boolean isHidden = innerClipping != null &&
                    !innerClipping.isPointOnPositiveSide(cameraPos);
                if (renderingPortal == collidingPortal || !isHidden) {
                    extractEntity(entity, collidingPortal, output);
                }
            }
        }
        else {
            extractEntity(entity, collidingPortal, output);
        }
    }
    
    private static void extractEntity(
        Entity entity,
        Portal transformingPortal,
        List<EntityRenderState> output
    ) {
        Vec3 cameraPos = client.gameRenderer.mainCamera().position();
        
        ClientLevel newWorld = ClientWorldLoader.getWorld(transformingPortal.getDestDim());
        
        Vec3 entityPos = entity.position();
        Vec3 entityEyePos = McHelper.getEyePos(entity);
        Vec3 entityLastTickPos = McHelper.lastTickPosOf(entity);
        
        Vec3 newEyePos = transformingPortal.transformPoint(entityEyePos);
        
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            
            AABB transformedBoundingBox = Helper.transformBox(
                getModelBox(getRenderedBoundingBox(entity), entity), transformingPortal::transformPoint
            );
            
            boolean intersects = PortalManipulation.isOtherSideBoxInside(transformedBoundingBox, renderingPortal);
            
            if (!intersects) {
                return;
            }
        }
        
        if (entity instanceof LocalPlayer) {
            if (!IPGlobal.renderYourselfInPortal) {
                return;
            }
            
            if (!transformingPortal.getDoRenderPlayer()) {
                return;
            }
            
            if (client.options.getCameraType().isFirstPerson()) {
                //avoid rendering player too near and block view
                double dis = newEyePos.distanceTo(cameraPos);
                double valve = 0.5 + entityLastTickPos.distanceTo(entityPos);
                if (transformingPortal.getScaling() > 1) {
                    valve *= transformingPortal.getScaling();
                }
                if (dis < valve) {
                    return;
                }
                
                AABB transformedBoundingBox =
                    Helper.transformBox(RenderStates.originalPlayerBoundingBox, transformingPortal::transformPoint);
                if (transformedBoundingBox.contains(CHelper.getCurrentCameraPos())) {
                    return;
                }
            }
        }
        
        EntityRenderDispatcher entityRenderDispatcher = client.getEntityRenderDispatcher();
        EntityRenderState state;
        extractingProjectionOf = transformingPortal;
        try {
            state = entityRenderDispatcher.extractEntity(entity, RenderStates.getPartialTick());
        }
        finally {
            extractingProjectionOf = null;
        }
        
        Vec3 newEntityInstantPos = transformingPortal.transformPoint(new Vec3(state.x, state.y, state.z));
        state.x = newEntityInstantPos.x;
        state.y = newEntityInstantPos.y;
        state.z = newEntityInstantPos.z;
        
        if (isEyeBehind(entity, transformingPortal)) {
            state.lightCoords = getLightOnOtherSide(entity, transformingPortal, state.lightCoords);
        }
        else if (!isClipped(transformingPortal.getInnerClipping())) {
            // it's displayed on the original side
            state.nameTag = null;
            state.scoreText = null;
        }
        
        if (EntityPortalTransformation.isUpDirectionKept(transformingPortal)) {
            // the shadow depends on the blocks below
            extractProjectedShadow(state, (float) transformingPortal.getScaling(), newWorld);
        }
        else {
            state.shadowPieces.clear();
        }
        
        ((IEEntityRenderState) state).ip_setCrossingInfo(
            new CrossingInfo(
                transformingPortal.getInnerClipping() == null ?
                    List.of() : List.of(transformingPortal.getInnerClipping()),
                transformingPortal
            )
        );
        
        output.add(state);
    }
    
    private static void extractProjectedShadow(EntityRenderState state, float scaling, ClientLevel world) {
        EntityRenderDispatcher entityRenderDispatcher = client.getEntityRenderDispatcher();
        if (state instanceof LivingEntityRenderState livingState) {
            float originalScale = livingState.scale;
            livingState.scale *= scaling;
            entityRenderDispatcher.extractShadow(state, world);
            livingState.scale = originalScale;
        }
        else {
            entityRenderDispatcher.extractShadow(state, world);
        }
    }
    
    /**
     * The distance affects the shadow and the name tag.
     */
    public static Vec3 getPosForDistanceToCamera(Vec3 entityPos) {
        return extractingProjectionOf == null ? entityPos : extractingProjectionOf.transformPoint(entityPos);
    }
    
    public static void submitEntity(
        EntityRenderState state, CameraRenderState camera, PoseStack matrixStack,
        SubmitNodeCollector output, Runnable submitting
    ) {
        Vec3 cameraPos = camera.pos;
        CrossingInfo crossingInfo = ((IEEntityRenderState) state).ip_getCrossingInfo();
        
        if (crossingInfo == null) {
            submitting.run();
            return;
        }
        
        matrixStack.pushPose();
        Quaternionf cameraOrientation = camera.orientation;
        Portal transformingPortal = crossingInfo.transformingPortal();
        if (transformingPortal != null && hasEntityTransformation(transformingPortal)) {
            Vec3 anchor = new Vec3(state.x, state.y, state.z).subtract(cameraPos);
            
            // the shadow is on the blocks, so it's not transformed
            if (!state.shadowPieces.isEmpty()) {
                matrixStack.pushPose();
                matrixStack.translate(anchor.x, anchor.y, anchor.z);
                output.submitShadow(matrixStack, state.shadowRadius, List.copyOf(state.shadowPieces));
                matrixStack.popPose();
                state.shadowPieces.clear();
            }
            
            setupEntityProjectionRenderingTransformation(transformingPortal, matrixStack, anchor);
            
            if (transformingPortal.getRotation() != null) {
                // the name tag, the fire and the sprites should still face the camera
                camera.orientation = transformingPortal.getRotation().toMcQuaternion().conjugate(new Quaternionf())
                    .mul(cameraOrientation);
            }
        }
        
        try {
            FeatureClipping.withClipping(
                getClipEquations(crossingInfo.clippings(), cameraPos), submitting
            );
        }
        finally {
            camera.orientation = cameraOrientation;
            matrixStack.popPose();
        }
    }
    
    private static List<Vector4fc> getClipEquations(List<Plane> clippings, Vec3 cameraPos) {
        if (!IPCGlobal.useFrontClipping || !IPGlobal.enableClippingMechanism) {
            return List.of();
        }
        
        return clippings.stream().<Vector4fc>map(
            clipping -> new Vector4f().set(FrontClipping.getClipEquation(clipping, cameraPos, 0))
        ).toList();
    }
    
    private static boolean hasEntityTransformation(Portal portal) {
        return portal.getScaling() != 1.0 || portal.getRotation() != null;
    }
    
    private static void setupEntityProjectionRenderingTransformation(
        Portal portal, PoseStack matrixStack, Vec3 anchor
    ) {
        matrixStack.translate(anchor.x, anchor.y, anchor.z);
        
        float scaling = (float) portal.getScaling();
        matrixStack.scale(scaling, scaling, scaling);
        
        if (portal.getRotation() != null) {
            matrixStack.rotate(portal.getRotation().toMcQuaternion());
        }
        
        matrixStack.translate(-anchor.x, -anchor.y, -anchor.z);
    }
    
    public static boolean shouldRenderPlayerDefault() {
        if (!IPGlobal.renderYourselfInPortal) {
            return false;
        }
        if (!WorldRenderInfo.isRendering()) {
            return false;
        }
        LocalPlayer player = client.player;
        assert player != null;
        
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            if (renderingPortal instanceof Mirror) {
                // if the camera pos is too close to the mirror,
                // it will show the inside of the player head.
                // avoid rendering player in this case.
                float width = player.getBbWidth();
                if (renderingPortal.getDistanceToNearestPointInPortal(player.getEyePosition()) < width * 0.8) {
                    return false;
                }
            }
        }
        
        if (client.level != player.level()) {
            return false;
        }
        
        if (client.options.getCameraType().isFirstPerson()) {
            // The view bobbing can move the camera through a portal before the player.
            // Then the camera is still in the head.
            double distance = player.getEyePosition(RenderStates.getPartialTick())
                .distanceTo(CHelper.getCurrentCameraPos());
            if (distance < 0.5 * player.getScale()) {
                return false;
            }
        }
        
        return true;
    }
    
    public static boolean shouldRenderEntityNow(Entity entity) {
        Validate.notNull(entity);
        if (IrisInterface.invoker.isRenderingShadowMap()) {
            return true;
        }
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            
            if (entity instanceof Player && !renderingPortal.getDoRenderPlayer()) {
                return false;
            }
            
            // the part of the entity that has not crossed the portal is still visible
            List<Portal> crossingPortals = getCrossingPortals(entity);
            if (crossingPortals.stream().anyMatch(p -> Portal.isReversePortal(p, renderingPortal))) {
                return true;
            }
            
            if (!crossingPortals.isEmpty() && !(entity instanceof LocalPlayer)) {
                Vec3 cameraPos = client.gameRenderer.mainCamera().position();
                Portal crossingPortal = crossingPortals.get(0);
                boolean isHidden = cameraPos.subtract(crossingPortal.getOriginPos())
                    .dot(crossingPortal.getNormal()) < 0;
                if (isHidden) {
                    return false;
                }
            }
            
            return renderingPortal.isOnDestinationSide(entity.getEyePosition(RenderStates.getPartialTick()), -0.01);
        }
        return true;
    }
}
