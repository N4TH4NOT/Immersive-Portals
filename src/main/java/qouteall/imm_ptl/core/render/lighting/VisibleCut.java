package qouteall.imm_ptl.core.render.lighting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/**
 * When looking through a portal that goes through the middle of a block, only a half of that block is visible.
 * If there is no block on the side of the player then the surface of the cut is visible, see {@link PortalNeighbors}.
 * The outline and the cracks should fit to that.
 *
 * @param direction from the plane to the visible half
 * @param distance  from the plane to the center of the block
 */
@Environment(EnvType.CLIENT)
public record VisibleCut(Direction direction, double distance) {
    /** @return null if the surface of the cut is not visible in the view that is being rendered */
    public static @Nullable VisibleCut get(ClientLevel level, BlockPos pos) {
        if (!PortalRendering.isRendering()) {
            return null;
        }
        Portal portal = PortalRendering.getRenderingPortal();
        if (portal instanceof Mirror || portal.getDestDim() != level.dimension() ||
            !PortalNeighbors.isCuttingBlocks(portal.getOtherSideState())
        ) {
            return null;
        }
        Vec3 normal = portal.getContentDirection();
        Vec3 center = Vec3.atCenterOf(pos);
        Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        double distance = center.subtract(portal.getDestPos()).dot(normal);
        if (Math.abs(distance) >= PortalNeighbors.HALF_BLOCK ||
            !PortalNeighbors.isUniformAlong(level.getBlockState(pos), direction.getAxis())
        ) {
            return null;
        }
        BlockPos otherPos = BlockPos.containing(portal.inverseTransformPoint(center));
        if (!portal.level().getBlockState(otherPos).getShape(portal.level(), otherPos).isEmpty()) {
            return null;
        }
        return new VisibleCut(direction, distance);
    }
    
    public static VoxelShape clip(ClientLevel level, BlockPos pos, VoxelShape shape) {
        VisibleCut cut = get(level, pos);
        if (cut == null) {
            return shape;
        }
        double planePos = PortalNeighbors.getPlanePos(cut.direction, cut.distance);
        double[] min = {0, 0, 0};
        double[] max = {1, 1, 1};
        boolean isPositive = cut.direction.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        (isPositive ? min : max)[cut.direction.getAxis().ordinal()] = planePos;
        return Shapes.join(
            shape, Shapes.create(min[0], min[1], min[2], max[0], max[1], max[2]), BooleanOp.AND
        );
    }
    
    public static BlockStateModel clip(ClientLevel level, BlockPos pos, BlockStateModel model) {
        VisibleCut cut = get(level, pos);
        return cut == null ? model : new CutBlockModel.VisibleHalf(model, cut.direction, cut.distance);
    }
}
