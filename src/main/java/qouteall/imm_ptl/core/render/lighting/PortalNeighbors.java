package qouteall.imm_ptl.core.render.lighting;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.animation.UnilateralPortalState;
import qouteall.imm_ptl.core.portal.shape.PortalShape;

import java.util.ArrayList;
import java.util.List;

/**
 * The shading of a block, and which of its faces are hidden, depend on the blocks around it.
 * For a block in front of a portal some of them are on the other side of the portal,
 * not the ones that are hidden behind the portal.
 * <p>
 * It's created in the render thread and then used by one of the threads that build sections.
 */
@Environment(EnvType.CLIENT)
public class PortalNeighbors {
    /** The smooth lighting depends on blocks that are at most 2 blocks away. */
    static final int RANGE = 2;
    
    /**
     * If the center of a block is closer to the plane of the portal, then the portal cuts through the block.
     * It's a bit less than a half because the portal can also be exactly between blocks.
     */
    static final double HALF_BLOCK = 0.49;
    
    /** The surface of the cut should not be removed by the clipping of the portal. */
    static final double CUT_OFFSET = 0.002;
    
    public record Neighbor(BlockState state, int skyLight, int blockLight) {}
    
    /** @param neighborsOfCut see {@link PortalLighting.Area#forEachNeighborOfCut} */
    private record Side(
        PortalShape shape, UnilateralPortalState portalState, boolean isCuttingBlocks,
        Long2ObjectMap<Neighbor> neighbors, Long2ObjectMap<Neighbor> neighborsOfCut
    ) {
        private boolean isInShape(Vec3 localPos) {
            return shape.raytracePortalShapeByLocalPos(
                portalState, new Vec3(localPos.x(), localPos.y(), 1), new Vec3(localPos.x(), localPos.y(), -1), 0.001
            ) != null;
        }
        
        private boolean isNear(Vec3 localPos, double range) {
            return Math.abs(localPos.x()) < portalState.width() / 2 + range &&
                Math.abs(localPos.y()) < portalState.height() / 2 + range;
        }
    }
    
    /** Draws a part of the current block. */
    public interface PartRenderer {
        void draw(BlockStateModel model);
    }
    
    private final List<Side> sides;
    
    /** The portals that the current block is in front of. */
    private final List<Side> activeSides = new ArrayList<>();
    private Vec3 currentBlock = Vec3.ZERO;
    
    /** Not null when drawing the surface where that portal cuts through the current block. */
    private @Nullable Side cuttingSide;
    
    /** The one that is only for the view of the portal */
    private final @Nullable Side destination;
    
    private PortalNeighbors(List<Side> sides, @Nullable Side destination) {
        this.sides = sides;
        this.destination = destination;
    }
    
    static boolean isCuttingBlocks(UnilateralPortalState state) {
        Vec3 normal = state.getNormal();
        Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        if (normal.dot(direction.getUnitVec3()) < 0.9999) {
            return false;
        }
        double coordinate = state.position().get(direction.getAxis());
        return Math.abs(coordinate - Math.round(coordinate)) > 0.5 - HALF_BLOCK;
    }
    
    /** @return null if there is no portal near the section, which is the usual case */
    public static @Nullable PortalNeighbors create(ClientLevel level, SectionPos section) {
        return PortalLighting.getAreas(level).isEmpty() ? null : create(
            level, AABB.encapsulatingFullBlocks(section.origin(), section.origin().offset(15, 15, 15)), null
        );
    }
    
    /**
     * @param destination the destination of a portal that only works in one direction, or null
     * @return null if there is no portal near the box
     */
    static @Nullable PortalNeighbors create(ClientLevel level, AABB box, PortalLighting.@Nullable Area destination) {
        AABB nearbyBox = box.inflate(RANGE);
        List<Side> sides = new ArrayList<>();
        Side destinationSide = destination == null ? null : createSide(destination, destination.borderBox);
        if (destinationSide != null) {
            sides.add(destinationSide);
        }
        for (PortalLighting.Area area : PortalLighting.getAreas(level)) {
            Side side = area.isActive() && area.borderBox.intersects(nearbyBox) ? createSide(area, nearbyBox) : null;
            if (side != null) {
                sides.add(side);
            }
        }
        return sides.isEmpty() ? null : new PortalNeighbors(sides, destinationSide);
    }
    
    private static @Nullable Side createSide(PortalLighting.Area area, AABB box) {
        Long2ObjectMap<Neighbor> neighbors = new Long2ObjectOpenHashMap<>();
        area.forEachNeighbor(box, (pos, neighbor) -> neighbors.put(pos.asLong(), neighbor));
        if (neighbors.isEmpty()) {
            return null;
        }
        Long2ObjectMap<Neighbor> neighborsOfCut = new Long2ObjectOpenHashMap<>();
        area.forEachNeighborOfCut(box, (pos, neighbor) -> neighborsOfCut.put(pos.asLong(), neighbor));
        return new Side(area.shape, area.portalState, area.isCuttingBlocks, neighbors, neighborsOfCut);
    }
    
    /** The following calls are for the neighbors of that block. */
    public void beginBlock(int x, int y, int z) {
        activeSides.clear();
        cuttingSide = null;
        currentBlock = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        for (Side side : sides) {
            Vec3 localPos = side.portalState.transformGlobalToLocal(currentBlock);
            if (localPos.z() > (side.isCuttingBlocks ? HALF_BLOCK : 0) && localPos.z() < RANGE && side.isNear(localPos, RANGE)) {
                activeSides.add(side);
            }
        }
    }
    
