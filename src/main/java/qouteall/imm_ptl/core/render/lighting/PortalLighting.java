package qouteall.imm_ptl.core.render.lighting;

import qouteall.imm_ptl.core.portal.animation.StableClientTimer;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface.ViewLights;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.ducks.IEPortalLitLevel;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalExtension;
import qouteall.imm_ptl.core.portal.animation.UnilateralPortalState;
import qouteall.imm_ptl.core.portal.shape.PortalShape;
import qouteall.q_misc_util.Helper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/**
 * The light of the other side shines through the portals, like through a hole in a wall.
 * So the brightness does not change suddenly at the portal when the places are not equally bright.
 * <p>
 * It only changes how the world looks. The light levels of the game logic, for example for the spawning of
 * monsters, are not changed.
 */
@Environment(EnvType.CLIENT)
public class PortalLighting {
    private static final Minecraft client = Minecraft.getInstance();
    
    private static final int MAX_LIGHT = 15;
    private static final Direction[] DIRECTIONS = Direction.values();
    
    /** Don't update the light in every tick while a portal is moving. */
    private static final int MIN_UNCHANGED_TICKS = 5;
    
    /** The unit is ticks. */
    private static final int ONE_WAY_CHECK_INTERVAL = 20;
    
    private static final long MAX_NANOSECONDS_PER_TICK = 3_000_000;
    
    private static final Map<Portal, Area> areas = new LinkedHashMap<>();
    private static final Map<ClientLevel, List<Area>> areasOfLevel = new HashMap<>();
    
    /** If it changes then the lighting should be updated. */
    private record Geometry(
        Vec3 originPos, Vec3 destPos, ResourceKey<Level> destDim, Vec3 axisW, Vec3 axisH,
        double width, double height, double scaling, Vec3 contentDirection, Vec3 contentUp, PortalShape shape,
        boolean isEnabled
    ) {
        static Geometry of(Portal portal) {
            return new Geometry(
                portal.getOriginPos(), portal.getDestPos(), portal.getDestDim(),
                portal.getAxisW(), portal.getAxisH(), portal.getWidth(), portal.getHeight(),
                portal.getScaling(), portal.getContentDirection(), portal.transformLocalVecNonScale(portal.getAxisH()),
                portal.getPortalShape(), portal.isVisible() && IPGlobal.enableLightThroughPortals
            );
        }
    }
    
    /** What one portal does to the light in front of it. */
    static class Area {
        final Portal portal;
        final ClientLevel level;
        
        private @Nullable Geometry geometry;
        private int unchangedTicks = 0;
        private boolean needsUpdate = true;
        private int neighborsHash = 0;
        /** The key is the section. The high bits are the sky light, the low bits are the block light. */
        private Long2ObjectMap<byte[]> light = Long2ObjectMaps.emptyMap();
        
        PortalShape shape;
        UnilateralPortalState portalState;
        /** The portal goes through blocks and not between them. */
        boolean isCuttingBlocks;
        /** Contains the blocks near the portal */
        AABB borderBox;
        private AABB destBox;
        
        /** It's the destination of the portal. Then it's not part of the list of areas. */
        private final boolean isReversed;
        /** Not null if the portal only works in one direction */
        private @Nullable PortalSeam seam;
        private int updateCount = 0;
        private boolean isOneWay = false;
        
        private Area(Portal portal, ClientLevel level, boolean isReversed) {
            this.portal = portal;
            this.level = level;
            this.isReversed = isReversed;
        }
        
        Area(Portal portal) {
            this(portal, (ClientLevel) portal.level(), false);
        }
        
        /** @return the destination of the portal, as if there was a portal that leads back */
        static @Nullable Area createReversed(Portal portal) {
            ClientLevel destLevel = ClientWorldLoader.getOptionalWorld(portal.getDestDim());
            if (destLevel == null) {
                return null;
            }
            Area area = new Area(portal, destLevel, true);
            area.shape = portal.getPortalShape().getReverse();
            area.portalState = portal.getOtherSideState();
            area.isCuttingBlocks = PortalNeighbors.isCuttingBlocks(area.portalState);
            area.borderBox = area.shape.getBoundingBox(area.portalState, false, 0.001).inflate(PortalNeighbors.RANGE);
            return area;
        }
        
