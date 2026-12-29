package qouteall.imm_ptl.core.render;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.shape.BoxPortalShape;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.q_misc_util.Helper;
import qouteall.q_misc_util.my_util.Plane;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds out which part of a portal is hidden by blocks, so that the world in a hidden portal is not rendered.
 * Minecraft doesn't provide occlusion queries, so it's calculated with the blocks.
 * <p>
 * The area of the portal is divided into tiles. A tile is hidden if all lines between the eye and the tile go through
 * the same layer of opaque blocks. In all other cases it's treated as visible, so nothing visible gets lost.
 */
@Environment(EnvType.CLIENT)
public class PortalOcclusion {
    /** A larger portal is mostly visible and has too many tiles. */
    private static final double MAX_PORTAL_SIZE = 64;
    /** The area of the portal is divided into at most 16 x 16 tiles. */
    private static final int MAX_DEPTH = 4;
    /** Even if the middle of a tile is visible it's divided that often, in order to find the borders of the visible part. */
    private static final int MIN_DEPTH = 3;
    private static final double MIN_TILE_SIZE = 0.3;
    /** The view bobbing moves the eye. */
    private static final double EYE_RADIUS = 0.15;
    /** How many of the opaque blocks on a line are tried. */
    private static final int MAX_LAYERS = 4;
    private static final int MAX_BLOCKS_IN_LAYER = 100;
    /** The mesh of the section with a new block is displayed later than the block is placed. */
    private static final long NEW_BLOCK_TIME = Helper.secondToNano(1);
    /** The result is calculated again after that time even if nothing changes, because sections can get built. */
    private static final long MAX_RESULT_AGE = Helper.secondToNano(0.25);
    private static final double EPSILON = 1.0E-4;
    
    /** The rectangle that contains all visible points. The coordinates are relative to the center of the portal. */
    public record VisibleArea(double minW, double minH, double maxW, double maxH) {
        private static final VisibleArea NOTHING = new VisibleArea(0, 0, 0, 0);
        
        public boolean isEmpty() {
            return maxW <= minW || maxH <= minH;
        }
        
        private VisibleArea union(VisibleArea other) {
            if (isEmpty()) {
                return other;
            }
            return new VisibleArea(
                Math.min(minW, other.minW), Math.min(minH, other.minH),
                Math.max(maxW, other.maxW), Math.max(maxH, other.maxH)
            );
        }
        
        public Vec3 getPoint(Portal portal, double w, double h) {
            return portal.getOriginPos().add(portal.getAxisW().scale(w)).add(portal.getAxisH().scale(h));
        }
        
        public boolean contains(Portal portal, Vec3 pos) {
            Vec3 offset = pos.subtract(portal.getOriginPos());
            double w = offset.dot(portal.getAxisW());
            double h = offset.dot(portal.getAxisH());
            return w >= minW && w <= maxW && h >= minH && h <= maxH;
        }
    }
    
    private record Result(Vec3 eyePos, int blockVersion, long time, @Nullable VisibleArea area) {}
    
