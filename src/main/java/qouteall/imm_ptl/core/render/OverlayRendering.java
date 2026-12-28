package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.nether_portal.BlockPortalShape;
import qouteall.imm_ptl.core.portal.nether_portal.BreakablePortalEntity;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public class OverlayRendering {
    private static final RandomSource random = RandomSource.create();
    
    
    public static boolean shouldRenderOverlay(Portal portal) {
        if (portal instanceof BreakablePortalEntity breakablePortalEntity) {
            if (breakablePortalEntity.getActualOverlay() != null) {
                return breakablePortalEntity.isInFrontOfPortal(CHelper.getCurrentCameraPos());
            }
        }
        return false;
    }
    
    private static boolean shaderOverlayWarned = false;
    
    public record OverlayRenderState(
        List<BakedQuad> quads,
        List<Vec3> blockOffsets,
        @Nullable DQuaternion rotation,
        float opacity
    ) {}
    
    public static @Nullable OverlayRenderState extractOverlay(Portal portal) {
        if (IrisInterface.invoker.isShaders()) {
            if (!shaderOverlayWarned) {
                shaderOverlayWarned = true;
                CHelper.printChat("[Immersive Portals] Portal overlay cannot be rendered with shaders");
            }
            
            return null;
        }
        
        if (portal instanceof BreakablePortalEntity breakablePortalEntity) {
            return extractBreakablePortalOverlay(breakablePortalEntity);
        }
        
        return null;
    }
    
    public static List<BakedQuad> getQuads(BlockStateModel model, Vec3 portalNormal) {
        Direction facing = Direction.getApproximateNearest(portalNormal.x, portalNormal.y, portalNormal.z);
        
        random.setSeed(0);
        
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(random, parts);
        
        List<BakedQuad> result = new ArrayList<>();
        
        for (BlockStateModelPart part : parts) {
            result.addAll(part.getQuads(facing));
        }
        
        for (BlockStateModelPart part : parts) {
            result.addAll(part.getQuads(null));
        }
        
        if (result.isEmpty()) {
            for (Direction direction : Direction.values()) {
                for (BlockStateModelPart part : parts) {
                    result.addAll(part.getQuads(direction));
                }
            }
        }
        
        return result;
    }
    
    private static @Nullable OverlayRenderState extractBreakablePortalOverlay(
        BreakablePortalEntity portal
    ) {
        BreakablePortalEntity.OverlayInfo overlay = portal.getActualOverlay();
        
        if (overlay == null) {
            return null;
        }
        
        BlockState blockState = overlay.blockState();
        
        if (blockState == null) {
            return null;
        }
        
        BlockPortalShape blockPortalShape = portal.blockPortalShape;
        if (blockPortalShape == null) {
            return null;
        }
        
        BlockStateModel model = Minecraft.getInstance().getModelManager()
            .getBlockStateModelSet().get(blockState);
        
        List<BakedQuad> quads = getQuads(model, portal.getNormal());
        
        for (BakedQuad quad : quads) {
            SodiumInterface.invoker.markSpriteActive(quad.materialInfo().sprite());
        }
        
        Vec3 offset = portal.getNormal().scale(overlay.offset()).subtract(portal.position());
        
        List<Vec3> blockOffsets = blockPortalShape.area.stream()
            .map(blockPos -> Vec3.atLowerCornerOf(blockPos).add(offset))
            .toList();
        
        return new OverlayRenderState(
            quads, blockOffsets, overlay.rotation(), (float) overlay.opacity()
        );
    }
    
    /**
     * {@link net.minecraft.client.renderer.entity.FallingBlockRenderer}
     *
     * @param matrixStack It's relative to the portal entity position.
     */
    public static void submitOverlay(
        OverlayRenderState overlay, PoseStack matrixStack, SubmitNodeCollector submitNodeCollector
    ) {
        submitNodeCollector.submitCustomGeometry(
            matrixStack, Sheets.translucentBlockItemSheet(),
            (pose, vertexConsumer) -> renderOverlay(overlay, pose, vertexConsumer)
        );
    }
    
    private static void renderOverlay(
        OverlayRenderState overlay, PoseStack.Pose pose, VertexConsumer vertexConsumer
    ) {
        PoseStack matrixStack = new PoseStack();
        matrixStack.last().set(pose);
        
        QuadInstance quadInstance = new QuadInstance();
        quadInstance.setColor(ARGB.white(overlay.opacity()));
        quadInstance.setLightCoords(14680304);//packed light value
        quadInstance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
        
        for (Vec3 blockOffset : overlay.blockOffsets()) {
            matrixStack.pushPose();
            matrixStack.translate(blockOffset);
            
            if (overlay.rotation() != null) {
                matrixStack.rotate(overlay.rotation().toMcQuaternion());
            }
            
            for (BakedQuad quad : overlay.quads()) {
                vertexConsumer.putBakedQuad(matrixStack.last(), quad, quadInstance);
            }
            
            matrixStack.popPose();
        }
    }
}
