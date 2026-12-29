package qouteall.imm_ptl.core.render;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.shape.BoxPortalShape;
import qouteall.q_misc_util.Helper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A portal that comes to the client together with the terrain appears like a part of the terrain.
 * The terrain appears section by section. The part of the portal that is on the blocks of a section
 * appears in the same frame as these blocks and fades in with them.
 * <p>
 * A section with a part of a portal is not built until the sections that are visible through that part are built.
 * Until then, the world in the portal is rendered without displaying it, otherwise its sections would not get built.
 */
@Environment(EnvType.CLIENT)
public class PortalArrival {
    /** In nanoseconds. Some chunks may never come, for example at the edge of the loaded area. */
    private static final long MAX_HOLDING_TIME = Helper.secondToNano(2);
    /** The sections of a portal that the player doesn't look at are released after that time. In ticks. */
    private static final int MAX_UNSEEN_TIME = 20;
    /** Only the sections in that distance to the destination have to be built. The other ones may appear later. */
    private static final int DESTINATION_RADIUS = 2;
    private static final int MAX_SECTION_NUM = 1000;
    /** A portal on the surface of a block or in the middle of a block belongs to that block. */
    private static final double BLOCK_OFFSET = 0.25;
    
    private enum State {
        /** The section waits for the sections behind the portal. */
        HOLDING,
        /** The part of the portal waits for the section. */
        WAITING,
        DISPLAYED
    }
    
    /** The part of the portal that belongs to a section. */
    private static class Part {
        private final ClientLevel level;
        private final long section;
        private State state;
        /** The time when the section was displayed or when it could be built. */
        private long startTime = -1;
        
        private Part(ClientLevel level, long section) {
            this.level = level;
            this.section = section;
            state = isBuilt(level, section) ? State.DISPLAYED : State.HOLDING;
            if (state == State.HOLDING) {
                changeHeldSection(level, section, 1);
            }
        }
        
        private void setState(State newState) {
            if (state == State.HOLDING && newState != State.HOLDING) {
                changeHeldSection(level, section, -1);
            }
            state = newState;
            startTime = newState == State.DISPLAYED ? System.nanoTime() : -1;
        }
        
        private void update(boolean isDestinationBuilt) {
            if (state == State.DISPLAYED) {
                return;
            }
            if (!canBeBuilt(level, section)) {
                startTime = -1;
                return;
            }
            long now = System.nanoTime();
            if (startTime == -1) {
                startTime = now;
            }
            if (state == State.HOLDING && (isDestinationBuilt || now - startTime > MAX_HOLDING_TIME)) {
                setState(State.WAITING);
            }
            // If the blocks are not displayed for another reason then the portal should not be displayed without them.
            if (state == State.WAITING && (!hasBlocks(level, section) || isBuilt(level, section))) {
                setState(State.DISPLAYED);
            }
        }
        
        /** Same as the opacity of the section. */
        private float getOpacity() {
            if (state != State.DISPLAYED) {
                return 0;
            }
            if (startTime == -1) {
                return 1;
            }
            double duration = Minecraft.getInstance().options.chunkSectionFadeInTime().get();
            RenderSection renderSection = !hasBlocks(level, section) ||
                !(ClientWorldLoader.getWorldRenderer(level.dimension()).viewArea() instanceof ImmPtlViewArea viewArea) ?
                null : viewArea.rawGet(section);
            if (renderSection != null) {
                return renderSection.getVisibility(Util.getMillis(), Util.toMillis(duration));
            }
            double time = (System.nanoTime() - startTime) / 1.0E9;
            return time >= duration ? 1 : (float) (time / duration);
        }
    }
    
    private static class Arrival {
        private final Long2ObjectOpenHashMap<Part> parts = new Long2ObjectOpenHashMap<>();
        private int unseenTime = 0;
        
        private void release() {
            for (Part part : parts.values()) {
                if (part.state == State.HOLDING) {
                    part.setState(State.WAITING);
                }
            }
        }
    }
    
    /** A part of the area of a portal. The points are relative to the camera. */
    public record AreaPart(List<Vec3[]> triangles, float opacity) {}
    
    /** The portals that are not completely displayed yet. */
    private static final Map<Portal, Arrival> arrivals = new MapMaker().weakKeys().makeMap();
    private static final Map<ClientLevel, Long2IntOpenHashMap> heldSections = new HashMap<>();
    
