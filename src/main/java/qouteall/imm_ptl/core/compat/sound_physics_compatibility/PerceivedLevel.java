package qouteall.imm_ptl.core.compat.sound_physics_compatibility;

import com.sonicether.soundphysics.SoundPhysicsMod;
import com.sonicether.soundphysics.world.ClientLevelProxy;
import com.sonicether.soundphysics.world.ClonedClientLevel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;
import qouteall.imm_ptl.core.teleportation.PointTransformation;

import java.util.ArrayList;
import java.util.List;

/**
 * The world as the player perceives it:
 * the blocks that are behind a portal are the blocks of its other side.
 * It does not change after being created, so it can be used on the sound thread.
 */
@Environment(EnvType.CLIENT)
public class PerceivedLevel implements ClientLevelProxy {
    private static final double PORTAL_RANGE = 32;
    private static final int MAX_PORTALS = 3;
    private static final int OTHER_SIDE_RANGE = 2;
    
    private record Passage(
        Vec3 origin, Vec3 normal, Vec3 axisW, Vec3 axisH, double halfWidth, double halfHeight,
        PointTransformation transformation, Side side
    ) {
        /** @return the progress between the two positions where the plane is crossed, or 2 if it's not crossed */
        double getCrossing(Vec3 from, Vec3 to) {
            double fromDistance = from.subtract(origin).dot(normal);
            if (fromDistance < 0) {
                return 2;
            }
            double toDistance = to.subtract(origin).dot(normal);
            if (toDistance >= 0) {
                return 2;
            }
            double progress = fromDistance / (fromDistance - toDistance);
            Vec3 offset = from.lerp(to, progress).subtract(origin);
            return Math.abs(offset.dot(axisW)) <= halfWidth && Math.abs(offset.dot(axisH)) <= halfHeight ? progress : 2;
        }
    }
    
    private record Side(ClonedClientLevel level, List<Passage> passages) {}
    
    private final Side firstSide;
    private final Vec3 viewPos;
    
    private PerceivedLevel(Side firstSide, Vec3 viewPos) {
        this.firstSide = firstSide;
        this.viewPos = viewPos;
    }
    
    /** @return null if there is no portal nearby */
    static @Nullable PerceivedLevel create(Level level, Vec3 viewPos) {
        List<Portal> portals = CrossPortalSound.getPortalsInRange(level, viewPos, PORTAL_RANGE);
        if (portals.isEmpty()) {
            return null;
        }
        return new PerceivedLevel(
            createSide(level, viewPos, 1, portals, 0, SoundPhysicsMod.CONFIG.levelCloneRange.get()), viewPos
        );
    }
    
    private static Side createSide(
        Level level, Vec3 viewPos, double scale, List<Portal> portals, int depth, int range
    ) {
        List<Passage> passages = new ArrayList<>();
        for (Portal portal : portals) {
            Vec3 newViewPos = portal.transformPoint(viewPos);
            double newScale = scale * portal.getScaling();
            List<Portal> nextPortals = depth + 1 >= MAX_PORTALS ? List.of() :
                CrossPortalSound.getPortalsInRange(portal.getDestWorld(), newViewPos, PORTAL_RANGE * newScale);
            passages.add(new Passage(
                portal.getOriginPos(), portal.getNormal(), portal.getAxisW(), portal.getAxisH(),
                portal.getWidth() / 2, portal.getHeight() / 2, PointTransformation.of(portal),
                createSide(portal.getDestWorld(), newViewPos, newScale, nextPortals, depth + 1, OTHER_SIDE_RANGE)
            ));
        }
        return new Side(LevelCopies.get((ClientLevel) level, viewPos, range), passages);
    }
    
    @FunctionalInterface
    private interface Getter<T> {
        T get(ClonedClientLevel level, BlockPos pos);
    }
    
    private <T> T get(BlockPos pos, Getter<T> getter) {
        Side side = firstSide;
        if (side.passages.isEmpty()) {
            return getter.get(side.level, pos);
        }
        
        Vec3 from = viewPos;
        Vec3 to = Vec3.atCenterOf(pos);
        while (true) {
            Passage nearest = null;
            double nearestCrossing = 2;
            for (Passage passage : side.passages) {
                double crossing = passage.getCrossing(from, to);
                if (crossing < nearestCrossing) {
                    nearest = passage;
                    nearestCrossing = crossing;
                }
            }
            if (nearest == null) {
                break;
            }
            from = nearest.transformation.apply(from.lerp(to, nearestCrossing));
            to = nearest.transformation.apply(to);
            side = nearest.side;
        }
        return getter.get(side.level, BlockPos.containing(to));
    }
    
    @Override
    public BlockState getBlockState(BlockPos pos) {
        return get(pos, ClonedClientLevel::getBlockState);
    }
    
    @Override
    public FluidState getFluidState(BlockPos pos) {
        return get(pos, ClonedClientLevel::getFluidState);
    }
    
    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return get(pos, ClonedClientLevel::getBlockEntity);
    }
    
    @Override
    public int getHeight() {
        return firstSide.level.getHeight();
    }
    
    @Override
    public int getMinY() {
        return firstSide.level.getMinY();
    }
}