    /** For every nesting depth, because the same portal can be visible in several views. */
    private static final List<Map<Portal, Result>> results = new ArrayList<>();
    private static int blockVersion = 0;
    private static final Map<ClientLevel, Long2LongOpenHashMap> newBlocks = new IdentityHashMap<>();
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> {
            results.clear();
            newBlocks.clear();
        });
        IPGlobal.POST_CLIENT_TICK_EVENT.register(() -> {
            long now = System.nanoTime();
            for (Map<Portal, Result> map : results) {
                map.values().removeIf(result -> now - result.time > Helper.secondToNano(1));
            }
            newBlocks.values().removeIf(blocks -> {
                blocks.values().removeIf(time -> now - time > NEW_BLOCK_TIME);
                return blocks.isEmpty();
            });
        });
    }
    
    public static void onBlockChanged(ClientLevel level, BlockPos pos, BlockState newState) {
        blockVersion++;
        if (newState.isSolidRender()) {
            newBlocks.computeIfAbsent(level, key -> new Long2LongOpenHashMap()).put(pos.asLong(), System.nanoTime());
        }
    }
    
    /**
     * It's called before rendering the portals of a view.
     *
     * @return whether no part of the portal is visible
     */
    public static boolean updateAndCheckHidden(Portal portal, ClientLevel level, Vec3 eyePos) {
        VisibleArea area = null;
        if (IPCGlobal.usePortalOcclusionCulling && canBeHidden(portal)) {
            int layer = PortalRendering.getPortalLayer();
            while (results.size() <= layer) {
                results.add(new IdentityHashMap<>());
            }
            long now = System.nanoTime();
            Result result = results.get(layer).get(portal);
            if (result == null || result.blockVersion != blockVersion ||
                now - result.time > MAX_RESULT_AGE || result.eyePos.distanceToSqr(eyePos) > EPSILON * EPSILON
            ) {
                result = new Result(eyePos, blockVersion, now, new Calculation(portal, level, eyePos).run());
                results.get(layer).put(portal, result);
            }
            area = result.area;
        }
        return area != null && area.isEmpty();
    }
    
    private static boolean canBeHidden(Portal portal) {
        return !portal.getIsGlobal() && !(portal.getPortalShape() instanceof BoxPortalShape) &&
            Math.max(portal.getWidth(), portal.getHeight()) <= MAX_PORTAL_SIZE;
    }
    
    /** @return the visible area of a portal in the view that is being rendered, or null if everything can be visible */
    public static @Nullable VisibleArea getVisibleArea(Portal portal) {
        return getVisibleArea(portal, PortalRendering.getPortalLayer());
    }
    
    /** @return the visible area of the portal whose content is being rendered, or null if everything can be visible */
    public static @Nullable VisibleArea getVisibleAreaOfRenderingPortal() {
        return PortalPreparation.isPreparing() ? null : getVisibleArea(PortalRendering.getRenderingPortal(), PortalRendering.getPortalLayer() - 1);
    }
    
    private static @Nullable VisibleArea getVisibleArea(Portal portal, int layer) {
        if (!IPCGlobal.usePortalOcclusionCulling || layer >= results.size()) {
            return null;
        }
        Result result = results.get(layer).get(portal);
        return result == null ? null : result.area;
    }
    
    private static class Calculation {
        private final Portal portal;
        private final ClientLevel level;
        private final Vec3 eyePos;
        private final double eyeRadius;
        private final Plane portalPlane;
        /** The things behind that plane are not rendered in the view. */
        private final @Nullable Plane viewPlane;
        private final @Nullable Long2LongOpenHashMap newBlocksInLevel;
        
        private final Long2BooleanOpenHashMap displayedSections = new Long2BooleanOpenHashMap();
        private long lastSectionPos = Long.MIN_VALUE;
        private @Nullable LevelChunkSection lastSection = null;
        
        private VisibleArea visibleArea = VisibleArea.NOTHING;
        
        private Calculation(Portal portal, ClientLevel level, Vec3 eyePos) {
            this.portal = portal;
            this.level = level;
            this.eyePos = eyePos;
            double scale = 1;
            for (Portal outerPortal : PortalRendering.getViewPath()) {
                scale *= outerPortal.getScale();
            }
            eyeRadius = EYE_RADIUS * Math.max(scale, 1);
            portalPlane = new Plane(portal.getOriginPos(), portal.getNormal());
            viewPlane = PortalRendering.isRendering() ? PortalRendering.getActiveClippingPlane() : null;
            newBlocksInLevel = newBlocks.get(level);
        }
        
        private @Nullable VisibleArea run() {
            if (PortalRendering.isRendering()) {
                if (viewPlane == null || PortalRendering.getRenderingPortal().isFuseView()) {
                    return null;
                }
            }
            else if (isEyeInBlock()) {
                // the blocks around the eye are not visible from the inside
                return null;
            }
            double halfWidth = portal.getWidth() / 2;
            double halfHeight = portal.getHeight() / 2;
            checkTile(-halfWidth, -halfHeight, halfWidth, halfHeight, 0);
            return visibleArea;
        }
        
        private boolean isEyeInBlock() {
            for (BlockPos pos : BlockPos.betweenClosed(
                BlockPos.containing(eyePos.add(-eyeRadius, -eyeRadius, -eyeRadius)),
                BlockPos.containing(eyePos.add(eyeRadius, eyeRadius, eyeRadius))
            )) {
                if (isOpaque(pos.getX(), pos.getY(), pos.getZ())) {
                    return true;
                }
            }
            return false;
        }
        
        private void checkTile(double minW, double minH, double maxW, double maxH, int depth) {
            VisibleArea tile = new VisibleArea(minW, minH, maxW, maxH);
            Vec3 center = tile.getPoint(portal, (minW + maxW) / 2, (minH + maxH) / 2);
            Vec3[] corners = {
                tile.getPoint(portal, minW, minH), tile.getPoint(portal, minW, maxH),
                tile.getPoint(portal, maxW, minH), tile.getPoint(portal, maxW, maxH)
            };
            int result = checkLine(center, corners);
            if (result == HIDDEN) {
                return;
            }
            
            boolean dividesW = maxW - minW > MIN_TILE_SIZE * 2;
            boolean dividesH = maxH - minH > MIN_TILE_SIZE * 2;
            if (depth >= (result == VISIBLE ? MIN_DEPTH : MAX_DEPTH) || !dividesW && !dividesH) {
                visibleArea = visibleArea.union(tile);
                return;
            }
            double middleW = dividesW ? (minW + maxW) / 2 : maxW;
            double middleH = dividesH ? (minH + maxH) / 2 : maxH;
            checkTile(minW, minH, middleW, middleH, depth + 1);
            if (dividesW) {
                checkTile(middleW, minH, maxW, middleH, depth + 1);
            }
            if (dividesH) {
                checkTile(minW, middleH, middleW, maxH, depth + 1);
                if (dividesW) {
                    checkTile(middleW, middleH, maxW, maxH, depth + 1);
                }
            }
        }
        
        private static final int HIDDEN = 0;
        private static final int UNKNOWN = 1;
        /** The line to the center is not blocked. */
        private static final int VISIBLE = 2;
        
        /** Goes from the eye to the tile, block by block. */
        private int checkLine(Vec3 target, Vec3[] corners) {
            double start = 0;
            Vec3 offset = target.subtract(eyePos);
            if (viewPlane != null) {
                double eyeDistance = viewPlane.getDistanceTo(eyePos);
                double targetDistance = viewPlane.getDistanceTo(target);
                if (targetDistance <= 0) {
                    return UNKNOWN;
                }
                if (eyeDistance < 0) {
                    start = eyeDistance / (eyeDistance - targetDistance);
                }
            }
            
            int[] pos = new int[3];
            int[] step = new int[3];
            double[] next = new double[3];
            double[] delta = new double[3];
            for (int i = 0; i < 3; i++) {
                Direction.Axis axis = AXES[i];
                double startPos = eyePos.get(axis) + offset.get(axis) * start;
                double direction = offset.get(axis);
                pos[i] = Mth.floor(startPos);
                step[i] = direction > 0 ? 1 : -1;
                delta[i] = Math.abs(direction) < 1.0E-9 ? Double.POSITIVE_INFINITY : 1 / Math.abs(direction);
                next[i] = Double.isInfinite(delta[i]) ? Double.POSITIVE_INFINITY :
                    start + (direction > 0 ? pos[i] + 1 - startPos : startPos - pos[i]) * delta[i];
            }
            
            int layers = 0;
            while (true) {
                int axis = next[0] < next[1] ? (next[0] < next[2] ? 0 : 2) : (next[1] < next[2] ? 1 : 2);
                if (next[axis] >= 1) {
                    return layers == 0 ? VISIBLE : UNKNOWN;
                }
                next[axis] += delta[axis];
                pos[axis] += step[axis];
                
                if (isOccluder(pos[0], pos[1], pos[2], axis, step[axis])) {
                    if (isLayerClosed(axis, pos[axis], step[axis], corners)) {
                        return HIDDEN;
                    }
                    layers++;
                    if (layers >= MAX_LAYERS) {
                        return UNKNOWN;
                    }
                }
            }
        }
        
        /**
         * @param axis     the direction in which the layer is one block thick
         * @param layerPos the coordinate of the blocks of the layer
         * @return whether all lines between the eye and the tile go through the opaque blocks of the layer
         */
        private boolean isLayerClosed(int axis, int layerPos, int step, Vec3[] corners) {
            Direction.Axis layerAxis = AXES[axis];
            int axisB = (axis + 1) % 3;
            int axisC = (axis + 2) % 3;
            // the side of the layer where the lines come from
            double planePos = step > 0 ? layerPos : layerPos + 1;
            double minB = Double.POSITIVE_INFINITY;
            double maxB = Double.NEGATIVE_INFINITY;
            double minC = Double.POSITIVE_INFINITY;
            double maxC = Double.NEGATIVE_INFINITY;
            for (Vec3 corner : corners) {
                double distance = (corner.get(layerAxis) - eyePos.get(layerAxis)) * step;
                double layerDistance = (planePos - eyePos.get(layerAxis)) * step;
                if (layerDistance <= eyeRadius || distance <= layerDistance) {
                    // the layer is not between them
                    return false;
                }
                double progress = layerDistance / distance;
                double offsetB = corner.get(AXES[axisB]) - eyePos.get(AXES[axisB]);
                double offsetC = corner.get(AXES[axisC]) - eyePos.get(AXES[axisC]);
                // how much the line can move because of the movement of the eye
                double marginB = eyeRadius * (1 - progress) * (1 + Math.abs(offsetB) / distance) + EPSILON;
                double marginC = eyeRadius * (1 - progress) * (1 + Math.abs(offsetC) / distance) + EPSILON;
                double b = eyePos.get(AXES[axisB]) + offsetB * progress;
                double c = eyePos.get(AXES[axisC]) + offsetC * progress;
                minB = Math.min(minB, b - marginB);
                maxB = Math.max(maxB, b + marginB);
                minC = Math.min(minC, c - marginC);
                maxC = Math.max(maxC, c + marginC);
            }
            int startB = Mth.floor(minB);
            int endB = Mth.floor(maxB);
            int startC = Mth.floor(minC);
            int endC = Mth.floor(maxC);
            if ((endB - startB + 1L) * (endC - startC + 1L) > MAX_BLOCKS_IN_LAYER) {
                return false;
            }
            int[] pos = new int[3];
            pos[axis] = layerPos;
            for (int b = startB; b <= endB; b++) {
                for (int c = startC; c <= endC; c++) {
                    pos[axisB] = b;
                    pos[axisC] = c;
                    if (!isOccluder(pos[0], pos[1], pos[2], axis, step)) {
                        return false;
                    }
                }
            }
            return true;
        }
        
        private boolean isOccluder(int x, int y, int z, int axis, int step) {
            if (!isOpaque(x, y, z)) {
                return false;
            }
            if (getMinDistance(portalPlane, x, y, z) < -EPSILON) {
                // it's cut by the portal or behind it
                return false;
            }
            if (viewPlane != null) {
                // The side of the block is only displayed if the space in front of it is also in the view.
                int previousX = axis == 0 ? x - step : x;
                int previousY = axis == 1 ? y - step : y;
                int previousZ = axis == 2 ? z - step : z;
                if (getMinDistance(viewPlane, x, y, z) < -EPSILON ||
                    getMinDistance(viewPlane, previousX, previousY, previousZ) < -EPSILON
                ) {
                    return false;
                }
            }
            return (newBlocksInLevel == null || !newBlocksInLevel.containsKey(BlockPos.asLong(x, y, z))) &&
                displayedSections.computeIfAbsent(
                    SectionPos.asLong(x >> 4, y >> 4, z >> 4),
                    (long section) -> PortalArrival.isBuilt(level, section)
                );
        }
        
        /** @return the distance between the plane and the corner of the block that is the farthest behind it */
        private static double getMinDistance(Plane plane, int x, int y, int z) {
            Vec3 normal = plane.normal();
            return plane.getDistanceTo(
                normal.x > 0 ? x : x + 1, normal.y > 0 ? y : y + 1, normal.z > 0 ? z : z + 1
            );
        }
        
        private boolean isOpaque(int x, int y, int z) {
            long sectionPos = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            if (sectionPos != lastSectionPos) {
                lastSectionPos = sectionPos;
                LevelChunk chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
                int index = (y >> 4) - level.getMinSectionY();
                lastSection = chunk == null || index < 0 || index >= level.getSectionsCount() ?
                    null : chunk.getSection(index);
                if (lastSection != null && lastSection.hasOnlyAir()) {
                    lastSection = null;
                }
            }
            return lastSection != null && lastSection.getBlockState(x & 15, y & 15, z & 15).isSolidRender();
        }
    }
    
    private static final Direction.Axis[] AXES = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};
}