        private @Nullable ClientLevel getOtherLevel() {
            return isReversed ? (ClientLevel) portal.level() : ClientWorldLoader.getOptionalWorld(portal.getDestDim());
        }
        
        private Vec3 transformPoint(Vec3 point) {
            return isReversed ? portal.inverseTransformPoint(point) : portal.transformPoint(point);
        }
        
        boolean isActive() {
            return geometry != null && geometry.isEnabled && portalState != null;
        }
        
        private boolean isInShape(Vec3 localPos) {
            return shape.raytracePortalShapeByLocalPos(
                portalState, new Vec3(localPos.x(), localPos.y(), 1), new Vec3(localPos.x(), localPos.y(), -1), 0.001
            ) != null;
        }
        
        /** Finds what is on the other side instead of the blocks right behind the portal. */
        void forEachNeighbor(AABB limit, BiConsumer<BlockPos, PortalNeighbors.Neighbor> consumer) {
            AABB box = borderBox.intersect(limit);
            for (BlockPos pos : BlockPos.betweenClosed(
                BlockPos.containing(box.getMinPosition()), BlockPos.containing(box.getMaxPosition())
            )) {
                Vec3 center = Vec3.atCenterOf(pos);
                Vec3 localPos = portalState.transformGlobalToLocal(center);
                if (localPos.z() >= (isCuttingBlocks ? -PortalNeighbors.HALF_BLOCK : 0) || localPos.z() <= -PortalNeighbors.RANGE ||
                    Math.abs(localPos.x()) > portalState.width() / 2 + 1 ||
                    Math.abs(localPos.y()) > portalState.height() / 2 + 1
                ) {
                    continue;
                }
                // All blocks around a vertex should agree on what is there.
                // Otherwise the shadow of the wall around the portal would suddenly end.
                if (isCuttingBlocks || isInShape(localPos)) {
                    addNeighbor(pos, center, consumer);
                }
                else if (isReversed) {
                    // the wall around the portal, on the side of the viewer
                    addNeighbor(pos, center.subtract(portalState.getNormal().scale(2 * localPos.z())), consumer);
                }
            }
        }
        
        /**
         * The portal can go through the middle of blocks. When someone looks out of this portal from the other side,
         * then the half block on the other side is in front of the half block on this side.
         * So the positions are moved by one block. The block itself also has the neighbor in front of it,
         * because the shading of a surface inside a block is a mixture of both.
         */
        void forEachNeighborOfCut(AABB limit, BiConsumer<BlockPos, PortalNeighbors.Neighbor> consumer) {
            if (!isCuttingBlocks) {
                return;
            }
            Vec3 normal = portalState.getNormal();
            AABB box = borderBox.intersect(limit);
            for (BlockPos pos : BlockPos.betweenClosed(
                BlockPos.containing(box.getMinPosition()), BlockPos.containing(box.getMaxPosition())
            )) {
                Vec3 center = Vec3.atCenterOf(pos);
                Vec3 localPos = portalState.transformGlobalToLocal(center);
                if (localPos.z() < PortalNeighbors.HALF_BLOCK &&
                    Math.abs(localPos.x()) < portalState.width() / 2 + 1 &&
                    Math.abs(localPos.y()) < portalState.height() / 2 + 1
                ) {
                    boolean isCut = localPos.z() > -PortalNeighbors.HALF_BLOCK;
                    addNeighbor(pos, isCut ? center : center.add(normal), consumer);
                }
            }
        }
        
        private void addNeighbor(BlockPos pos, Vec3 point, BiConsumer<BlockPos, PortalNeighbors.Neighbor> consumer) {
            ClientLevel destLevel = getOtherLevel();
            BlockPos destPos = BlockPos.containing(transformPoint(point));
            if (destLevel != null && destLevel.hasChunkAt(destPos)) {
                consumer.accept(pos, new PortalNeighbors.Neighbor(
                    destLevel.getBlockState(destPos),
                    destLevel.getBrightness(LightLayer.SKY, destPos),
                    destLevel.getBrightness(LightLayer.BLOCK, destPos)
                ));
            }
        }
        
