package qouteall.imm_ptl.core.render.lighting;

import java.util.function.ToDoubleFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleMap;
import net.minecraft.util.Mth;
import java.util.List;
import java.util.Iterator;
import java.util.HashMap;
import java.util.ArrayList;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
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
import qouteall.imm_ptl.core.render.FrontClipping;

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
    /** Farther away the shading is not recognizable. */
    private static final double MAX_DISTANCE = 64;
    
    private final BlockPos origin;
    private final Map<ChunkSectionLayer, Mesh> meshes;
    /** These surfaces are inside a block of the destination, so nothing else is in the same place. */
    private final Map<ChunkSectionLayer, Mesh> cuts;
    
    
    private final ClientLevel level;
    private final AABB box;
    /** The blocks in the meshes */
    private final LongSet blocks;
    /** How the quads of the meshes look without looking through the portal. An element is null if it's not visible. */
    private @Nullable Map<ChunkSectionLayer, List<@Nullable QuadLook>> originalLooks;
    
    private PortalSeam(ClientLevel level, BlockPos origin, AABB box, Builder meshes, Builder cuts) {
        this.level = level;
        this.origin = origin;
        this.box = box;
        this.meshes = meshes.build();
        this.cuts = cuts.build();
        this.blocks = meshes.blocks;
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
            box = new AABB(origin);
            Builder nothing = new Builder(new View(level, null, null), origin);
            return new PortalSeam(level, origin, box, nothing, nothing);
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
        return new PortalSeam(level, origin, box, meshes, cuts);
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
    
    /** The color and the light of the vertices */
    private record QuadLook(int[] colors, int[] light) {
        static QuadLook of(QuadView quad) {
            int[] colors = new int[4];
            int[] light = new int[4];
            for (int i = 0; i < 4; i++) {
                colors[i] = quad.color(i);
                light[i] = quad.lightmap(i);
            }
            return new QuadLook(colors, light);
        }
    }
    
    private static FloatList getPositions(QuadView quad) {
        FloatList result = new FloatArrayList(12);
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 3; j++) {
                result.add(quad.posByIndex(i, j));
            }
        }
        return result;
    }
    
    private Map<ChunkSectionLayer, List<@Nullable QuadLook>> findOriginalLooks() {
        PortalNeighbors neighbors = PortalNeighbors.create(level, box, null);
        Builder builder = new Builder(new View(level, neighbors, null), origin);
        builder.addsEverything = true;
        for (long packedPos : blocks) {
            BlockPos pos = BlockPos.of(packedPos);
            BlockState state = level.getBlockState(pos);
            BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
            if (neighbors != null) {
                neighbors.beginBlock(pos.getX(), pos.getY(), pos.getZ());
            }
            if (neighbors == null || !neighbors.drawCutBlock(state, model, part -> builder.add(pos, state, part, false))) {
                builder.add(pos, state, model, false);
            }
        }
        Map<ChunkSectionLayer, Mesh> originalMeshes = builder.build();
        Map<ChunkSectionLayer, List<@Nullable QuadLook>> result = new EnumMap<>(ChunkSectionLayer.class);
        meshes.forEach((layer, mesh) -> {
            Map<FloatList, QuadLook> looks = new HashMap<>();
            Mesh originalMesh = originalMeshes.get(layer);
            if (originalMesh != null) {
                originalMesh.forEach(quad -> looks.put(getPositions(quad), QuadLook.of(quad)));
            }
            List<@Nullable QuadLook> list = new ArrayList<>();
            mesh.forEach(quad -> list.add(looks.get(getPositions(quad))));
            result.put(layer, list);
        });
        return result;
    }
    
    /** @param strength how different it looks compared with not looking through the portal */
    private Map<ChunkSectionLayer, Mesh> getFadedMeshes(float strength) {
        if (originalLooks == null) {
            originalLooks = findOriginalLooks();
        }
        Map<ChunkSectionLayer, Mesh> result = new EnumMap<>(ChunkSectionLayer.class);
        meshes.forEach((layer, mesh) -> {
            MutableMesh fadedMesh = Renderer.get().mutableMesh();
            Iterator<@Nullable QuadLook> looks = originalLooks.get(layer).iterator();
            mesh.forEach(quad -> {
                QuadLook look = looks.next();
                if (look == null) {
                    return;
                }
                QuadEmitter emitter = fadedMesh.emitter().copyFrom(quad);
                for (int i = 0; i < 4; i++) {
                    emitter.color(i, ARGB.srgbLerp(strength, look.colors[i], quad.color(i)));
                    emitter.lightmap(i, mixLight(strength, look.light[i], quad.lightmap(i)));
                }
                emitter.emit();
            });
            result.put(layer, fadedMesh.immutableCopy());
        });
        return result;
    }
    
    private static int mixLight(float ratio, int a, int b) {
        int block = Mth.lerpInt(ratio, a & 0xFFFF, b & 0xFFFF);
        int sky = Mth.lerpInt(ratio, a >>> 16, b >>> 16);
        return sky << 16 | block;
    }
    
    /** @param strength less than 1 after the player went through the portal */
    void submit(Vec3 cameraPos, SubmitNodeCollector collector, float strength) {
        if (cameraPos.distanceToSqr(Vec3.atLowerCornerOf(origin)) > MAX_DISTANCE * MAX_DISTANCE) {
            return;
        }
        // The cracks of blocks should be drawn after it.
        OrderedSubmitNodeCollector output = collector.order(-1);
        PoseStack poseStack = new PoseStack();
        poseStack.translate(origin.getX() - cameraPos.x, origin.getY() - cameraPos.y, origin.getZ() - cameraPos.z);
        if (strength == 1) {
            submit(cuts, poseStack, output);
        }
        poseStack.setIdentity();
        // slightly closer to the camera than the same blocks in the meshes of the sections
        float scale = FrontClipping.getLayerScale(FrontClipping.SEAM_OFFSET);
        poseStack.scale(scale, scale, scale);
        poseStack.translate(origin.getX() - cameraPos.x, origin.getY() - cameraPos.y, origin.getZ() - cameraPos.z);
        submit(strength == 1 ? meshes : getFadedMeshes(strength), poseStack, output);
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
        private final LongSet blocks = new LongOpenHashSet();
        private boolean addsEverything = false;
        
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
            if (!view.usedLight && !(usesNeighbors && view.usedNeighbors) && !addsEverything) {
                // it looks the same without the portal
                return;
            }
            blocks.add(pos.asLong());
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
        
        /** The light of the same position is needed for many vertices. It's negative if it comes from the lights. */
        private final Long2DoubleMap movingLight = new Long2DoubleOpenHashMap();
        private final Long2ObjectMap<BlockState> blockStates = new Long2ObjectOpenHashMap<>();
        
        @Override
        public double getMovingLightLevel(BlockPos pos, ToDoubleFunction<BlockPos> dynamicLight) {
            long packedPos = pos.asLong();
            double level;
            if (movingLight.containsKey(packedPos)) {
                level = movingLight.get(packedPos);
            }
            else {
                level = computeMovingLightLevel(pos, dynamicLight);
                movingLight.put(packedPos, level);
            }
            usedLight |= level < 0;
            return Math.abs(level);
        }
        
        private double computeMovingLightLevel(BlockPos pos, ToDoubleFunction<BlockPos> dynamicLight) {
            double level = dynamicLight.applyAsDouble(pos);
            double viewLight = lights == null ? 0 : lights.getLevel(pos);
            if (viewLight <= 0 || viewLight < level || viewLight == level && !lights.isTemporary()) {
                return level;
            }
            // otherwise the usual light of the block is stronger
            return viewLight > getBrightness(LightLayer.BLOCK, pos) ? -viewLight : viewLight;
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
            return neighbor == null ?
                blockStates.computeIfAbsent(pos.asLong(), p -> level.getBlockState(pos)) : neighbor.state();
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
