package qouteall.imm_ptl.core.block_manipulation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * A block behind a portal can touch the portal. When the player points to that side of the block,
 * the place next to it is not directly behind the portal, where it's not visible, but in front of the portal.
 */
public class PlacementAtPortal {
    /** The center of a hidden block is at least this far behind the destination of the portal. */
    private static final double HIDDEN_DISTANCE = 0.49;
    
    private static final double SMALL_DISTANCE = 0.01;
    
    /** @return the context for placing something */
    public static UseOnContext modifyContext(UseOnContext context) {
        Player player = context.getPlayer();
        Portal portal = getPortal(context.getLevel());
        if (player == null || portal == null || portal.getDestDim() != context.getLevel().dimension()) {
            return context;
        }
        
        Vec3 contentDirection = portal.getContentDirection();
        Vec3 placedCenter = Vec3.atCenterOf(new BlockPlaceContext(context).getClickedPos());
        if (placedCenter.subtract(portal.getDestPos()).dot(contentDirection) > -HIDDEN_DISTANCE) {
            return context;
        }
        
        Vec3 hitPos = context.getClickLocation();
        double hitDistance = hitPos.subtract(portal.getDestPos()).dot(contentDirection);
        Vec3 newHitPos = portal.inverseTransformPoint(
            hitPos.subtract(contentDirection.scale(hitDistance + SMALL_DISTANCE))
        );
        BlockPos newPos = BlockPos.containing(newHitPos);
        Level newLevel = portal.level();
        if (!newLevel.hasChunkAt(newPos) ||
            newLevel instanceof ServerLevel serverLevel && !serverLevel.mayInteract(player, newPos)
        ) {
            return context;
        }
        Vec3 side = portal.inverseTransformLocalVecNonScale(context.getClickedFace().getUnitVec3());
        // the place itself is clicked, like when replacing grass
        UseOnContext newContext = new UseOnContext(
            newLevel, player, context.getHand(), context.getItemInHand(),
            new BlockHitResult(newHitPos, Direction.getApproximateNearest(side.x, side.y, side.z), newPos, false)
        );
        return new BlockPlaceContext(newContext).replacingClickedOnBlock() ? newContext : context;
    }
    
    /** @return the last portal between the player and the clicked block */
    private static @Nullable Portal getPortal(Level level) {
        if (level.isClientSide()) {
            return BlockManipulationClient.getPortalToPointedBlock();
        }
        BlockManipulationServer.Context redirect = BlockManipulationServer.REDIRECT_CONTEXT.get();
        return redirect == null ? null : redirect.portal();
    }
}
