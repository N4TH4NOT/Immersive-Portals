package qouteall.imm_ptl.core.compat.dynamic_lights_compatibility;

import java.util.Optional;
import java.util.Objects;
import qouteall.q_misc_util.Helper;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;
import qouteall.imm_ptl.core.render.lighting.LitView;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface.ViewLights;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import dev.lambdaurora.lambdynlights.DynamicLightsConfig;
import dev.lambdaurora.lambdynlights.engine.CellHasher;
import dev.lambdaurora.lambdynlights.engine.DynamicLightingEngine;
import dev.lambdaurora.lambdynlights.engine.lookup.SpatialLookupEntry;
import dev.lambdaurora.lambdynlights.engine.scheduler.ChunkRebuildScheduler;
import dev.lambdaurora.lambdynlights.engine.scheduler.ChunkRebuildStatus;
import dev.lambdaurora.lambdynlights.engine.source.DynamicLightSource;
import dev.lambdaurora.lambdynlights.engine.source.EntityDynamicLightSource;
import dev.lambdaurora.lambdynlights.engine.source.EntityDynamicLightSourceBehavior;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.compat.DynamicLightsInterface;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.particle.PortalParticles;
import qouteall.q_misc_util.my_util.Plane;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * LambDynamicLights assumes that there is only one level.
 * This gives it separate light sources, a separate lookup and a separate scheduler for every level.
 * <p>
 * A light source near the destination of a portal also shines on the side from which it's seen through the portal.
 * It's added there at the position where it's seen. Nothing shines in the other direction, because the destination
 * should not change if there is no portal that leads back. Then the light is only added to the view of the portal,
 * see {@link DynamicLightsInterface.ViewLights}.
 */
@Environment(EnvType.CLIENT)
public class PortalDynamicLights {
    /** The distance that a light can reach, and one block for the smooth lighting */
    private static final double MAX_DISTANCE = DynamicLightingEngine.MAX_RADIUS + 1;
    /** The light in the blocks behind the portal affects the smooth lighting of the blocks in front of it. */
    private static final double MARGIN = 1.1;
    private static final int MAX_PORTAL_LAYER = 2;
    
    /** Implemented by the main class of LambDynamicLights */
    public interface Owner {
        DynamicLightsConfig ip_getConfig();
        
        ChunkRebuildScheduler ip_createScheduler();
        
        /** Updates the lookup and the sections of the level that's selected. */
        void ip_updateLevel(boolean isRefreshing);
        
        boolean ip_takeRefreshRequest();
    }
    
    public static class LevelLights {
        public final Set<DynamicLightSource> sources = new HashSet<>();
        public final Set<DynamicLightSource> toAdd = new HashSet<>();
        public final List<DynamicLightSource> toClear = new ArrayList<>();
        public final ChunkRebuildScheduler scheduler;
        public final DynamicLightingEngine engine;
        
        private final List<PlacedSource> placedSources = new ArrayList<>();
        /** The last positions of the ones that shine through portals */
        private Map<Key, PlacedSource> sourcesFromPortals = new HashMap<>();
        private Map<Key, PlacedSource> nextSourcesFromPortals = new HashMap<>();
        private final LongSet dirtySections = new LongOpenHashSet();
        
        private LevelLights(Owner owner) {
            scheduler = owner.ip_createScheduler();
            engine = new DynamicLightingEngine(owner.ip_getConfig());
        }
    }
    
    private record Key(int sourceId, UUID portal, @Nullable UUID previousPortal) {}
    
    // the threads that build sections read it
    private static final Map<ClientLevel, LevelLights> lightsOfLevel = new ConcurrentHashMap<>();
    
    private static final Map<ClientLevel, List<Portal>> portalsToLevel = new HashMap<>();
    
    private static @Nullable Owner owner;
    private static @Nullable LevelLights selected;
    private static boolean isUpdateRequested = false;
    /** The lookup is only computed when it's enabled in the options of LambDynamicLights. */
    private static boolean isEnabled = false;
    
    /**
     * LambDynamicLights removes the entities that leave a level. The ones that arrive in another level
     * would only shine again after their next tick there.
     */
    private static final Set<Entity> removedEntities = new HashSet<>();
    
