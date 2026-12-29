package qouteall.imm_ptl.core.block_manipulation;

import net.minecraft.client.Minecraft;
import com.mojang.datafixers.util.Pair;
import io.netty.buffer.Unpooled;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.q_misc_util.my_util.RayTraceResult;
import qouteall.q_misc_util.api.McRemoteProcedureCall;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalPlaceholderBlock;
import qouteall.imm_ptl.core.portal.PortalUtils;
import qouteall.q_misc_util.my_util.Tuple;

import java.util.function.Supplier;

public class BlockManipulationClient {
    private static final Minecraft client = Minecraft.getInstance();
    
    public static ResourceKey<Level> remotePointedDim;
    public static HitResult remoteHitResult;
    
    public static boolean isPointingToPortal() {
        return remotePointedDim != null;
    }
    
    @Nullable
    public static ClientLevel getRemotePointedWorld() {
        if (remotePointedDim == null) {
            return null;
        }
        return ClientWorldLoader.getWorld(BlockManipulationClient.remotePointedDim);
    }
    
    private static BlockHitResult createMissedHitResult(Vec3 from, Vec3 to) {
        Vec3 dir = to.subtract(from).normalize();
        
        return BlockHitResult.miss(to, Direction.getApproximateNearest(dir.x, dir.y, dir.z), BlockPos.containing(to));
    }
    
    /** The entity behind portals that the player points to. It's also in {@link Minecraft#hitResult}. */
    private static @Nullable Entity remotePointedEntity;
    private static List<Portal> portalsToPointedEntity = List.of();
    
    /** The portals between the player and the block that the player points to */
    private static List<Portal> portalsToPointedBlock = List.of();
    
    /** A portal that is in the same place as the surface of a block is in front of it. */
    private static final double BLOCK_DISTANCE_TOLERANCE = 0.02;
    
    /** The ray that passes through portals, in the coordinate of one side */
    private record Ray(ClientLevel world, Vec3 eyePos, Vec3 direction, double scale) {
        Vec3 getPoint(double distance) {
            return eyePos.add(direction.scale(distance * scale));
        }
        
        double getDistance(Vec3 point) {
            return point.distanceTo(eyePos) / scale;
        }
        
        Ray transform(Portal portal) {
            return new Ray(
                ClientWorldLoader.getWorld(portal.getDestDim()),
                portal.transformPoint(eyePos), portal.transformLocalVecNonScale(direction),
                scale * portal.getScaling()
            );
        }
    }
    
    private record PointedEntity(EntityHitResult hitResult, double distance, List<Portal> portals) {}
    
