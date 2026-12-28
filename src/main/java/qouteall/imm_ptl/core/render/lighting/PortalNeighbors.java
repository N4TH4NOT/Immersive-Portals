package qouteall.imm_ptl.core.render.lighting;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
    
    public record Neighbor(BlockState state, int skyLight, int blockLight) {}
    
    private record Side(
        PortalShape shape, UnilateralPortalState portalState, Long2ObjectMap<Neighbor> neighbors
    ) {}
    
    private final List<Side> sides;
    
    /** The portals that the current block is in front of. */
    private final List<Side> activeSides = new ArrayList<>();
    private Vec3 currentBlock = Vec3.ZERO;
    
    private PortalNeighbors(List<Side> sides) {
        this.sides = sides;
    }
    
    /** @return null if there is no portal near the section, which is the usual case */
    public static @Nullable PortalNeighbors create(ClientLevel level, SectionPos section) {
        AABB box = null;
        List<Side> sides = null;
        for (PortalLighting.Area area : PortalLighting.getAreas(level)) {
            if (box == null) {
                box = AABB.encapsulatingFullBlocks(
                    section.origin(), section.origin().offset(15, 15, 15)
                ).inflate(RANGE);
            }
            if (!area.isActive() || !area.borderBox.intersects(box)) {
                continue;
            }
            Long2ObjectMap<Neighbor> neighbors = new Long2ObjectOpenHashMap<>();
            area.forEachNeighbor(box, (pos, neighbor) -> neighbors.put(pos.asLong(), neighbor));
            if (!neighbors.isEmpty()) {
                if (sides == null) {
                    sides = new ArrayList<>();
                }
                sides.add(new Side(area.shape, area.portalState, neighbors));
            }
        }
        return sides == null ? null : new PortalNeighbors(sides);
    }
    
    /** The following calls are for the neighbors of that block. */
    public void beginBlock(int x, int y, int z) {
        activeSides.clear();
        currentBlock = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        for (Side side : sides) {
            UnilateralPortalState state = side.portalState;
            Vec3 localPos = state.transformGlobalToLocal(currentBlock);
            if (localPos.z() > 0 && localPos.z() < RANGE &&
                Math.abs(localPos.x()) < state.width() / 2 + RANGE &&
                Math.abs(localPos.y()) < state.height() / 2 + RANGE
            ) {
                activeSides.add(side);
            }
        }
    }
    
    /** @return null if no portal is between the current block and that position */
    public @Nullable Neighbor get(int x, int y, int z) {
        if (activeSides.isEmpty()) {
            return null;
        }
        for (Side side : activeSides) {
            Neighbor neighbor = side.neighbors.get(BlockPos.asLong(x, y, z));
            if (neighbor != null && side.shape.raytracePortalShape(
                side.portalState, currentBlock, new Vec3(x + 0.5, y + 0.5, z + 0.5), 0.001
            ) != null) {
                return neighbor;
            }
        }
        return null;
    }
}