    public static void init() {
        Portal.CLIENT_PORTAL_SPAWN_EVENT.register(PortalArrival::onPortalAdded);
        IPGlobal.POST_CLIENT_TICK_EVENT.register(PortalArrival::tick);
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(() -> {
            arrivals.clear();
            heldSections.clear();
        });
    }
    
    private static void onPortalAdded(Portal portal) {
        if (portal.getIsGlobal() || !portal.isPortalValid() || !portal.isVisible() ||
            !(portal.level() instanceof ClientLevel level)
        ) {
            return;
        }
        
        AABB box = portal.getThinBoundingBox().move(getBlockOffset(portal));
        SectionPos min = SectionPos.of(BlockPos.containing(box.getMinPosition()));
        SectionPos max = SectionPos.of(BlockPos.containing(box.getMaxPosition()));
        long number = (max.x() - min.x() + 1L) * (max.y() - min.y() + 1L) * (max.z() - min.z() + 1L);
        if (number > MAX_SECTION_NUM) {
            return;
        }
        Arrival arrival = new Arrival();
        for (int x = min.x(); x <= max.x(); x++) {
            for (int y = min.y(); y <= max.y(); y++) {
                for (int z = min.z(); z <= max.z(); z++) {
                    long section = SectionPos.asLong(x, y, z);
                    arrival.parts.put(section, new Part(level, section));
                }
            }
        }
        if (arrival.parts.values().stream().anyMatch(part -> part.state != State.DISPLAYED)) {
            Arrival oldArrival = arrivals.put(portal, arrival);
            if (oldArrival != null) {
                oldArrival.release();
            }
        }
    }
    
    private static Vec3 getBlockOffset(Portal portal) {
        return portal.getPortalShape() instanceof BoxPortalShape ?
            Vec3.ZERO : portal.getNormal().scale(-BLOCK_OFFSET);
    }
    
    private static void changeHeldSection(ClientLevel level, long section, int change) {
        Long2IntOpenHashMap counts = heldSections.computeIfAbsent(level, key -> new Long2IntOpenHashMap());
        if (counts.addTo(section, change) + change <= 0) {
            counts.remove(section);
        }
        if (counts.isEmpty()) {
            heldSections.remove(level);
        }
        if (change < 0) {
            LevelRenderer levelRenderer = ClientWorldLoader.WORLD_RENDERER_MAP.get(level.dimension());
            if (levelRenderer != null) {
                SodiumInterface.invoker.onSectionsReleased(levelRenderer);
            }
        }
    }
    
    /** The section should not be displayed yet. If it's already displayed then it can still be rebuilt. */
    public static boolean isHeldBack(ClientLevel level, long section) {
        if (heldSections.isEmpty()) {
            return false;
        }
        Long2IntOpenHashMap counts = heldSections.get(level);
        return counts != null && counts.containsKey(section);
    }
    
    private static void tick() {
        for (Map.Entry<Portal, Arrival> entry : arrivals.entrySet()) {
            Portal portal = entry.getKey();
            Arrival arrival = entry.getValue();
            if (portal.isRemoved() || !portal.isVisible()) {
                arrival.release();
                arrivals.remove(portal);
            }
            else if (arrival.unseenTime++ > MAX_UNSEEN_TIME) {
                for (Part part : arrival.parts.values()) {
                    if (part.state == State.HOLDING && canBeBuilt(part.level, part.section)) {
                        part.setState(State.WAITING);
                    }
                }
            }
        }
    }
    
    /**
     * It's called when the portal would be rendered.
     *
     * @param canRenderWithoutDisplaying whether the sections behind the portal get built before displaying it
     */
    public static void update(Portal portal, Vec3 cameraPos, Frustum frustum, boolean canRenderWithoutDisplaying) {
        Arrival arrival = getArrival(portal);
        if (arrival == null) {
            return;
        }
        arrival.unseenTime = 0;
        
        boolean isHolding = arrival.parts.values().stream().anyMatch(part -> part.state == State.HOLDING);
        LongOpenHashSet unreadySections = isHolding && canRenderWithoutDisplaying ?
            getUnreadySections(portal, cameraPos, frustum) : new LongOpenHashSet();
        
        for (Part part : arrival.parts.values()) {
            part.update(!unreadySections.contains(part.section));
        }
        if (arrival.parts.values().stream().allMatch(part -> part.getOpacity() == 1)) {
            arrivals.remove(portal);
        }
    }
    
