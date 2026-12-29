package qouteall.imm_ptl.core.render.lighting;

import net.minecraft.data.AtlasIds;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface.ViewLights;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;

import java.util.EnumMap;
import java.util.Map;

/**
 * The blocks at the destination of a portal that only works in one direction, shaded for those who look through
 * the portal. For them, the blocks on their side continue there. But without looking through the portal,
 * nothing at the destination may tell that there is a portal.
 * So these blocks are not in the meshes of the sections. They are drawn over them only in the view of the portal.
 * It's the same for the blocks that a moving light on the side of the viewer shines on.
 */
@Environment(EnvType.CLIENT)
class PortalSeam {
    /** They are slightly closer to the camera than the same blocks in the meshes of the sections. */
    private static final float SCALE = 1 - 1 / 4096F;
    
    /** Farther away the shading is not recognizable. */
    private static final double MAX_DISTANCE = 64;
    
    private final BlockPos origin;
    private final Map<ChunkSectionLayer, Mesh> meshes;
    /** These surfaces are inside a block of the destination, so nothing else is in the same place. */
    private final Map<ChunkSectionLayer, Mesh> cuts;
    
    private PortalSeam(BlockPos origin, Map<ChunkSectionLayer, Mesh> meshes, Map<ChunkSectionLayer, Mesh> cuts) {
        this.origin = origin;
        this.meshes = meshes;
        this.cuts = cuts;
    }
    
    /**
     * @param destination the destination of a portal that only works in one direction, or null,
     *                    see {@link PortalLighting.Area#createReversed}
     */
    static PortalSeam create(
        ClientLevel level, BlockPos origin, PortalLighting.@Nullable Area destination, @Nullable ViewLights lights
    ) {
        AABB lightBox = lights == null ? null : lights.getBox();
        AABB box = destination == null ? lightBox :
            lightBox == null ? destination.borderBox : destination.borderBox.minmax(lightBox);
        if (box == null) {
            return new PortalSeam(origin, Map.of(), Map.of());
        }
        PortalNeighbors neighbors = PortalNeighbors.create(level, box, destination);
        View view = new View(level, neighbors, lights);
        Builder meshes = new Builder(view, origin);
        Builder cuts = new Builder(view, origin);
        for (BlockPos pos : BlockPos.betweenClosed(
            BlockPos.containing(box.getMinPosition()), BlockPos.containing(box.getMaxPosition())
        )) {
            boolean isLit = lightBox != null && lights.canReach(pos);
            boolean isAtBorder = destination != null && destination.borderBox.contains(Vec3.atCenterOf(pos));
            if (!isLit && !isAtBorder || !level.hasChunkAt(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getRenderShape() != RenderShape.MODEL || !isAtBorder && isEnclosed(level, pos, state)) {
                continue;
            }
            BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
            if (neighbors == null) {
                meshes.add(pos, state, model, false);
                continue;
            }
            neighbors.beginBlock(pos.getX(), pos.getY(), pos.getZ());
            if (neighbors.drawFrontOfCutBlock(
                state, model, part -> meshes.add(pos, state, part, true), part -> cuts.add(pos, state, part, true)
            )) {
                continue;
            }
            boolean isAtDestination = neighbors.isAtDestination();
            if ((isLit || isAtDestination) &&
                !neighbors.drawCutBlock(state, model, part -> meshes.add(pos, state, part, isAtDestination))
            ) {
                meshes.add(pos, state, model, isAtDestination);
            }
        }
        return new PortalSeam(origin, meshes.build(), cuts.build());
    }
    
    private static boolean isEnclosed(ClientLevel level, BlockPos pos, BlockState state) {
        if (!state.isSolidRender()) {
            return false;
        }
        for (Direction direction : Direction.values()) {
            if (!level.getBlockState(pos.relative(direction)).isSolidRender()) {
                return false;
            }
        }
        return true;
    }
    
    void submit(Vec3 cameraPos, SubmitNodeCollector collector) {
        if (cameraPos.distanceToSqr(Vec3.atLowerCornerOf(origin)) > MAX_DISTANCE * MAX_DISTANCE) {
            return;
        }
        // The cracks of blocks should be drawn after it.
        OrderedSubmitNodeCollector output = collector.order(-1);
        PoseStack poseStack = new PoseStack();
        poseStack.translate(origin.getX() - cameraPos.x, origin.getY() - cameraPos.y, origin.getZ() - cameraPos.z);
        submit(cuts, poseStack, output);
        poseStack.setIdentity();
        poseStack.scale(SCALE, SCALE, SCALE);
        poseStack.translate(origin.getX() - cameraPos.x, origin.getY() - cameraPos.y, origin.getZ() - cameraPos.z);
        submit(meshes, poseStack, output);
    }
    
    private static void submit(
        Map<ChunkSectionLayer, Mesh> meshes, PoseStack poseStack, OrderedSubmitNodeCollector collector
    ) {
        if (meshes.isEmpty()) {
            return;
        }
        float[] factors = ViewShading.getFactorsForRenderedLevel();
        meshes.forEach((layer, mesh) -> {
            RenderType renderType = layer == ChunkSectionLayer.SOLID ?
                RenderTypes.solidMovingBlock() : RenderTypes.cutoutMovingBlock();
            Mesh shadedMesh = factors == null ? mesh : shade(mesh, factors);
            collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> shadedMesh.forEach(
                quad -> quad.buffer(OverlayTexture.NO_OVERLAY, pose, buffer)
            ));
        });
    }
    