    /**
     * Vanilla already found the target without regarding portals.
     * Continue on the other side if there is a portal in front of that target.
     */
    public static void updatePointedBlock(float partialTick) {
        if (client.gameMode == null || client.level == null || client.player == null) {
            return;
        }
        
        remotePointedDim = null;
        remoteHitResult = null;
        remotePointedEntity = null;
        portalsToPointedEntity = List.of();
        portalsToPointedBlock = List.of();
        
        LocalPlayer player = client.player;
        if (!BlockManipulationServer.canDoCrossPortalInteractionEvent.invoker().test(player)) {
            return;
        }
        
        double blockRange = player.blockInteractionRange();
        AttackRange weaponRange = player.getActiveItem().get(DataComponents.ATTACK_RANGE);
        double entityRange = weaponRange != null ?
            weaponRange.effectiveMaxRange(player) : player.entityInteractionRange();
        double maxRange = Math.max(blockRange, entityRange);
        
        Ray ray = new Ray(
            client.level, player.getEyePosition(partialTick), player.getViewVector(partialTick), 1
        );
        if (raytracePortal(ray, 0, maxRange) == null) {
            return;
        }
        
        double beginDistance = 0;
        List<Portal> portals = new ArrayList<>();
        PointedEntity pointedEntity = null;
        BlockHitResult blockHitResult = null;
        double blockDistance = Double.MAX_VALUE;
        ClientLevel blockWorld = null;
        while (true) {
            RayTraceResult portalHit = null;
            Portal portal = null;
            if (portals.size() < CrossPortalInteraction.MAX_PORTALS) {
                Pair<Portal, RayTraceResult> pair = raytracePortal(ray, beginDistance, maxRange);
                if (pair != null) {
                    portal = pair.getFirst();
                    portalHit = pair.getSecond();
                }
            }
            double portalDistance = portalHit == null ? Double.MAX_VALUE : ray.getDistance(portalHit.hitPos());
            
            BlockHitResult currentBlockHitResult = raytraceBlock(
                ray, beginDistance, maxRange, player, portals.isEmpty() ? null : portals.getLast()
            );
            double currentBlockDistance = currentBlockHitResult == null ?
                Double.MAX_VALUE : ray.getDistance(currentBlockHitResult.getLocation());
            
            PointedEntity currentPointedEntity = raytraceEntity(
                ray, beginDistance, Math.min(portalDistance, currentBlockDistance), entityRange,
                portals, portal, player
            );
            if (currentPointedEntity != null &&
                (pointedEntity == null || currentPointedEntity.distance < pointedEntity.distance)
            ) {
                pointedEntity = currentPointedEntity;
            }
            
            if (portal == null || currentBlockDistance + BLOCK_DISTANCE_TOLERANCE < portalDistance) {
                blockHitResult = currentBlockHitResult;
                blockDistance = currentBlockDistance;
                blockWorld = ray.world;
                break;
            }
            
            portals.add(portal);
            ray = ray.transform(portal);
            beginDistance = portalDistance;
        }
        
        if (pointedEntity != null && pointedEntity.distance < blockDistance) {
            client.hitResult = pointedEntity.hitResult;
            client.crosshairPickEntity = pointedEntity.hitResult.getEntity();
            if (!pointedEntity.portals.isEmpty()) {
                remotePointedEntity = pointedEntity.hitResult.getEntity();
                portalsToPointedEntity = pointedEntity.portals;
            }
            return;
        }
        
        if (portals.isEmpty()) {
            // the target is in front of the portal
            return;
        }
        
        client.crosshairPickEntity = null;
        client.hitResult = createMissedHitResult(ray.getPoint(beginDistance), ray.getPoint(blockRange));
        if (blockHitResult != null && blockDistance < blockRange) {
            remoteHitResult = blockHitResult;
            remotePointedDim = blockWorld.dimension();
            portalsToPointedBlock = List.copyOf(portals);
        }
    }
    
    private static @Nullable Pair<Portal, RayTraceResult> raytracePortal(
        Ray ray, double beginDistance, double endDistance
    ) {
        // don't find the portal that it just came out from
        double begin = beginDistance == 0 ? 0 : beginDistance + 0.001;
        return PortalUtils.raytracePortals(
            ray.world, ray.getPoint(begin), ray.getPoint(endDistance), true,
            portal -> portal.isInteractableBy(client.player)
        ).orElse(null);
    }
    
    /**
     * @param occlusionDistance the distance to the nearest block or portal
     * @param portals the portals that the ray already passed through
     * @param nextPortal the portal that the ray will pass through
     */
    private static @Nullable PointedEntity raytraceEntity(
        Ray ray, double beginDistance, double occlusionDistance, double maxDistance,
        List<Portal> portals, @Nullable Portal nextPortal, LocalPlayer player
    ) {
        Vec3 from = ray.getPoint(0);
        Vec3 to = ray.getPoint(maxDistance);
        Portal lastPortal = portals.isEmpty() ? null : portals.getLast();
        
        PointedEntity result = null;
        for (Entity entity : ray.world.getEntities(
            player, new AABB(ray.getPoint(beginDistance), to).inflate(1), EntitySelector.CAN_BE_PICKED
        )) {
            if (entity.getRootVehicle() == player.getRootVehicle()) {
                continue;
            }
            
            AABB box = entity.getBoundingBox().inflate(entity.getPickRadius());
            Vec3 hitPos = box.clip(from, to).orElse(null);
            double distance;
            if (portals.isEmpty() && box.contains(from)) {
                if (!entity.canBePickedFromInside()) {
                    continue;
                }
                hitPos = hitPos == null ? from : hitPos;
                distance = 0;
            }
            else if (hitPos != null) {
                distance = ray.getDistance(hitPos);
            }
            else {
                continue;
            }
            
            // the part of an entity that goes through a portal is visible on the other side
            boolean isVisible = (distance >= beginDistance ||
                lastPortal != null && isBoxCrossingPlane(box, lastPortal.getDestPos(), lastPortal.getContentDirection())
            ) && (distance <= occlusionDistance ||
                nextPortal != null && isBoxCrossingPlane(box, nextPortal.getOriginPos(), nextPortal.getNormal())
            );
            
            if (isVisible && (result == null || distance < result.distance)) {
                result = new PointedEntity(new EntityHitResult(entity, hitPos), distance, List.copyOf(portals));
            }
        }
        return result;
    }
    
