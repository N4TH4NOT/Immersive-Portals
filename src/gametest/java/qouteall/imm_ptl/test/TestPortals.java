package qouteall.imm_ptl.test;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.function.Consumer;

/** Used by the tests on both client and server. */
public class TestPortals {
    public static void fill(ServerLevel level, BlockPos from, BlockPos to, Block block) {
        fill(level, from, to, block.defaultBlockState());
    }
    
    public static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState state) {
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            level.setBlockAndUpdate(pos, state);
        }
    }
    
    /** Creates a portal that faces positive z. */
    public static Portal createPortal(
        ServerLevel level, Vec3 origin, double width, double height,
        ResourceKey<Level> destinationDimension, Vec3 destination
    ) {
        Portal portal = Portal.ENTITY_TYPE.create(level, EntitySpawnReason.COMMAND);
        portal.setOriginPos(origin);
        portal.setAxisW(new Vec3(1, 0, 0));
        portal.setAxisH(new Vec3(0, 1, 0));
        portal.setWidth(width);
        portal.setHeight(height);
        portal.setDestDim(destinationDimension);
        portal.setDestination(destination);
        return portal;
    }
    
    public static Portal spawnPortal(
        ServerLevel level, Vec3 origin, double width, double height,
        ResourceKey<Level> destinationDimension, Vec3 destination, Consumer<Portal> adjustment
    ) {
        Portal portal = createPortal(level, origin, width, height, destinationDimension, destination);
        adjustment.accept(portal);
        PortalAPI.spawnServerEntity(portal);
        return portal;
    }
}