    /** {@link ViewShading} */
    private static Mesh shade(Mesh mesh, float[] factors) {
        MutableMesh result = Renderer.get().mutableMesh();
        mesh.forEach(quad -> {
            QuadEmitter emitter = result.emitter().copyFrom(quad);
            float factor = quad.shadeDirectionOverride() != null ? 1 : ViewShading.getFactor(factors, quad.lightFace());
            for (int i = 0; i < 4; i++) {
                emitter.color(i, ARGB.scaleRGB(quad.color(i), factor));
            }
            emitter.emit();
        });
        return result.immutableCopy();
    }
    
    private static class Builder {
        private final View view;
        private final BlockPos origin;
        private final Map<ChunkSectionLayer, MutableMesh> meshes = new EnumMap<>(ChunkSectionLayer.class);
        
        Builder(View view, BlockPos origin) {
            this.view = view;
            this.origin = origin;
        }
        
        /** @param usesNeighbors whether it's at the destination of the portal */
        void add(BlockPos pos, BlockState state, BlockStateModel model, boolean usesNeighbors) {
            Minecraft client = Minecraft.getInstance();
            MutableMesh blockMesh = Renderer.get().mutableMesh();
            view.usedNeighbors = false;
            view.usedLight = false;
            // the renderer remembers the shading of the last block, so it can't be used for several parts of a block
            Renderer.get().altModelBlockRenderer(
                client.options.ambientOcclusion().get(), true, client.getBlockColors()
            ).tesselateBlock(
                blockMesh.emitter(), pos.getX() - origin.getX(), pos.getY() - origin.getY(),
                pos.getZ() - origin.getZ(), view, pos, state, model, state.getSeed(pos)
            );
            if (!view.usedLight && !(usesNeighbors && view.usedNeighbors)) {
                // it looks the same without the portal
                return;
            }
            boolean isOpaque = ModelBlockRenderer.forceOpaque(client.options.cutoutLeaves().get(), state);
            blockMesh.forEach(quad -> {
                ChunkSectionLayer layer = isOpaque ? ChunkSectionLayer.SOLID : quad.chunkLayer();
                if (layer == ChunkSectionLayer.TRANSLUCENT && !hasTranslucentPixels(quad)) {
                    // such as glass
                    layer = ChunkSectionLayer.CUTOUT;
                }
                // translucent blocks can't be drawn twice
                if (layer != ChunkSectionLayer.TRANSLUCENT) {
                    meshes.computeIfAbsent(layer, l -> Renderer.get().mutableMesh()).emitter().copyFrom(quad).emit();
                }
            });
        }
        
        private static boolean hasTranslucentPixels(QuadView quad) {
            TextureAtlas atlas =
                Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
            for (int i = 0; i < 4; i++) {
                if (ARGB.alpha(quad.color(i)) != 255) {
                    return true;
                }
            }
            return atlas.spriteFinder().find(quad).contents().transparency().hasTranslucent();
        }
        
        Map<ChunkSectionLayer, Mesh> build() {
            Map<ChunkSectionLayer, Mesh> result = new EnumMap<>(ChunkSectionLayer.class);
            meshes.forEach((layer, mesh) -> result.put(layer, mesh.immutableCopy()));
            return result;
        }
    }
    
    /** The level as it looks through the portal */
    private static class View implements BlockAndTintGetter, IEPortalNeighborHolder, LitView {
        private final ClientLevel level;
        private final @Nullable PortalNeighbors neighbors;
        private final @Nullable ViewLights lights;
        private boolean usedNeighbors = false;
        private boolean usedLight = false;
        
        View(ClientLevel level, @Nullable PortalNeighbors neighbors, @Nullable ViewLights lights) {
            this.level = level;
            this.neighbors = neighbors;
            this.lights = lights;
        }
        
        @Override
        public double addViewLight(BlockPos pos, double dynamicLight) {
            double viewLight = lights == null ? 0 : lights.getLevel(pos);
            if (viewLight <= 0 || viewLight < dynamicLight || viewLight == dynamicLight && !lights.isTemporary()) {
                return dynamicLight;
            }
            usedLight |= viewLight > getBrightness(LightLayer.BLOCK, pos);
            return viewLight;
        }
        
        private PortalNeighbors.@Nullable Neighbor getNeighbor(BlockPos pos) {
            PortalNeighbors.Neighbor neighbor =
                neighbors == null ? null : neighbors.get(pos.getX(), pos.getY(), pos.getZ());
            usedNeighbors |= neighbor != null;
            return neighbor;
        }
        
        @Override
        public @Nullable PortalNeighbors ip_getPortalNeighbors() {
            return neighbors;
        }
        
        @Override
        public void ip_setPortalNeighbors(@Nullable PortalNeighbors neighbors) {
            throw new UnsupportedOperationException();
        }
        
        @Override
        public ClientLevel ip_getClientLevel() {
            return level;
        }
        
        @Override
        public BlockState getBlockState(BlockPos pos) {
            PortalNeighbors.Neighbor neighbor = getNeighbor(pos);
            return neighbor == null ? level.getBlockState(pos) : neighbor.state();
        }
        
        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }
        
        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            PortalNeighbors.Neighbor neighbor = getNeighbor(pos);
            if (neighbor == null) {
                return level.getBrightness(layer, pos);
            }
            return layer == LightLayer.SKY ? neighbor.skyLight() : neighbor.blockLight();
        }
        
        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return level.getBlockEntity(pos);
        }
        
        @Override
        public CardinalLighting cardinalLighting() {
            return level.cardinalLighting();
        }
        
        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }
        
        @Override
        public int getBlockTint(BlockPos pos, ColorResolver color) {
            return level.getBlockTint(pos, color);
        }
        
        @Override
        public int getHeight() {
            return level.getHeight();
        }
        
        @Override
        public int getMinY() {
            return level.getMinY();
        }
    }
}
