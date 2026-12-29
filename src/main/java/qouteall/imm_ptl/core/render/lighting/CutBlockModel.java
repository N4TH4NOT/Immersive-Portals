package qouteall.imm_ptl.core.render.lighting;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/** Draws a part of the model of a block that a portal goes through, see {@link PortalNeighbors#drawCutBlock}. */
abstract class CutBlockModel implements BlockStateModel {
    private final BlockStateModel model;
    
    private CutBlockModel(BlockStateModel model) {
        this.model = model;
    }
    
    /** @return false if the quad should not be drawn */
    abstract boolean transform(MutableQuadView quad);
    
    @Override
    public void emitQuads(
        QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
        RandomSource random, Predicate<@Nullable Direction> cullTest
    ) {
        emitter.pushTransform(this::transform);
        try {
            model.emitQuads(emitter, level, pos, state, random, cullTest);
        }
        finally {
            emitter.popTransform();
        }
    }
    
    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        model.collectParts(random, output);
    }
    
    @Override
    public Material.Baked particleMaterial() {
        return model.particleMaterial();
    }
    
    @Override
    public int materialFlags() {
        return model.materialFlags();
    }
    
    /** The part of the block on one side of a plane */
    static class Half extends CutBlockModel {
        private static final float TOLERANCE = 1.0E-4F;
        
        private final int axis;
        private final int sign;
        private final float planePos;
        
        Half(BlockStateModel model, Direction direction, float planePos) {
            super(model);
            this.axis = direction.getAxis().ordinal();
            this.sign = direction.getAxisDirection().getStep();
            this.planePos = planePos;
        }
        
        private float getDistance(MutableQuadView quad, int vertex) {
            return (quad.posByIndex(vertex, axis) - planePos) * sign;
        }
        
        @Override
        boolean transform(MutableQuadView quad) {
            float min = Float.MAX_VALUE;
            float max = -Float.MAX_VALUE;
            int hiddenVertices = 0;
            for (int i = 0; i < 4; i++) {
                float distance = getDistance(quad, i);
                min = Math.min(min, distance);
                max = Math.max(max, distance);
                if (distance < 0) {
                    hiddenVertices |= 1 << i;
                }
            }
            if (min > -TOLERANCE) {
                // what is exactly in the plane belongs to one side
                return max > TOLERANCE || sign > 0;
            }
            if (max < TOLERANCE) {
                return false;
            }
            for (int i = 0; i < 4; i++) {
                boolean isHidden = isHidden(hiddenVertices, i);
                if (isHidden != isHidden(hiddenVertices, i + 1) && isHidden != isHidden(hiddenVertices, i + 3) ||
                    Integer.bitCount(hiddenVertices) != 2
                ) {
                    // the result would not have four vertices
                    return sign > 0;
                }
            }
            for (int i = 0; i < 4; i++) {
                if (isHidden(hiddenVertices, i)) {
                    moveToPlane(quad, i, isHidden(hiddenVertices, i + 1) ? (i + 3) & 3 : (i + 1) & 3);
                }
            }
            return true;
        }
        
        private static boolean isHidden(int hiddenVertices, int vertex) {
            return (hiddenVertices >> (vertex & 3) & 1) != 0;
        }
        
        private void moveToPlane(MutableQuadView quad, int vertex, int visibleVertex) {
            float distance = getDistance(quad, vertex);
            float progress = distance / (distance - getDistance(quad, visibleVertex));
            quad.pos(
                vertex, lerp(progress, quad.x(vertex), quad.x(visibleVertex)),
                lerp(progress, quad.y(vertex), quad.y(visibleVertex)),
                lerp(progress, quad.z(vertex), quad.z(visibleVertex))
            );
            quad.uv(
                vertex, lerp(progress, quad.u(vertex), quad.u(visibleVertex)),
                lerp(progress, quad.v(vertex), quad.v(visibleVertex))
            );
        }
        
        private static float lerp(float progress, float from, float to) {
            return from + (to - from) * progress;
        }
    }
    
    /** The part of the block on one side of a plane, closed with the surface of the cut */
    static class VisibleHalf extends Half {
        private final Face cut;
        
        /** @param distance from the plane to the center of the block */
        VisibleHalf(BlockStateModel model, Direction direction, double distance) {
            super(model, direction, PortalNeighbors.getPlanePos(direction, distance));
            this.cut = new Face(
                model, direction.getOpposite(), (float) (0.5 - distance + PortalNeighbors.CUT_OFFSET)
            );
        }
        
        @Override
        public void emitQuads(
            QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
            RandomSource random, Predicate<@Nullable Direction> cullTest
        ) {
            super.emitQuads(emitter, level, pos, state, random, cullTest);
            cut.emitQuads(emitter, level, pos, state, random, cullTest);
        }
    }
    
    /** Only one side of the block, moved into the block */
    static class Face extends CutBlockModel {
        private final Direction direction;
        private final float depth;
        
        Face(BlockStateModel model, Direction direction, float depth) {
            super(model);
            this.direction = direction;
            this.depth = depth;
        }
        
        @Override
        public void emitQuads(
            QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
            RandomSource random, Predicate<@Nullable Direction> cullTest
        ) {
            super.emitQuads(
                emitter, level, pos, state, random, side -> side != direction || cullTest.test(side)
            );
        }
        
        /** The renderer doesn't always tell the side that the quad belongs to. */
        @Override
        boolean transform(MutableQuadView quad) {
            int axis = direction.getAxis().ordinal();
            float facePos = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
            for (int i = 0; i < 4; i++) {
                if (Math.abs(quad.posByIndex(i, axis) - facePos) > 0.01F) {
                    return false;
                }
            }
            if (quad.lightFace() != direction) {
                return false;
            }
            quad.translate(
                -depth * direction.getStepX(), -depth * direction.getStepY(), -depth * direction.getStepZ()
            );
            return true;
        }
    }
}