    public static void init() {
        IPGlobal.POST_CLIENT_TICK_EVENT.register(PortalDynamicLights::tick);
        DynamicLightsInterface.invoker = new DynamicLightsInterface.Invoker() {
            @Override
            public int getBlockLight(Entity entity, ClientLevel level, BlockPos pos, int blockLight) {
                EntityDynamicLightSource source = (EntityDynamicLightSource) entity;
                int ownLight = isEnabled ? source.getLuminance() : 0;
                return Math.max(blockLight, Math.max(ownLight, (int) getLightLevel(level, pos)));
            }
            
            @Override
            public @Nullable ViewLights getViewLights(List<Portal> portals) {
                return PortalDynamicLights.getViewLights(portals);
            }
            
            @Override
            public void onPlayerTeleported(Portal portal) {
                PortalDynamicLights.onPlayerTeleported(portal);
            }
        };
    }
    
    private static @Nullable LevelLights get(@Nullable ClientLevel level) {
        if (level == null) {
            return null;
        }
        LevelLights lights = lightsOfLevel.get(level);
        if (lights == null && owner != null && Minecraft.getInstance().isSameThread()) {
            lights = new LevelLights(owner);
            lightsOfLevel.put(level, lights);
        }
        return lights;
    }
    
    /** The one that LambDynamicLights currently works on */
    public static @Nullable LevelLights getSelected() {
        return selected != null ? selected : get(Minecraft.getInstance().level);
    }
    
    private static <T> T withSelected(@Nullable LevelLights lights, Supplier<T> action) {
        LevelLights old = selected;
        selected = lights;
        try {
            return action.get();
        }
        finally {
            selected = old;
        }
    }
    
    private static @Nullable ClientLevel getLevel(DynamicLightSource source) {
        if (source instanceof Entity entity) {
            return entity.level() instanceof ClientLevel level ? level : null;
        }
        if (source instanceof Particle) {
            return ((IEPortalParticle) source).ip_getLevel();
        }
        return null;
    }
    
    public static <T> T withLevelOf(Owner owner, DynamicLightSource source, Supplier<T> action) {
        PortalDynamicLights.owner = owner;
        ClientLevel level = getLevel(source);
        if (level != null) {
            return withSelected(get(level), action);
        }
        // the ones that other mods define don't have a level. use the one where it was added
        for (LevelLights lights : lightsOfLevel.values()) {
            if (lights.sources.contains(source)) {
                return withSelected(lights, action);
            }
        }
        return action.get();
    }
    
    public static void forEachLevel(Runnable action) {
        for (LevelLights lights : lightsOfLevel.values()) {
            withSelected(lights, () -> {
                action.run();
                return null;
            });
        }
    }
    
    public static void onRemoving(DynamicLightSource source) {
        if (source instanceof Entity entity && lightsOfLevel.values().stream().anyMatch(
            lights -> lights.sources.contains(source)
        )) {
            removedEntities.add(entity);
        }
    }
    
    public static void clear() {
        lightsOfLevel.clear();
        portalsToLevel.clear();
        removedEntities.clear();
        viewLights.clear();
        remainingLights.clear();
    }
    
    /** All levels are updated after ticking, so that the light on both sides belongs to the same position. */
    public static void requestUpdate(Owner owner) {
        PortalDynamicLights.owner = owner;
        isUpdateRequested = true;
    }
    
    private static void tick() {
        if (!remainingLights.isEmpty()) {
            remainingLights.forEach(light -> light.age++);
            remainingLights.removeIf(light -> light.age > FADING_TIME || light.level != Minecraft.getInstance().level);
        }
        update();
    }
    