        private int computeNeighborsHash() {
            int[] hash = {1};
            BiConsumer<BlockPos, PortalNeighbors.Neighbor> consumer = (pos, neighbor) -> hash[0] =
                31 * hash[0] + (System.identityHashCode(neighbor.state()) * 31 + neighbor.skyLight()) * 31 +
                    neighbor.blockLight();
            forEachNeighbor(borderBox, consumer);
            forEachNeighborOfCut(borderBox, consumer);
            return hash[0];
        }
    }
    
    public static void init() {
        Portal.CLIENT_PORTAL_TICK_SIGNAL.register(portal -> {
            if (!(portal instanceof Mirror) && !portal.getIsGlobal() && !areas.containsKey(portal)) {
                Area area = new Area(portal);
                areas.put(portal, area);
                areasOfLevel.computeIfAbsent(area.level, l -> new ArrayList<>()).add(area);
            }
        });
        IPGlobal.POST_CLIENT_TICK_EVENT.register(PortalLighting::tick);
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(PortalLighting::cleanUp);
        ClientWorldLoader.CLIENT_DIMENSION_DYNAMIC_REMOVE_EVENT.register(dim -> cleanUp());
    }
    
    private static void cleanUp() {
        areas.clear();
        areasOfLevel.clear();
        litSeams.clear();
        nextLitSeams.clear();
        exit = null;
    }
    
    static Collection<Area> getAreas(ClientLevel level) {
        return areasOfLevel.getOrDefault(level, List.of());
    }
    
    /** @return the light that comes through portals. The high bits are the sky light, the low bits are the block light. */
    public static int getPackedLight(ClientLevel level, BlockPos pos) {
        Long2ObjectMap<byte[]> portalLight = ((IEPortalLitLevel) level).ip_getPortalLight();
        if (portalLight.isEmpty()) {
            return 0;
        }
        return get(portalLight, pos);
    }
    
    private static int get(Long2ObjectMap<byte[]> light, BlockPos pos) {
        byte[] section = light.get(SectionPos.asLong(pos));
        return section == null ? 0 : section[SectionPos.sectionRelativePos(pos)] & 255;
    }
    
    public static int combine(ClientLevel level, LightLayer layer, BlockPos pos, int light) {
        if (light >= MAX_LIGHT) {
            return light;
        }
        int packed = getPackedLight(level, pos);
        return packed == 0 ? light : Math.max(light, unpack(packed, layer));
    }
    
    private static int unpack(int packed, LightLayer layer) {
        return layer == LightLayer.SKY ? packed >> 4 : packed & 15;
    }
    
    public static void onBlockChanged(ClientLevel level, BlockPos pos) {
        if (!areas.isEmpty() || !litSeams.isEmpty()) {
            onChanged(level, new AABB(pos).inflate(PortalNeighbors.RANGE));
        }
    }
    
    /** The blocks or the light changed. */
    public static void onSectionChanged(ClientLevel level, int sectionX, int sectionY, int sectionZ) {
        if (!areas.isEmpty() || !litSeams.isEmpty()) {
            onChanged(level, getSectionBox(SectionPos.asLong(sectionX, sectionY, sectionZ)));
        }
    }
    
    public static void onSectionsChanged(
        ClientLevel level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ
    ) {
        if (!areas.isEmpty() || !litSeams.isEmpty()) {
            onChanged(level, getSectionBox(SectionPos.asLong(minX, minY, minZ))
                .minmax(getSectionBox(SectionPos.asLong(maxX, maxY, maxZ))));
        }
    }
    
    private static AABB getSectionBox(long section) {
        double x = SectionPos.sectionToBlockCoord(SectionPos.x(section));
        double y = SectionPos.sectionToBlockCoord(SectionPos.y(section));
        double z = SectionPos.sectionToBlockCoord(SectionPos.z(section));
        return new AABB(x, y, z, x + 16, y + 16, z + 16);
    }
    
    private static void onChanged(ClientLevel level, AABB box) {
        for (Map<List<Portal>, LitSeam> map : List.of(litSeams, nextLitSeams)) {
            for (LitSeam litSeam : map.values()) {
                if (litSeam.level == level && litSeam.lightBox != null && litSeam.lightBox.intersects(box)) {
                    litSeam.isOutdated = true;
                }
            }
        }
        for (Area area : areas.values()) {
            if (area.needsUpdate || !area.isActive()) {
                continue;
            }
            if (area.level == level && area.borderBox.intersects(box.inflate(MAX_LIGHT)) ||
                area.geometry.destDim == level.dimension() && area.destBox.intersects(box)
            ) {
                area.needsUpdate = true;
            }
        }
    }
    