    /** @return whether the current block is at the destination */
    boolean isAtDestination() {
        return destination != null && activeSides.contains(destination);
    }
    
    /**
     * Same as {@link #drawCutBlock}, but without the parts that are not visible when looking through a portal.
     * It's only for the blocks that are cut at the destination.
     */
    boolean drawFrontOfCutBlock(
        BlockState state, BlockStateModel model, PartRenderer renderer, PartRenderer cutRenderer
    ) {
        Side front = getCuttingSide(null);
        if (front == null || front != destination) {
            return false;
        }
        List<Side> otherSides = List.copyOf(activeSides);
        Vec3 normal = front.portalState.getNormal();
        Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        double distance = front.portalState.transformGlobalToLocal(currentBlock).z();
        activeSides.add(front);
        renderer.draw(new CutBlockModel.Half(model, direction, getPlanePos(direction, distance)));
        activeSides.clear();
        activeSides.addAll(otherSides);
        if (isUniformAlong(state, direction.getAxis())) {
            drawCut(front, direction, distance, model, cutRenderer);
        }
        return true;
    }
    
    /** @return the position of the plane inside the block */
    static float getPlanePos(Direction direction, double distance) {
        return (float) (0.5 - distance * direction.getAxisDirection().getStep());
    }
    
    /**
     * If a portal goes through the middle of the current block, then both halves have other neighbors.
     * The other half of the block that is visible through the portal can be another block, for example air.
     * Then the surface of the cut is visible.
     * @return false if the block should be drawn normally
     */
    public boolean drawCutBlock(BlockState state, BlockStateModel model, PartRenderer renderer) {
        Side front = getCuttingSide(null);
        if (front == null) {
            return false;
        }
        Side back = getCuttingSide(front);
        List<Side> normalSides = List.copyOf(activeSides);
        
        Vec3 normal = front.portalState.getNormal();
        Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        double distance = front.portalState.transformGlobalToLocal(currentBlock).z();
        float planePos = getPlanePos(direction, distance);
        
        activeSides.add(front);
        renderer.draw(new CutBlockModel.Half(model, direction, planePos));
        activeSides.removeLast();
        if (back != null) {
            activeSides.add(back);
        }
        renderer.draw(new CutBlockModel.Half(model, direction.getOpposite(), planePos));
        
        if (isUniformAlong(state, direction.getAxis())) {
            drawCut(front, direction, distance, model, renderer);
            if (back != null) {
                drawCut(back, direction.getOpposite(), -distance, model, renderer);
            }
        }
        
        activeSides.clear();
        activeSides.addAll(normalSides);
        return true;
    }
    
    /** The surface is visible for those who look out of that portal from the other side. */
    private void drawCut(
        Side side, Direction direction, double distance, BlockStateModel model, PartRenderer renderer
    ) {
        if (side.isInShape(side.portalState.transformGlobalToLocal(currentBlock))) {
            cuttingSide = side;
            renderer.draw(new CutBlockModel.Face(
                model, direction.getOpposite(), (float) (0.5 - distance + CUT_OFFSET)
            ));
            cuttingSide = null;
        }
    }
    
    /** @param opposite if it's not null then it finds the portal that faces to the other direction */
    private @Nullable Side getCuttingSide(@Nullable Side opposite) {
        for (Side side : sides) {
            if (!side.isCuttingBlocks) {
                continue;
            }
            Vec3 localPos = side.portalState.transformGlobalToLocal(currentBlock);
            if (Math.abs(localPos.z()) < HALF_BLOCK && side.isNear(localPos, 1) && (opposite == null ||
                side.portalState.getNormal().dot(opposite.portalState.getNormal()) < -0.999 &&
                    Math.abs(opposite.portalState.transformGlobalToLocal(currentBlock).z() + localPos.z()) < 0.01
            )) {
                return side;
            }
        }
        return null;
    }
    
    /** The surface of the cut looks like the side of the block. */
    static boolean isUniformAlong(BlockState state, Direction.Axis axis) {
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return !shape.isEmpty() && shape.toAabbs().stream()
            .allMatch(box -> box.min(axis) < 0.001 && box.max(axis) > 0.999);
    }
    
    /** @return null if no portal is between the current block and that position */
    public @Nullable Neighbor get(int x, int y, int z) {
        if (cuttingSide != null) {
            return cuttingSide.neighborsOfCut.get(BlockPos.asLong(x, y, z));
        }
        if (activeSides.isEmpty()) {
            return null;
        }
        for (Side side : activeSides) {
            Neighbor neighbor = side.neighbors.get(BlockPos.asLong(x, y, z));
            if (neighbor != null && isPortalBetween(side, new Vec3(x + 0.5, y + 0.5, z + 0.5))) {
                return neighbor;
            }
        }
        return null;
    }
    
    private boolean isPortalBetween(Side side, Vec3 neighborBlock) {
        Vec3 localPos = side.portalState.transformGlobalToLocal(currentBlock);
        if (!side.isCuttingBlocks) {
            // see PortalLighting.Area#forEachNeighbor
            return true;
        }
        if (localPos.z() >= HALF_BLOCK) {
            return side.shape.raytracePortalShape(side.portalState, currentBlock, neighborBlock, 0.001) != null;
        }
        // the portal cuts through the current block, so everything behind it is on the other side
        return side.isInShape(localPos) || side.isInShape(side.portalState.transformGlobalToLocal(neighborBlock));
    }
}