    private static void update() {
        if (!isUpdateRequested || owner == null || !ClientWorldLoader.getIsInitialized()) {
            return;
        }
        isUpdateRequested = false;
        isEnabled = false;
        viewLights.clear();
        boolean isRefreshing = owner.ip_takeRefreshRequest();
        
        lightsOfLevel.keySet().removeIf(level -> !ClientWorldLoader.getClientWorlds().contains(level));
        ClientWorldLoader.getClientWorlds().forEach(PortalDynamicLights::get);
        
        lightsOfLevel.forEach(PortalDynamicLights::moveLeavingSources);
        for (Entity entity : removedEntities) {
            if (entity.isRemoved() || !DynamicLightingEngine.canLightUp(entity)) {
                continue;
            }
            EntityDynamicLightSource source = (EntityDynamicLightSource) entity;
            // players don't shine when it's called for the first time in another level
            source.dynamicLightTick();
            source.dynamicLightTick();
            if (source.getLuminance() > 0) {
                addSource(getLevel(source), source);
            }
        }
        removedEntities.clear();
        lightsOfLevel.forEach((level, lights) -> {
            lights.placedSources.clear();
            for (DynamicLightSource source : lights.sources) {
                if (source instanceof EntityDynamicLightSource entity) {
                    lights.placedSources.add(new PlacedSource(
                        entity.getDynamicLightId(), source instanceof Particle,
                        new Vec3(entity.getDynamicLightX(), entity.getDynamicLightY(), entity.getDynamicLightZ()),
                        entity.getLuminance(), null, 1
                    ));
                }
            }
        });
        
        portalsToLevel.clear();
        for (ClientLevel level : lightsOfLevel.keySet()) {
            for (Portal portal : PortalParticles.getPortals(level)) {
                if (!portal.isRemoved() && portal.getDestWorld() instanceof ClientLevel destination) {
                    portalsToLevel.computeIfAbsent(destination, l -> new ArrayList<>()).add(portal);
                }
            }
        }
        lightsOfLevel.forEach((level, lights) -> {
            for (PlacedSource source : lights.placedSources) {
                shineThroughPortals(level, source, null, 1);
            }
        });
        
        lightsOfLevel.forEach((level, lights) -> {
            markChangedSections(lights);
            ClientWorldLoader.withSwitchedWorld(level, () -> withSelected(lights, () -> {
                owner.ip_updateLevel(isRefreshing);
                lights.dirtySections.forEach(section -> Minecraft.getInstance().levelExtractor.setSectionDirty(
                    SectionPos.x(section), SectionPos.y(section), SectionPos.z(section)
                ));
                lights.dirtySections.clear();
                return null;
            }));
        });
    }
    
    /**
     * An entity stays the same object when it goes to another dimension.
     * It should shine there immediately.
     */
    private static void moveLeavingSources(ClientLevel level, LevelLights lights) {
        lights.sources.removeIf(source -> {
            ClientLevel newLevel = getLevel(source);
            if (newLevel == null || newLevel == level) {
                return false;
            }
            lights.toAdd.remove(source);
            if (source instanceof EntityDynamicLightSourceBehavior entity) {
                lights.dirtySections.addAll(entity.lambdynlights$getTrackedLitChunkPos());
            }
            addSource(newLevel, source);
            return true;
        });
    }
    
    private static void addSource(@Nullable ClientLevel level, DynamicLightSource source) {
        LevelLights lights = level == null ? null : lightsOfLevel.get(level);
        if (lights != null && lights.sources.add(source)) {
            lights.toAdd.add(source);
        }
    }
    
    private static void shineThroughPortals(
        ClientLevel level, PlacedSource source, @Nullable Portal lastPortal, int layer
    ) {
        if (source.luminance <= 0) {
            return;
        }
        for (Portal portal : portalsToLevel.getOrDefault(level, List.of())) {
            Vec3 visiblePos = portal.inverseTransformPoint(source.pos);
            if (portal.getThinBoundingBox().distanceToSqr(visiblePos) > MAX_DISTANCE * MAX_DISTANCE) {
                continue;
            }
            if (lastPortal != null && visiblePos.distanceToSqr(lastPortal.transformPoint(source.pos)) < 0.01) {
                // it leads back
                continue;
            }
            ClientLevel visibleLevel = (ClientLevel) portal.level();
            LevelLights lights = lightsOfLevel.get(visibleLevel);
            if (lights == null) {
                continue;
            }
            PlacedSource result = new PlacedSource(
                source.id, source.isParticle, visiblePos, source.luminance,
                new Plane(portal.getOriginPos(), portal.getNormal()), 1
            );
            lights.nextSourcesFromPortals.put(new Key(
                source.isParticle ? -source.id - 1 : source.id, portal.getUUID(),
                lastPortal == null ? null : lastPortal.getUUID()
            ), result);
            if (layer < MAX_PORTAL_LAYER) {
                shineThroughPortals(visibleLevel, result, portal, layer + 1);
            }
        }
    }
    
