package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.collision.PortalCollisionEntry;
import qouteall.imm_ptl.core.collision.PortalCollisionHandler;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.ducks.IEEntity;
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
import java.util.WeakHashMap;

@Environment(EnvType.CLIENT)
public class CrossPortalEntityRenderer {
    private static final Minecraft client = Minecraft.getInstance();
    
    //there is no weak hash set
    private static final WeakHashMap<Entity, Object> collidedEntities = new WeakHashMap<>();
    
    /**
     * @param clipping             The part of the entity on the negative side of the plane will not be rendered.
     * @param transformingPortal   The portal that transforms the entity to its other side.
     *                             Null if the entity is rendered in its original place.
     */
    public record CrossingInfo(
        @Nullable Plane clipping,
        @Nullable Portal transformingPortal
    ) {}
    
    public static void init() {
        IPGlobal.POST_CLIENT_TICK_EVENT.register(CrossPortalEntityRenderer::onClientTick);
        
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(CrossPortalEntityRenderer::cleanUp);
        
        ClientWorldLoader.CLIENT_DIMENSION_DYNAMIC_REMOVE_EVENT.register(dim -> cleanUp());
    }
    
    private static void cleanUp() {
        collidedEntities.clear();
    }
    
    private static void onClientTick() {
        collidedEntities.entrySet().removeIf(entry -> {
            Entity entity = entry.getKey();
            return entity.isRemoved() || !((IEEntity) entity).ip_isCollidingWithPortal();
        });
    }
    
    public static void onEntityTickClient(Entity entity) {
        if (entity instanceof Portal) {
            return;
        }
        
        if (((IEEntity) entity).ip_isCollidingWithPortal()) {
            collidedEntities.put(entity, null);
        }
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
        if (!collidedEntities.containsKey(entity)) {
            return;
        }
        
        PortalCollisionHandler collisionHandler = ((IEEntity) entity).ip_getPortalCollisionHandler();
        
        if (collisionHandler != null) {
            for (PortalCollisionEntry e : collisionHandler.portalCollisions) {
                Portal collidingPortal = e.portal;
                
                Plane outerClipping = collidingPortal.getPortalShape()
                    .getOuterClipping(collidingPortal.getThisSideState());
                
                ((IEEntityRenderState) state).ip_setCrossingInfo(new CrossingInfo(outerClipping, null));
            }
        }
    }
    
    //if an entity is in overworld but halfway through a nether portal
    //then it has a projection in nether
    public static void extractEntityProjections(List<EntityRenderState> output) {
        if (!isCrossPortalRenderingEnabled()) {
            return;
        }
        
        ResourceKey<Level> clientDim = client.level.dimension();
        
        for (Entity entity : collidedEntities.keySet()) {
            PortalCollisionHandler collisionHandler = ((IEEntity) entity).ip_getPortalCollisionHandler();
            
            if (collisionHandler != null) {
                for (PortalCollisionEntry e : collisionHandler.portalCollisions) {
                    Portal collidingPortal = e.portal;
                    if (!(collidingPortal instanceof Mirror)) {
                        ResourceKey<Level> projectionDimension = collidingPortal.getDestDim();
                        if (clientDim == projectionDimension) {
                            extractProjectedEntity(entity, collidingPortal, output);
                        }
                    }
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
            
            Vec3 transformedEntityPos = newEyePos.subtract(McHelper.getEyeOffset(entity));
            AABB transformedBoundingBox = McHelper.getBoundingBoxWithMovedPosition(entity, transformedEntityPos);
            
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
        EntityRenderState state = entityRenderDispatcher.extractEntity(entity, RenderStates.getPartialTick());
        
        Vec3 newEntityInstantPos = transformingPortal.transformPoint(new Vec3(state.x, state.y, state.z));
        state.x = newEntityInstantPos.x;
        state.y = newEntityInstantPos.y;
        state.z = newEntityInstantPos.z;
        
        if (hasEntityTransformation(transformingPortal)) {
            // the shape of the shadow depends on the blocks below
            state.shadowPieces.clear();
        }
        else {
            entityRenderDispatcher.extractShadow(state, newWorld);
        }
        
        ((IEEntityRenderState) state).ip_setCrossingInfo(
            new CrossingInfo(transformingPortal.getInnerClipping(), transformingPortal)
        );
        
        output.add(state);
    }
    
    public static void submitEntity(
        EntityRenderState state, Vec3 cameraPos, PoseStack matrixStack, Runnable submitting
    ) {
        CrossingInfo crossingInfo = ((IEEntityRenderState) state).ip_getCrossingInfo();
        
        if (crossingInfo == null) {
            submitting.run();
            return;
        }
        
        matrixStack.pushPose();
        if (crossingInfo.transformingPortal() != null) {
            setupEntityProjectionRenderingTransformation(
                crossingInfo.transformingPortal(), matrixStack,
                new Vec3(state.x, state.y, state.z).subtract(cameraPos)
            );
        }
        
        FeatureClipping.withClipping(
            getClipEquation(crossingInfo.clipping(), cameraPos), submitting
        );
        matrixStack.popPose();
    }
    
    private static @Nullable Vector4f getClipEquation(@Nullable Plane clipping, Vec3 cameraPos) {
        if (clipping == null || !IPCGlobal.useFrontClipping || !IPGlobal.enableClippingMechanism) {
            return null;
        }
        
        return new Vector4f().set(FrontClipping.getClipEquation(clipping, cameraPos, 0));
    }
    
    private static boolean hasEntityTransformation(Portal portal) {
        return portal.getScaling() != 1.0 || portal.getRotation() != null;
    }
    
    private static void setupEntityProjectionRenderingTransformation(
        Portal portal, PoseStack matrixStack, Vec3 anchor
    ) {
        if (!hasEntityTransformation(portal)) {
            return;
        }
        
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
        
        if (client.level == player.level()) {
            return true;
        }
        
        return false;
    }
    
    public static boolean shouldRenderEntityNow(Entity entity) {
        Validate.notNull(entity);
        if (IrisInterface.invoker.isRenderingShadowMap()) {
            return true;
        }
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            Portal collidingPortal = ((IEEntity) entity).ip_getCollidingPortal();
            
            if (entity instanceof Player && !renderingPortal.getDoRenderPlayer()) {
                return false;
            }
            
            // client colliding portal update is not immediate
            if (collidingPortal != null && !(entity instanceof LocalPlayer)) {
                if (!Portal.isReversePortal(collidingPortal, renderingPortal)) {
                    Vec3 cameraPos = client.gameRenderer.mainCamera().position();
                    
                    boolean isHidden = cameraPos.subtract(collidingPortal.getOriginPos())
                        .dot(collidingPortal.getNormal()) < 0;
                    if (isHidden) {
                        return false;
                    }
                }
            }
            
            return renderingPortal.isOnDestinationSide(
                getRenderingCameraPos(entity), -0.01
            );
        }
        return true;
    }
    
    public static Vec3 getRenderingCameraPos(Entity entity) {
        if (entity instanceof LocalPlayer) {
            return RenderStates.originalPlayerPos.add(
                McHelper.getEyeOffset(entity)
            );
        }
        return entity.getEyePosition(RenderStates.getPartialTick());
    }
}