    private static void tick() {
        long time = StableClientTimer.getStableTickTime();
        litSeams.values().removeIf(litSeam -> Math.abs(time - litSeam.lastUsedTime) > 20);
        nextLitSeams.keySet().retainAll(litSeams.keySet());
        if (client.level == null || areas.isEmpty()) {
            return;
        }
        
        List<Area> outdatedAreas = new ArrayList<>();
        for (Area area : List.copyOf(areas.values())) {
            boolean isRemoved = area.portal.isRemoved() || area.portal.level() != area.level;
            Geometry geometry = isRemoved ? null : Geometry.of(area.portal);
            if (!isRemoved && geometry.equals(area.geometry)) {
                area.unchangedTicks++;
            }
            else {
                if (area.isActive()) {
                    // the shading before the change
                    markBorderDirty(area);
                    setLight(area, Long2ObjectMaps.emptyMap());
                }
                // the first time is not a movement
                area.unchangedTicks = area.geometry == null ? MIN_UNCHANGED_TICKS : 0;
                area.geometry = geometry;
                area.portalState = null;
                area.needsUpdate = true;
                area.neighborsHash = 0;
                area.seam = null;
            }
            if (!isRemoved && (area.portal.tickCount % ONE_WAY_CHECK_INTERVAL == 0 || area.portalState == null)) {
                boolean isOneWay = isOneWay(area.portal);
                if (isOneWay != area.isOneWay) {
                    area.isOneWay = isOneWay;
                    area.needsUpdate = true;
                }
            }
            if (isRemoved) {
                areas.remove(area.portal);
                areasOfLevel.get(area.level).remove(area);
            }
            else if (area.needsUpdate && geometry.isEnabled && area.unchangedTicks >= MIN_UNCHANGED_TICKS) {
                outdatedAreas.add(area);
            }
        }
        
        long startTime = System.nanoTime();
        for (Area area : outdatedAreas) {
            update(area);
            // it should not always be the first one in the next tick
            areas.remove(area.portal);
            areas.put(area.portal, area);
            if (System.nanoTime() - startTime > MAX_NANOSECONDS_PER_TICK) {
                break;
            }
        }
    }
    
    private static void update(Area area) {
        area.needsUpdate = false;
        if (area.portalState == null) {
            Portal portal = area.portal;
            area.shape = portal.getPortalShape();
            area.portalState = portal.getThisSideState();
            area.isCuttingBlocks = PortalNeighbors.isCuttingBlocks(area.portalState);
            area.borderBox = portal.getThinBoundingBox().inflate(PortalNeighbors.RANGE);
            area.destBox = Helper.transformBox(area.borderBox, portal::transformPoint);
        }
        
        int neighborsHash = area.computeNeighborsHash();
        if (neighborsHash != area.neighborsHash) {
            area.neighborsHash = neighborsHash;
            markBorderDirty(area);
        }
        
        setLight(area, propagate(area));
        
        area.updateCount++;
        Area destination = area.isOneWay ? Area.createReversed(area.portal) : null;
        area.seam = destination == null ? null : PortalSeam.create(
            destination.level, BlockPos.containing(destination.portalState.position()), destination, null
        );
    }
    
    public static boolean isOneWayPortal(Portal portal) {
        Area area = areas.get(portal);
        return area != null && area.isActive() && area.isOneWay;
    }
    
    private static boolean isOneWay(Portal portal) {
        if (PortalExtension.get(portal).reversePortal != null) {
            return false;
        }
        ClientLevel destLevel = ClientWorldLoader.getOptionalWorld(portal.getDestDim());
        return destLevel != null && getAreas(destLevel).stream()
            .noneMatch(other -> Portal.isReversePortal(portal, other.portal));
    }
    
    /** The graphics settings or the textures changed. The meshes of the sections are also rebuilt then. */
    public static void invalidateSeams() {
        for (Area area : areas.values()) {
            if (area.isOneWay) {
                area.seam = null;
                area.needsUpdate = true;
            }
        }
        litSeams.clear();
        nextLitSeams.clear();
    }
    