    private static void markChangedSections(LevelLights lights) {
        Map<Key, PlacedSource> oldSources = lights.sourcesFromPortals;
        Map<Key, PlacedSource> newSources = lights.nextSourcesFromPortals;
        
        lights.placedSources.addAll(newSources.values());
        newSources.replaceAll((key, source) -> {
            PlacedSource old = oldSources.remove(key);
            if (old != null && old.isSimilarTo(source)) {
                // the sections were built for this position
                return old;
            }
            if (old != null) {
                old.gatherSections(lights.dirtySections);
            }
            source.gatherSections(lights.dirtySections);
            return source;
        });
        oldSources.values().forEach(source -> source.gatherSections(lights.dirtySections));
        
        lights.sourcesFromPortals = newSources;
        lights.nextSourcesFromPortals = new HashMap<>();
    }
    
    /** The ones that other mods define don't shine through portals. */
    public static List<DynamicLightSource> getSourcesForLookup(LevelLights lights) {
        isEnabled = true;
        List<DynamicLightSource> result = new ArrayList<>(lights.placedSources);
        for (DynamicLightSource source : lights.sources) {
            if (!(source instanceof EntityDynamicLightSource)) {
                result.add(source);
            }
        }
        return result;
    }
    
    /** @return the level that the view shows. It's not known for the views of other mods. */
    private static @Nullable ClientLevel getLevel(BlockAndLightGetter view) {
        if (view instanceof ClientLevel level) {
            return level;
        }
        return view instanceof IEPortalNeighborHolder holder ? holder.ip_getClientLevel() : null;
    }
    
    public static double getLightLevel(BlockAndLightGetter view, BlockPos pos) {
        ClientLevel level = getLevel(view);
        if (view instanceof LitView litView) {
            return litView.addViewLight(pos, getLightLevelInAllViews(level, pos));
        }
        if (view instanceof IEPortalNeighborHolder) {
            // the meshes of the sections are for all views
            return getLightLevelInAllViews(level, pos);
        }
        return getLightLevel(level == null ? Minecraft.getInstance().level : level, pos);
    }
    
    /** It's for the things that are drawn separately for every view, such as entities. */
    public static double getLightLevel(@Nullable ClientLevel level, BlockPos pos) {
        double result = getLightLevelInAllViews(level, pos);
        Minecraft client = Minecraft.getInstance();
        if (isEnabled && client.isSameThread() && level == client.level) {
            ViewLights lights = getViewLights(PortalRendering.getViewPath());
            if (lights != null) {
                return Math.max(result, lights.getLevel(pos));
            }
        }
        return result;
    }
    
    private static double getLightLevelInAllViews(@Nullable ClientLevel level, BlockPos pos) {
        LevelLights lights = level == null ? null : lightsOfLevel.get(level);
        return lights == null ? 0 : lights.engine.getDynamicLightLevel(pos);
    }
    
    /** LambDynamicLights updates the far light sources less often. They may be near a portal. */
    public static boolean isNearThroughPortal(EntityDynamicLightSource source) {
        if (!(getLevel(source) instanceof ClientLevel level)) {
            return false;
        }
        Vec3 pos = new Vec3(source.getDynamicLightX(), source.getDynamicLightY(), source.getDynamicLightZ());
        return PortalParticles.getSqrDistanceToCamera(level, pos, Double.MAX_VALUE) < 32 * 32;
    }
    
    /** The results since the last update */
    private static final Map<List<Portal>, Optional<ViewLightsImpl>> viewLights = new HashMap<>();
    
    /**
     * The lights that shone on the destination only in the view of the portal before the player went through it.
     * The light that comes with the player will soon be in the meshes of the sections.
     * The other ones stay behind the portal, so they slowly disappear.
     */
    private static final List<RemainingLight> remainingLights = new ArrayList<>();
    
    /** The unit is ticks. */
    private static final int MESH_UPDATE_TIME = 10;
    private static final int FADING_TIME = 40;
    
    private static class RemainingLight {
        final ClientLevel level;
        final PlacedSource source;
        int age = 0;
        
        RemainingLight(ClientLevel level, PlacedSource source) {
            this.level = level;
            this.source = source;
        }
        
        /** @return null if it's over */
        @Nullable PlacedSource getSource() {
            if (level != Minecraft.getInstance().level || level == null) {
                return null;
            }
            LevelLights lights = lightsOfLevel.get(level);
            if (lights != null) {
                for (PlacedSource newSource : lights.placedSources) {
                    if (newSource.id == source.id && newSource.isParticle == source.isParticle &&
                        newSource.clipping == null
                    ) {
                        return age < MESH_UPDATE_TIME ? newSource : null;
                    }
                }
            }
            double strength = source.strength * (1 - (double) age / FADING_TIME);
            return strength <= 0 ? null : new PlacedSource(
                source.id, source.isParticle, source.pos, source.luminance, source.clipping, strength
            );
        }
    }
    