    /** The terrain that hides the portal is already displayed. So the terrain around the portal doesn't have to wait. */
    public static void onHidden(Portal portal) {
        Arrival arrival = getArrival(portal);
        if (arrival != null) {
            arrival.release();
        }
    }
    
    private static @Nullable Arrival getArrival(Portal portal) {
        return arrivals.isEmpty() ? null : arrivals.get(portal);
    }
    
    /** @return whether at least a part of the portal is displayed */
    public static boolean isDisplayed(Portal portal) {
        Arrival arrival = getArrival(portal);
        return arrival == null || arrival.parts.values().stream().anyMatch(part -> part.state == State.DISPLAYED);
    }
    
    /** @return the displayed parts of the area, or null if the whole area is displayed */
    public static @Nullable List<AreaPart> getDisplayedParts(
        Portal portal, List<Vec3[]> triangles, Vec3 cameraPos
    ) {
        Arrival arrival = getArrival(portal);
        if (arrival == null) {
            return null;
        }
        Vec3 offset = cameraPos.add(getBlockOffset(portal));
        Long2ObjectOpenHashMap<List<Vec3[]>> trianglesBySection = new Long2ObjectOpenHashMap<>();
        for (Vec3[] triangle : triangles) {
            List<List<Vec3>> polygons = List.of(List.of(
                triangle[0].add(offset), triangle[1].add(offset), triangle[2].add(offset)
            ));
            for (Direction.Axis axis : Direction.Axis.values()) {
                polygons = split(polygons, axis);
            }
            for (List<Vec3> polygon : polygons) {
                Vec3 center = polygon.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / polygon.size());
                List<Vec3[]> result = trianglesBySection.computeIfAbsent(
                    SectionPos.asLong(BlockPos.containing(center)), section -> new ArrayList<>()
                );
                for (int i = 2; i < polygon.size(); i++) {
                    result.add(new Vec3[]{
                        polygon.get(0).subtract(offset), polygon.get(i - 1).subtract(offset),
                        polygon.get(i).subtract(offset)
                    });
                }
            }
        }
        