    private static boolean isBoxCrossingPlane(AABB box, Vec3 planePos, Vec3 planeNormal) {
        double centerDistance = box.getCenter().subtract(planePos).dot(planeNormal);
        double radius = 0.5 * (Math.abs(planeNormal.x) * box.getXsize() +
            Math.abs(planeNormal.y) * box.getYsize() + Math.abs(planeNormal.z) * box.getZsize());
        return Math.abs(centerDistance) < radius;
    }
    
    /**
     * @param lastPortal the portal that the ray came out from
     * @return null if there is no block
     */
    private static @Nullable BlockHitResult raytraceBlock(
        Ray ray, double beginDistance, double endDistance, LocalPlayer player, @Nullable Portal lastPortal
    ) {
        ClientLevel world = ray.world;
        // the first block may begin exactly at the portal
        Vec3 from = ray.getPoint(beginDistance == 0 ? 0 : beginDistance - 0.005);
        Vec3 to = ray.getPoint(endDistance);
        ClipContext context = new ClipContext(
            from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player
        );
        
        BlockHitResult result = BlockGetter.traverseBlocks(
            from, to, context,
            (c, blockPos) -> {
                BlockState blockState = world.getBlockState(blockPos);
                if (blockState.getBlock() == PortalPlaceholderBlock.instance ||
                    // the blocks that support the portal from behind
                    beginDistance != 0 && blockState.getBlock() == Blocks.BARRIER
                ) {
                    return null;
                }
                VoxelShape shape = c.getBlockShape(blockState, world, blockPos);
                BlockHitResult hitResult = world.clipWithInteractionOverride(
                    from, to, blockPos, shape, blockState
                );
                if (hitResult == null || lastPortal == null || !hitResult.isInside() &&
                    ray.getDistance(hitResult.getLocation()) >= beginDistance - 0.001
                ) {
                    return hitResult;
                }
                Vec3 firstPoint = ray.getPoint(beginDistance + 0.005);
                if (shape.toAabbs().stream().noneMatch(box -> box.move(blockPos).contains(firstPoint))) {
                    // it's directly behind the destination of the portal
                    return null;
                }
                // The portal cuts through the block. The surface of the cut is visible.
                Vec3 normal = lastPortal.getContentDirection();
                return new BlockHitResult(
                    ray.getPoint(beginDistance), Direction.getApproximateNearest(-normal.x, -normal.y, -normal.z),
                    blockPos.immutable(), false
                );
            },
            c -> null
        );
        
        if (result != null && result.getLocation().y < world.getMinY() + 0.1) {
            return new BlockHitResult(
                result.getLocation(), Direction.DOWN, result.getBlockPos(), result.isInside()
            );
        }
        return result;
    }
    
    static @Nullable Portal getPortalToPointedBlock() {
        return portalsToPointedBlock.isEmpty() ? null : portalsToPointedBlock.getLast();
    }
    
    /** The server needs to know the portals for placing blocks, see {@link PlacementAtPortal}. */
    public static void writePortalsToPointedBlock(FriendlyByteBuf buf) {
        CrossPortalInteraction.writePortals(buf, portalsToPointedBlock);
    }
    
    public static boolean isPointingToEntityBehindPortal(@Nullable Entity entity) {
        return entity != null && entity == remotePointedEntity;
    }
    