    private static void onPlayerTeleported(Portal portal) {
        if (owner == null || !isEnabled || !(portal.getDestWorld() instanceof ClientLevel destination)) {
            return;
        }
        ViewLightsImpl lights = getViewLights(List.of(portal));
        remainingLights.clear();
        if (lights != null) {
            for (PlacedSource source : lights.sources) {
                remainingLights.add(new RemainingLight(destination, source));
            }
        }
        // the light should immediately be on the other side
        isUpdateRequested = true;
        update();
    }
    
    private static @Nullable ViewLightsImpl getViewLights(List<Portal> portals) {
        if (!isEnabled || lightsOfLevel.isEmpty() || portals.isEmpty() && remainingLights.isEmpty()) {
            return null;
        }
        Optional<ViewLightsImpl> result = viewLights.get(portals);
        if (result == null) {
            result = Optional.ofNullable(computeViewLights(portals));
            viewLights.put(List.copyOf(portals), result);
        }
        return result.orElse(null);
    }
    
    private static @Nullable ViewLightsImpl computeViewLights(List<Portal> portals) {
        if (portals.isEmpty()) {
            List<PlacedSource> sources = remainingLights.stream()
                .map(RemainingLight::getSource).filter(Objects::nonNull).toList();
            return sources.isEmpty() ? null : new ViewLightsImpl(sources, List.of(), true);
        }
        
        Portal portal = portals.getLast();
        if (portal instanceof Mirror ||
            !(portal.level() instanceof ClientLevel level && portal.getDestWorld() instanceof ClientLevel destination)
        ) {
            return null;
        }
        ViewLightsImpl outerLights = getViewLights(portals.subList(0, portals.size() - 1));
        List<PlacedSource> visibleSources = new ArrayList<>();
        boolean isOneWay = PortalLighting.isOneWayPortal(portal);
        if (outerLights != null) {
            visibleSources.addAll(outerLights.sources);
        }
        if (isOneWay && lightsOfLevel.containsKey(level)) {
            visibleSources.addAll(lightsOfLevel.get(level).placedSources);
        }
        
        AABB portalBox = portal.getThinBoundingBox();
        Plane clipping = new Plane(portal.getDestPos(), portal.getContentDirection());
        List<PlacedSource> sources = new ArrayList<>();
        for (PlacedSource source : visibleSources) {
            if (source.luminance > 0 && portalBox.distanceToSqr(source.pos) < MAX_DISTANCE * MAX_DISTANCE &&
                // it can be slightly behind the portal just before it goes to the other side
                source.pos.subtract(portal.getOriginPos()).dot(portal.getNormal()) > -1
            ) {
                sources.add(new PlacedSource(
                    source.id, source.isParticle, portal.transformPoint(source.pos),
                    source.luminance, clipping, source.strength
                ));
            }
        }
        
        // they are already in the meshes of the sections, but not in the blocks that are only drawn in this view
        List<PlacedSource> ownSources = new ArrayList<>();
        AABB destBox = Helper.transformBox(portalBox, portal::transformPoint);
        double range = sources.isEmpty() ? MAX_DISTANCE + 2 : MAX_DISTANCE * 2 + 2;
        if ((isOneWay || !sources.isEmpty()) && lightsOfLevel.containsKey(destination)) {
            for (PlacedSource source : lightsOfLevel.get(destination).placedSources) {
                if (source.luminance > 0 && destBox.distanceToSqr(source.pos) < range * range) {
                    ownSources.add(source);
                }
            }
        }
        return sources.isEmpty() && ownSources.isEmpty() ? null :
            new ViewLightsImpl(sources, ownSources, outerLights != null && outerLights.isTemporary);
    }
    
    private static class ViewLightsImpl implements ViewLights {
        private final List<PlacedSource> sources;
        private final List<PlacedSource> ownSources;
        private final boolean isTemporary;
        private final @Nullable AABB box;
        
        private ViewLightsImpl(List<PlacedSource> sources, List<PlacedSource> ownSources, boolean isTemporary) {
            this.sources = sources;
            this.ownSources = ownSources;
            this.isTemporary = isTemporary;
            AABB box = null;
            for (PlacedSource source : sources) {
                AABB sourceBox = source.getBox();
                box = box == null ? sourceBox : box.minmax(sourceBox);
            }
            this.box = box;
        }
        