    /** The blocks that moving lights shine on only in one view */
    private static class LitSeam {
        private final ClientLevel level;
        private final @Nullable Area area;
        private final int areaUpdateCount;
        private final ViewLights lights;
        private final @Nullable AABB lightBox;
        private final CompletableFuture<PortalSeam> seam;
        private boolean isOutdated = false;
        private long lastUsedTime;
        
        /** @param executor where the shading of the blocks is computed */
        private LitSeam(
            ClientLevel level, @Nullable Area area, ViewLights lights, BlockPos origin, boolean canFade, Executor executor
        ) {
            this.level = level;
            this.area = area;
            this.areaUpdateCount = area == null ? 0 : area.updateCount;
            this.lights = lights;
            // the smooth lighting depends on the neighbors
            this.lightBox = lights.getBox() == null ? null : lights.getBox().inflate(1);
            this.seam = CompletableFuture.supplyAsync(PortalSeam.prepare(
                level, origin, area != null && area.isOneWay ? Area.createReversed(area.portal) : null, lights, canFade
            ), executor);
        }
        
        /** The blocks or the portal changed. */
        private boolean isWrong(ClientLevel level, @Nullable Area area) {
            return isOutdated || this.level != level || this.area != area ||
                area != null && area.updateCount != areaUpdateCount;
        }
        
        private boolean canBeUsed(ClientLevel level, @Nullable Area area, ViewLights lights) {
            return !isWrong(level, area) && (this.lights == lights || this.lights.isSimilarTo(lights));
        }
    }
    
    /**
     * The player just came out of a portal that only works in one direction. What was corrected in the view of the
     * portal slowly turns into what the destination really looks like.
     */
    private static class Exit {
        private final ClientLevel level;
        /** Null if the player then went through another portal */
        private final @Nullable Area area;
        private final double startTime;
        
        private Exit(ClientLevel level, @Nullable Area area, double startTime) {
            this.level = level;
            this.area = area;
            this.startTime = startTime;
        }
    }
    
    /** The unit is ticks. */
    private static final double EXIT_DURATION = 20;
    
    private static @Nullable Exit exit;
    
    private static double getTime() {
        return StableClientTimer.getStableTickTime() + StableClientTimer.getStablePartialTicks();
    }
    
    public static void onPlayerTeleported(Portal portal) {
        Area area = areas.get(portal);
        if (isOneWayPortal(portal)) {
            exit = new Exit(client.level, area, getTime());
            // the same blocks are now seen without the portal
            litSeams.remove(List.of());
            nextLitSeams.remove(List.of());
            LitSeam litSeam = litSeams.get(List.of(portal));
            if (litSeam != null) {
                litSeams.put(List.of(), litSeam);
            }
        }
        else if (getExitStrength() > 0) {
            exit = new Exit(client.level, null, exit.startTime);
        }
    }
    
    /** @return how much of the view of the last portal remains, between 0 and 1 */
    public static float getExitStrength() {
        if (exit == null) {
            return 0;
        }
        double strength = 1 - (getTime() - exit.startTime) / EXIT_DURATION;
        if (strength <= 0 || strength > 1.1 || exit.level != client.level) {
            exit = null;
            return 0;
        }
        return (float) Math.min(strength, 1);
    }
    
    /** The key is what {@link PortalRendering#getViewPath} returns. */
    private static final Map<List<Portal>, LitSeam> litSeams = new HashMap<>();
    
    /** They replace the ones in the other map when they are finished. */
    private static final Map<List<Portal>, LitSeam> nextLitSeams = new HashMap<>();
    