    /** Lets vanilla attack the pointed entity or interact with it, see {@link CrossPortalInteraction} */
    public static void interactWithRemoteEntity(Runnable action) {
        assert client.player != null;
        List<Portal> portals = portalsToPointedEntity;
        ClientLevel world = ClientWorldLoader.getWorld(portals.getLast().getDestDim());
        isInteractingWithRemoteEntity = true;
        try {
            CrossPortalInteraction.runBehindPortals(client.player, portals, () -> {
                if (world == client.level) {
                    action.run();
                }
                else {
                    ClientWorldLoader.withSwitchedWorld(world, action);
                }
            });
        }
        finally {
            isInteractingWithRemoteEntity = false;
        }
    }
    
    private static boolean isInteractingWithRemoteEntity = false;
    
    /** The server needs to know the portals between the player and the entity. */
    public static Packet<?> redirectEntityPacket(Packet<?> packet) {
        if (!isInteractingWithRemoteEntity) {
            return packet;
        }
        
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        switch (packet) {
            case ServerboundAttackPacket attackPacket -> {
                writeHeader(buf, CrossPortalInteraction.PacketType.ATTACK);
                ServerboundAttackPacket.STREAM_CODEC.encode(buf, attackPacket);
            }
            case ServerboundInteractPacket interactPacket -> {
                writeHeader(buf, CrossPortalInteraction.PacketType.INTERACT);
                ServerboundInteractPacket.STREAM_CODEC.encode(buf, interactPacket);
            }
            case ServerboundPlayerActionPacket actionPacket -> {
                writeHeader(buf, CrossPortalInteraction.PacketType.STAB);
                ServerboundPlayerActionPacket.STREAM_CODEC.encode(buf, actionPacket);
            }
            case ServerboundPickItemFromEntityPacket pickPacket -> {
                writeHeader(buf, CrossPortalInteraction.PacketType.PICK_ITEM);
                ServerboundPickItemFromEntityPacket.STREAM_CODEC.encode(buf, pickPacket);
            }
            default -> {
                return packet;
            }
        }
        return McRemoteProcedureCall.createPacketToSendToServer(
            "qouteall.imm_ptl.core.block_manipulation.CrossPortalInteraction.RemoteCallables.processEntityInteractionPacket",
            IPMcHelper.bufToBytes(buf)
        );
    }
    
    private static void writeHeader(FriendlyByteBuf buf, CrossPortalInteraction.PacketType type) {
        buf.writeEnum(type);
        CrossPortalInteraction.writePortals(buf, portalsToPointedEntity);
    }
    
    /**
     * It will not switch the dimension of client player
     */
    public static <T> T withSwitchedContext(
        Supplier<T> func, boolean transformHitResult
    ) {
        Validate.notNull(remoteHitResult);
        
        ClientLevel remoteWorld = getRemotePointedWorld();
        Validate.notNull(remoteWorld);
        
        HitResult effectiveHitResult;
        
        if (transformHitResult && (remoteHitResult instanceof BlockHitResult blockHitResult)) {
            Tuple<BlockHitResult, ResourceKey<Level>> r =
                BlockManipulationServer.getHitResultForPlacing(remoteWorld, blockHitResult);
            effectiveHitResult = r.getA();
            remoteWorld = ClientWorldLoader.getWorld(r.getB());
            Validate.notNull(remoteWorld);
            Validate.notNull(effectiveHitResult);
        }
        else {
            effectiveHitResult = remoteHitResult;
        }
        
        return ClientWorldLoader.withSwitchedWorld(
            remoteWorld, () -> {
                HitResult originalHitResult = client.hitResult;
                client.hitResult = effectiveHitResult;
                try {
                    return func.get();
                }
                finally {
                    client.hitResult = originalHitResult;
                }
            }
        );
    }

    @Nullable
    public static String getDebugString() {
        if (remotePointedDim == null) {
            return null;
        }
        if (remoteHitResult instanceof BlockHitResult blockHitResult) {
            return "Point:%s %d %d %d".formatted(
                remotePointedDim.identifier(),
                blockHitResult.getBlockPos().getX(),
                blockHitResult.getBlockPos().getY(),
                blockHitResult.getBlockPos().getZ()
            );
        }
        else {
            return null;
        }
    }
}