        @Override
        public double getLevel(BlockPos pos) {
            double result = 0;
            for (PlacedSource source : sources) {
                result = Math.max(result, source.getLevel(pos));
            }
            return result;
        }
        
        @Override
        public boolean canReach(BlockPos pos) {
            Vec3 center = Vec3.atCenterOf(pos);
            for (PlacedSource source : sources) {
                if (source.pos.distanceToSqr(center) < MAX_DISTANCE * MAX_DISTANCE && !source.isClipped(center, 0.5)) {
                    return true;
                }
            }
            return false;
        }
        
        @Override
        public @Nullable AABB getBox() {
            return box;
        }
        
        @Override
        public boolean isTemporary() {
            return isTemporary;
        }
        
        @Override
        public boolean isSimilarTo(ViewLights other) {
            return other instanceof ViewLightsImpl lights && isTemporary == lights.isTemporary &&
                isSimilar(sources, lights.sources) && isSimilar(ownSources, lights.ownSources);
        }
        
        private static boolean isSimilar(List<PlacedSource> a, List<PlacedSource> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!a.get(i).isSimilarTo(b.get(i))) {
                    return false;
                }
            }
            return true;
        }
    }
    
    /**
     * A light source as it was when updating.
     *
     * @param clipping If it's not null then it only shines on this side of the plane.
     * @param strength It's less than 1 for the lights that slowly disappear.
     */
    private record PlacedSource(
        int id, boolean isParticle, Vec3 pos, int luminance, @Nullable Plane clipping, double strength
    ) implements DynamicLightSource {
        private boolean isSimilarTo(PlacedSource other) {
            return id == other.id && isParticle == other.isParticle && luminance == other.luminance &&
                strength == other.strength &&
                Math.abs(pos.x - other.pos.x) <= 0.1 &&
                Math.abs(pos.y - other.pos.y) <= 0.1 &&
                Math.abs(pos.z - other.pos.z) <= 0.1;
        }
        
        private boolean isClipped(Vec3 point, double margin) {
            return clipping != null && point.subtract(clipping.pos()).dot(clipping.normal()) < -margin;
        }
        
        private double getLevel(BlockPos blockPos) {
            return luminance <= 0 || isClipped(Vec3.atCenterOf(blockPos), MARGIN) ? 0 :
                strength * SpatialLookupEntry.lightAtPos(pos.x, pos.y, pos.z, blockPos, luminance);
        }
        
        /** It does not contain the blocks far behind the portal. */
        private AABB getBox() {
            AABB box = AABB.ofSize(pos, 2 * MAX_DISTANCE, 2 * MAX_DISTANCE, 2 * MAX_DISTANCE);
            if (clipping == null) {
                return box;
            }
            Vec3 normal = clipping.normal();
            Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
            if (normal.dot(direction.getUnitVec3()) < 0.9999) {
                return box;
            }
            double distance = pos.subtract(clipping.pos()).dot(normal);
            // positive if the box should become smaller
            double cutLength = MAX_DISTANCE - distance - 1;
            return cutLength <= 0 || cutLength >= 2 * MAX_DISTANCE ? box : box.contract(
                -direction.getStepX() * cutLength, -direction.getStepY() * cutLength,
                -direction.getStepZ() * cutLength
            );
        }
        
        private void gatherSections(LongSet output) {
            DynamicLightSource.gatherClosestChunks(pos.x, pos.y, pos.z, output::add);
        }
        
        @Override
        public int getDynamicLightId() {
            return id;
        }
        
        @Override
        public Stream<SpatialLookupEntry> splitIntoDynamicLightEntries(CellHasher cellHasher) {
            BlockPos blockPos = BlockPos.containing(pos);
            return Stream.of(new Entry(
                cellHasher.hashAt(blockPos.getX(), blockPos.getY(), blockPos.getZ()), this
            ));
        }
        
        @Override
        public Long2ObjectMap<ChunkRebuildStatus> getDynamicLightChunksToRebuild(boolean forced) {
            return Long2ObjectMaps.emptyMap();
        }
    }
    
    private record Entry(int cellKey, PlacedSource source) implements SpatialLookupEntry {
        @Override
        public double getDynamicLightLevel(BlockPos pos) {
            return source.getLevel(pos);
        }
    }
}