        List<AreaPart> result = new ArrayList<>();
        trianglesBySection.forEach((section, sectionTriangles) -> {
            Part part = arrival.parts.get((long) section);
            if (part == null || part.state == State.DISPLAYED) {
                result.add(new AreaPart(sectionTriangles, part == null ? 1 : part.getOpacity()));
            }
        });
        return result;
    }
    
    /** Splits the polygons at the borders between the sections. */
    private static List<List<Vec3>> split(List<List<Vec3>> polygons, Direction.Axis axis) {
        List<List<Vec3>> result = new ArrayList<>();
        for (List<Vec3> polygon : polygons) {
            double min = polygon.stream().mapToDouble(pos -> pos.get(axis)).min().orElseThrow();
            double max = polygon.stream().mapToDouble(pos -> pos.get(axis)).max().orElseThrow();
            List<Vec3> rest = polygon;
            for (int border = (Mth.floor(min / 16) + 1) * 16; border < max; border += 16) {
                List<Vec3> front = clip(rest, axis, border, -1);
                if (front.size() >= 3) {
                    result.add(front);
                }
                rest = clip(rest, axis, border, 1);
            }
            if (rest.size() >= 3) {
                result.add(rest);
            }
        }
        return result;
    }
    
    private static List<Vec3> clip(List<Vec3> polygon, Direction.Axis axis, double border, int side) {
        List<Vec3> result = new ArrayList<>();
        for (int i = 0; i < polygon.size(); i++) {
            Vec3 a = polygon.get(i);
            Vec3 b = polygon.get((i + 1) % polygon.size());
            double distanceA = (a.get(axis) - border) * side;
            double distanceB = (b.get(axis) - border) * side;
            if (distanceA >= 0) {
                result.add(a);
            }
            if (distanceA * distanceB < 0) {
                // the result must be the same for the polygon on the other side of the edge
                boolean swaps = distanceA < 0;
                result.add(swaps ?
                    b.lerp(a, distanceB / (distanceB - distanceA)) :
                    a.lerp(b, distanceA / (distanceA - distanceB))
                );
            }
        }
        return result;
    }
    
    /** Without the chunks next to it, a section is not built. */
    static boolean canBeBuilt(ClientLevel level, long section) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (getChunk(level, SectionPos.x(section) + x, SectionPos.z(section) + z) == null) {
                    return false;
                }
            }
        }
        return true;
    }
    
    /** @return the sections with a part of the portal through which sections are visible that are not built yet */
    private static LongOpenHashSet getUnreadySections(Portal portal, Vec3 cameraPos, Frustum frustum) {
        ClientLevel level = ClientWorldLoader.getWorld(portal.getDestDim());
        SectionPos center = SectionPos.of(BlockPos.containing(portal.getDestPos()));
        LongOpenHashSet result = new LongOpenHashSet();
        for (int x = -DESTINATION_RADIUS; x <= DESTINATION_RADIUS; x++) {
            for (int z = -DESTINATION_RADIUS; z <= DESTINATION_RADIUS; z++) {
                boolean isNear = Math.max(Math.abs(x), Math.abs(z)) <= 1;
                boolean isLoaded = getChunk(level, center.x() + x, center.z() + z) != null;
                if (!isNear && !canBeBuilt(level, SectionPos.asLong(center.x() + x, 0, center.z() + z))) {
                    // it's at the edge of the loaded area
                    continue;
                }
                for (int y = -DESTINATION_RADIUS; y <= DESTINATION_RADIUS; y++) {
                    long section = SectionPos.asLong(center.x() + x, center.y() + y, center.z() + z);
                    if (!isLoaded || hasBlocks(level, section) && !isBuilt(level, section)) {
                        addSectionsInFront(portal, section, cameraPos, frustum, result);
                    }
                }
            }
        }
        return result;
    }
    
    /** If only a small part of the destination section is visible then it may be ignored. */
    private static void addSectionsInFront(
        Portal portal, long destSection, Vec3 cameraPos, Frustum frustum, LongOpenHashSet result
    ) {
        Vec3 blockOffset = getBlockOffset(portal);
        PortalOcclusion.VisibleArea visibleArea = PortalOcclusion.getVisibleArea(portal);
        for (Vec3 pos : getPointsInSection(portal, destSection)) {
            Vec3 hitPos = frustum.isVisible(new AABB(pos, pos)) ? portal.rayTrace(cameraPos, pos) : null;
            if (hitPos != null && (visibleArea == null || visibleArea.contains(portal, hitPos))) {
                result.add(SectionPos.asLong(BlockPos.containing(hitPos.add(blockOffset))));
            }
        }
    }
    
    static boolean isVisibleThrough(Portal portal, long destSection, Vec3 cameraPos) {
        return getPointsInSection(portal, destSection).stream()
            .anyMatch(pos -> portal.rayTrace(cameraPos, pos) != null);
    }
    
    /** @return some points of a section near the destination, transformed to the side of the player */
    private static List<Vec3> getPointsInSection(Portal portal, long destSection) {
        Vec3 origin = Vec3.atLowerCornerOf(SectionPos.of(destSection).origin());
        List<Vec3> result = new ArrayList<>();
        for (int x = 0; x <= 2; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = 0; z <= 2; z++) {
                    Vec3 pos = origin.add(1 + 7 * x, 1 + 7 * y, 1 + 7 * z);
                    if (pos.subtract(portal.getDestPos()).dot(portal.getContentDirection()) >= 0) {
                        result.add(portal.inverseTransformPoint(pos));
                    }
                }
            }
        }
        return result;
    }
    
    private static @Nullable LevelChunk getChunk(ClientLevel level, int x, int z) {
        return level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
    }
    
    static boolean hasBlocks(ClientLevel level, long section) {
        LevelChunk chunk = getChunk(level, SectionPos.x(section), SectionPos.z(section));
        int index = SectionPos.y(section) - level.getMinSectionY();
        return chunk != null && index >= 0 && index < level.getSectionsCount() &&
            !chunk.getSection(index).hasOnlyAir();
    }
    
    static boolean isBuilt(ClientLevel level, long section) {
        LevelRenderer levelRenderer = ClientWorldLoader.WORLD_RENDERER_MAP.get(level.dimension());
        if (levelRenderer == null) {
            return false;
        }
        if (levelRenderer.viewArea() instanceof ImmPtlViewArea viewArea) {
            RenderSection renderSection = viewArea.rawGet(section);
            return renderSection != null && renderSection.getSectionMesh() != CompiledSectionMesh.UNCOMPILED;
        }
        return levelRenderer.isSectionCompiledAndVisible(SectionPos.of(section).origin(), 0);
    }
}