    private static final Executor LIT_SEAM_EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Portal light");
        thread.setDaemon(true);
        return thread;
    });
    
    /**
     * A light that moves slightly should not interrupt the rendering, so the shading is then computed in another
     * thread. Until it's finished, the light is displayed where it was.
     */
    private static LitSeam getLitSeam(List<Portal> path, @Nullable Area area, ViewLights lights, Vec3 cameraPos) {
        LitSeam litSeam = litSeams.get(path);
        LitSeam next = nextLitSeams.get(path);
        if (next != null && next.seam.isDone()) {
            nextLitSeams.remove(path);
            litSeam = next.seam.isCompletedExceptionally() ? null : next;
            next = null;
        }
        boolean isUsable = litSeam != null && !litSeam.isWrong(client.level, area);
        if (!isUsable || next == null && !litSeam.canBeUsed(client.level, area, lights)) {
            BlockPos origin = BlockPos.containing(area == null ? cameraPos : area.portal.getDestPos());
            // the player can go through the portal at any time. Then it fades
            boolean canFade = path.size() <= 1;
            LitSeam newLitSeam = new LitSeam(
                client.level, area, lights, origin, canFade, isUsable ? LIT_SEAM_EXECUTOR : Runnable::run
            );
            if (isUsable) {
                nextLitSeams.put(path, newLitSeam);
            }
            else {
                nextLitSeams.remove(path);
                litSeam = newLitSeam;
            }
        }
        litSeams.put(path, litSeam);
        litSeam.lastUsedTime = StableClientTimer.getStableTickTime();
        return litSeam;
    }
    
    /** Called when rendering a view. Draws the blocks that look different than in the other views. */
    public static void submitSeam(Vec3 cameraPos, SubmitNodeCollector collector) {
        List<Portal> path = PortalRendering.getViewPath();
        float strength = path.isEmpty() ? getExitStrength() : 1;
        if (strength <= 0) {
            return;
        }
        Area area;
        if (path.isEmpty()) {
            area = exit.area;
        }
        else {
            // the view bobbing can also move the camera through a portal before the player
            area = areas.get(path.getLast());
            if (area != null && !area.isActive()) {
                area = null;
            }
        }
        ViewLights lights = IPGlobal.enableLightThroughPortals ?
            DynamicLightsInterface.invoker.getViewLights(path) : null;
        if (lights == null) {
            if (area != null && area.seam != null) {
                area.seam.submit(cameraPos, collector, strength);
            }
            return;
        }
        getLitSeam(path, area, lights, cameraPos).seam.join().submit(cameraPos, collector, strength);
    }
    
    private static void markBorderDirty(Area area) {
        LongSet sections = new LongOpenHashSet();
        AABB box = area.borderBox;
        SectionPos.betweenClosedStream(
            SectionPos.blockToSectionCoord(box.minX), SectionPos.blockToSectionCoord(box.minY),
            SectionPos.blockToSectionCoord(box.minZ), SectionPos.blockToSectionCoord(box.maxX),
            SectionPos.blockToSectionCoord(box.maxY), SectionPos.blockToSectionCoord(box.maxZ)
        ).forEach(section -> sections.add(section.asLong()));
        markDirty(area.level, sections);
    }
    
    private static void markDirty(ClientLevel level, LongSet sections) {
        LevelExtractor extractor = ClientWorldLoader.getWorldExtractor(level.dimension());
        sections.forEach(section -> extractor.setSectionDirty(
            SectionPos.x(section), SectionPos.y(section), SectionPos.z(section)
        ));
    }
    
    /** The light that belongs to the level, without the one that comes through portals. */
    private static int getOwnLight(ClientLevel level, LightLayer layer, BlockPos pos) {
        return level.getLightEngine().getLayerListener(layer).getLightValue(pos);
    }
    
    /** The light that goes into the portal on its other side. */
    private static int getSourceLight(Area area, ClientLevel destLevel, LightLayer layer, BlockPos pos) {
        int result = getOwnLight(destLevel, layer, pos);
        if (get(((IEPortalLitLevel) destLevel).ip_getPortalLight(), pos) == 0) {
            return result;
        }
        for (Area other : getAreas(destLevel)) {
            // otherwise the light would keep itself alive by going back and forth
            if (other.isActive() && !leadsBack(area.portal, other.portal)) {
                result = Math.max(result, unpack(get(other.light, pos), layer));
            }
        }
        return result;
    }
    
    private static boolean leadsBack(Portal portal, Portal other) {
        return Math.abs(other.getNormal().dot(portal.getContentDirection())) > 0.999 &&
            Math.abs(other.getOriginPos().subtract(portal.getDestPos()).dot(portal.getContentDirection())) < 0.01;
    }
    
    private static Long2ObjectMap<byte[]> propagate(Area area) {
        ClientLevel destLevel = ClientWorldLoader.getOptionalWorld(area.portal.getDestDim());
        if (destLevel == null) {
            return Long2ObjectMaps.emptyMap();
        }
        
        Vec3 normal = area.portal.getNormal();
        Direction outwards = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        Long2ObjectMap<byte[]> result = new Long2ObjectOpenHashMap<>();
        LongArrayFIFOQueue skyQueue = new LongArrayFIFOQueue();
        LongArrayFIFOQueue blockQueue = new LongArrayFIFOQueue();
        
        for (BlockPos pos : BlockPos.betweenClosed(
            BlockPos.containing(area.borderBox.getMinPosition()), BlockPos.containing(area.borderBox.getMaxPosition())
        )) {
            Vec3 center = Vec3.atCenterOf(pos);
            Vec3 localPos = area.portalState.transformGlobalToLocal(center);
            if (localPos.z() <= -PortalNeighbors.HALF_BLOCK || localPos.z() > 1 ||
                !area.isInShape(localPos) || !area.level.hasChunkAt(pos)
            ) {
                continue;
            }
            if (localPos.z() < PortalNeighbors.HALF_BLOCK) {
                // The portal cuts through the block. The other half of the same block is on the other side.
                BlockPos samePos = BlockPos.containing(area.portal.transformPoint(center));
                int dampening = area.level.getBlockState(pos).getLightDampening();
                if (dampening < MAX_LIGHT && destLevel.hasChunkAt(samePos)) {
                    spreadTo(area, result, LightLayer.SKY, pos,
                        getSourceLight(area, destLevel, LightLayer.SKY, samePos) - dampening, skyQueue);
                    spreadTo(area, result, LightLayer.BLOCK, pos,
                        getSourceLight(area, destLevel, LightLayer.BLOCK, samePos) - dampening, blockQueue);
                }
                continue;
            }
            BlockPos sourcePos = BlockPos.containing(area.portal.transformPoint(center.subtract(normal)));
            if (!destLevel.hasChunkAt(sourcePos)) {
                continue;
            }
            int dampening = getDampening(
                destLevel.getBlockState(sourcePos), area.level.getBlockState(pos), outwards
            );
            int sky = getSourceLight(area, destLevel, LightLayer.SKY, sourcePos);
            int block = getSourceLight(area, destLevel, LightLayer.BLOCK, sourcePos);
            boolean isSunlight = sky == MAX_LIGHT && outwards == Direction.DOWN && dampening == 1;
            spreadTo(area, result, LightLayer.SKY, pos, isSunlight ? sky : sky - dampening, skyQueue);
            spreadTo(area, result, LightLayer.BLOCK, pos, block - dampening, blockQueue);
        }
        
        spread(area, result, LightLayer.SKY, skyQueue);
        spread(area, result, LightLayer.BLOCK, blockQueue);
        return result;
    }
    
    private static int getDampening(BlockState from, BlockState to, Direction direction) {
        return LightEngine.getLightDampeningInto(from, to, direction, Math.max(1, to.getLightDampening()));
    }
    
    private static void spreadTo(
        Area area, Long2ObjectMap<byte[]> light, LightLayer layer, BlockPos pos, int value, LongArrayFIFOQueue queue
    ) {
        if (value <= 0 || value <= unpack(get(light, pos), layer) || value <= getOwnLight(area.level, layer, pos)) {
            return;
        }
        byte[] section = light.computeIfAbsent(SectionPos.asLong(pos), k -> new byte[4096]);
        int index = SectionPos.sectionRelativePos(pos);
        section[index] = (byte) (layer == LightLayer.SKY ?
            section[index] & 15 | value << 4 : section[index] & 240 | value);
        queue.enqueue(pos.asLong());
    }
    
    private static void spread(Area area, Long2ObjectMap<byte[]> light, LightLayer layer, LongArrayFIFOQueue queue) {
        ClientLevel level = area.level;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nextPos = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty()) {
            pos.set(queue.dequeueLong());
            int value = unpack(get(light, pos), layer);
            BlockState state = level.getBlockState(pos);
            for (Direction direction : DIRECTIONS) {
                nextPos.setWithOffset(pos, direction);
                if (level.isOutsideBuildHeight(nextPos) || !level.hasChunkAt(nextPos)) {
                    continue;
                }
                int dampening = getDampening(state, level.getBlockState(nextPos), direction);
                boolean isSunlight = layer == LightLayer.SKY && value == MAX_LIGHT &&
                    direction == Direction.DOWN && dampening == 1;
                int nextValue = isSunlight ? value : value - dampening;
                if (nextValue > 0 && !isBehindPortal(area, nextPos)) {
                    spreadTo(area, light, layer, nextPos, nextValue, queue);
                }
            }
        }
    }
    
    private static boolean isBehindPortal(Area area, BlockPos pos) {
        Vec3 localPos = area.portalState.transformGlobalToLocal(Vec3.atCenterOf(pos));
        return localPos.z() < -PortalNeighbors.HALF_BLOCK && localPos.z() > -1.5 && area.isInShape(localPos);
    }
    
    private static void setLight(Area area, Long2ObjectMap<byte[]> light) {
        Long2ObjectMap<byte[]> oldLight = area.light;
        area.light = light;
        
        LongSet possiblyChangedSections = new LongOpenHashSet(light.keySet());
        possiblyChangedSections.addAll(oldLight.keySet());
        possiblyChangedSections.removeIf((long section) -> Arrays.equals(oldLight.get(section), light.get(section)));
        if (possiblyChangedSections.isEmpty()) {
            return;
        }
        
        IEPortalLitLevel level = (IEPortalLitLevel) area.level;
        Long2ObjectMap<byte[]> combined = new Long2ObjectOpenHashMap<>(level.ip_getPortalLight());
        LongSet sectionsToRebuild = new LongOpenHashSet();
        possiblyChangedSections.forEach(section -> {
            byte[] oldCombined = combined.get(section);
            byte[] newCombined = combineAreas(area.level, section);
            if (newCombined == null) {
                combined.remove(section);
            }
            else {
                combined.put(section, newCombined);
            }
            addSectionsToRebuild(section, oldCombined, newCombined, sectionsToRebuild);
        });
        level.ip_setPortalLight(combined);
        
        markDirty(area.level, sectionsToRebuild);
        // the light can go through several portals
        for (Area other : areas.values()) {
            if (other != area && !other.needsUpdate && other.isActive() &&
                other.geometry.destDim == area.level.dimension() &&
                possiblyChangedSections.longStream().anyMatch(s -> other.destBox.intersects(getSectionBox(s)))
            ) {
                other.needsUpdate = true;
            }
        }
    }
    
    private static byte @Nullable [] combineAreas(ClientLevel level, long section) {
        byte[] result = null;
        boolean isShared = false;
        for (Area area : getAreas(level)) {
            byte[] light = area.light.get(section);
            if (light == null) {
                continue;
            }
            if (result == null) {
                result = light;
                isShared = true;
                continue;
            }
            if (isShared) {
                result = result.clone();
                isShared = false;
            }
            for (int i = 0; i < result.length; i++) {
                int a = result[i] & 255;
                int b = light[i] & 255;
                result[i] = (byte) (Math.max(a & 240, b & 240) | Math.max(a & 15, b & 15));
            }
        }
        return result;
    }
    
    /** The smooth lighting at the border of a section depends on the light in the next section. */
    private static void addSectionsToRebuild(
        long section, byte @Nullable [] oldLight, byte @Nullable [] newLight, LongSet output
    ) {
        for (int i = 0; i < 4096; i++) {
            if ((oldLight == null ? 0 : oldLight[i]) == (newLight == null ? 0 : newLight[i])) {
                continue;
            }
            int x = SectionPos.sectionRelativeX((short) i);
            int y = SectionPos.sectionRelativeY((short) i);
            int z = SectionPos.sectionRelativeZ((short) i);
            for (int offsetX = x == 0 ? -1 : 0; offsetX <= (x == 15 ? 1 : 0); offsetX++) {
                for (int offsetY = y == 0 ? -1 : 0; offsetY <= (y == 15 ? 1 : 0); offsetY++) {
                    for (int offsetZ = z == 0 ? -1 : 0; offsetZ <= (z == 15 ? 1 : 0); offsetZ++) {
                        output.add(SectionPos.offset(section, offsetX, offsetY, offsetZ));
                    }
                }
            }
        }
    }
}
