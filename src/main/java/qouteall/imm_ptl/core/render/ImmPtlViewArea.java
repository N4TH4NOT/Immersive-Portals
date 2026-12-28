package qouteall.imm_ptl.core.render;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlClientChunkMap;
import qouteall.imm_ptl.core.ducks.IERenderSection;
import qouteall.imm_ptl.core.miscellaneous.GcMonitor;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.q_misc_util.Helper;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.LongConsumer;

/**
 * Vanilla only keeps the sections around the camera. When the camera moves the section objects get reused.
 * With portals, the sections around the portal destinations also need to be kept,
 * and teleporting should not make the sections to be rebuilt.
 * So the sections are stored in columns that get removed only when they are not used for some time.
 */
@Environment(EnvType.CLIENT)
public class ImmPtlViewArea extends ViewArea {
    
    public static class Column {
        public long mark = 0;
        public final RenderSection[] sections;
        
        /**
         * It's only valid during one section discovery. {@link VisibleSectionDiscovery}
         */
        public @Nullable LevelChunk chunk = null;
        
        public Column(RenderSection[] sections) {
            this.sections = sections;
        }
    }
    
    /**
     * The sections around a camera position.
     */
    public static class Preset {
        public final int centerX;
        public final int centerZ;
        public final RenderSection[] data;
        public long lastActiveTime = 0;
        
        public Preset(int centerX, int centerZ, RenderSection[] data) {
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.data = data;
        }
    }
    
    private final SectionRenderDispatcher factory;
    private final SectionOcclusionGraph occlusionGraph;
    private final Long2ObjectOpenHashMap<Column> columnMap = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Preset> presets = new Long2ObjectOpenHashMap<>();
    
    // {@link SectionOcclusionGraph} reads them in another thread
    private volatile @Nullable Preset currentPreset = null;
    private volatile SectionPos cameraSectionPos;
    
    private final int radius;
    private final int sectionGridSizeXZ;
    private final int sectionGridSizeY;
    
    public final int minSectionY;
    public final int endSectionY;
    
    private boolean isAlive = true;
    
    public static void init() {
        ImmPtlClientChunkMap.clientChunkUnloadSignal.connect(chunk -> {
            ResourceKey<Level> dimension = chunk.getLevel().dimension();
            
            LevelRenderer worldRenderer = ClientWorldLoader.WORLD_RENDERER_MAP.get(dimension);
            
            if (worldRenderer != null) {
                if (worldRenderer.viewArea() instanceof ImmPtlViewArea immPtlViewArea) {
                    immPtlViewArea.onChunkUnload(chunk.getPos().x(), chunk.getPos().z());
                }
            }
        });
        
        IPGlobal.POST_CLIENT_TICK_EVENT.register(() -> {
            if (ClientWorldLoader.getIsInitialized()) {
                for (LevelRenderer worldRenderer : ClientWorldLoader.WORLD_RENDERER_MAP.values()) {
                    if (worldRenderer.viewArea() instanceof ImmPtlViewArea immPtlViewArea) {
                        immPtlViewArea.tick();
                    }
                }
            }
        });
    }
    
    public ImmPtlViewArea(
        SectionRenderDispatcher sectionBuilder,
        int minY, int maxY, int minSectionY, int maxSectionY,
        int renderDistance,
        SectionOcclusionGraph sectionOcclusionGraph
    ) {
        // all methods that read the vanilla section storage are overridden, so keep that small
        super(sectionBuilder, minY, maxY, minSectionY, maxSectionY, 0, sectionOcclusionGraph);
        
        this.factory = sectionBuilder;
        this.occlusionGraph = sectionOcclusionGraph;
        this.radius = renderDistance;
        this.sectionGridSizeXZ = renderDistance * 2 + 1;
        this.sectionGridSizeY = maxSectionY - minSectionY + 1;
        this.minSectionY = minSectionY;
        this.endSectionY = maxSectionY + 1;
        this.cameraSectionPos = SectionPos.of(0, minSectionY, 0);
    }
    
    @Override
    public void releaseAllBuffers() {
        for (Column column : columnMap.values()) {
            for (RenderSection section : column.sections) {
                section.reset();
            }
        }
        
        columnMap.clear();
        presets.clear();
        currentPreset = null;
        
        isAlive = false;
    }
    
    @Override
    public int size() {
        return sectionGridSizeXZ * sectionGridSizeXZ * sectionGridSizeY;
    }
    
    @Override
    public int minSectionY() {
        return minSectionY;
    }
    
    @Override
    public int maxSectionY() {
        return endSectionY - 1;
    }
    
    @Override
    public int sectionCount() {
        return sectionGridSizeY;
    }
    
    @Override
    public int getViewDistance() {
        return radius;
    }
    
    @Override
    public SectionPos getCameraSectionPos() {
        return cameraSectionPos;
    }
    
    /**
     * It has effect only during vanilla outer world rendering, not in portal rendering.
     * {@link SectionOcclusionGraph} reads the sections in another thread.
     */
    @Override
    public boolean repositionCamera(SectionPos newCameraSectionPos) {
        if (WorldRenderInfo.isRendering()) {
            return false;
        }
        
        Profiler.get().push("built_section_storage");
        
        int cameraChunkX = newCameraSectionPos.x();
        int cameraChunkZ = newCameraSectionPos.z();
        
        Preset oldPreset = currentPreset;
        Preset preset = presets.computeIfAbsent(
            ChunkPos.pack(cameraChunkX, cameraChunkZ),
            whatever -> createPresetByChunkPos(cameraChunkX, cameraChunkZ)
        );
        preset.lastActiveTime = System.nanoTime();
        
        boolean changed = preset != oldPreset || !newCameraSectionPos.equals(cameraSectionPos);
        
        currentPreset = preset;
        cameraSectionPos = newCameraSectionPos;
        
        if (changed) {
            occlusionGraph.invalidate();
        }
        
        Profiler.get().pop();
        
        return changed;
    }
    
    private Preset createPresetByChunkPos(int centerX, int centerZ) {
        RenderSection[] sections = new RenderSection[size()];
        
        foreachPresetCoveredChunkPoses(centerX, centerZ, chunkPos -> {
            Column column = provideColumn(chunkPos);
            for (RenderSection section : column.sections) {
                sections[section.index] = section;
            }
        });
        
        return new Preset(centerX, centerZ, sections);
    }
    
    private void foreachPresetCoveredChunkPoses(
        int centerChunkX, int centerChunkZ,
        LongConsumer func
    ) {
        for (int cx = centerChunkX - radius; cx <= centerChunkX + radius; cx++) {
            for (int cz = centerChunkZ - radius; cz <= centerChunkZ + radius; cz++) {
                func.accept(ChunkPos.pack(cx, cz));
            }
        }
    }
    
    /**
     * The index is only related to the section position. In the sections around any camera position it is unique.
     * {@link SectionOcclusionGraph} uses it to find the information of the section.
     * It's the same as in {@link net.minecraft.client.RotatingSectionStorage}
     */
    private int getSectionIndex(int cx, int cy, int cz) {
        int x = Math.floorMod(cx, sectionGridSizeXZ);
        int y = cy - minSectionY;
        int z = Math.floorMod(cz, sectionGridSizeXZ);
        return (z * sectionGridSizeY + y) * sectionGridSizeXZ + x;
    }
    
    public Column provideColumn(long chunkPos) {
        return columnMap.computeIfAbsent(chunkPos, this::createColumn);
    }
    
    private Column createColumn(long chunkPos) {
        RenderSection[] array = new RenderSection[sectionGridSizeY];
        
        int cx = ChunkPos.getX(chunkPos);
        int cz = ChunkPos.getZ(chunkPos);
        
        for (int offsetCY = 0; offsetCY < sectionGridSizeY; offsetCY++) {
            int cy = minSectionY + offsetCY;
            array[offsetCY] = factory.new RenderSection(
                getSectionIndex(cx, cy, cz),
                SectionPos.asLong(cx, cy, cz)
            );
        }
        
        return new Column(array);
    }
    
    private void tick() {
        if (!isAlive) {
            return;
        }
        
        ClientLevel worldClient = Minecraft.getInstance().level;
        if (worldClient != null) {
            if (GcMonitor.isMemoryNotEnough()) {
                if (worldClient.getGameTime() % 3 == 0) {
                    purge();
                }
            }
            else {
                if (worldClient.getGameTime() % 213 == 66) {
                    purge();
                }
            }
        }
    }
    
    private void purge() {
        Profiler.get().push("my_built_section_storage_purge");
        
        long dropTime = Helper.secondToNano(GcMonitor.isMemoryNotEnough() ? 3 : 20);
        
        long currentTime = System.nanoTime();
        
        presets.long2ObjectEntrySet().removeIf(entry -> {
            Preset preset = entry.getValue();
            
            boolean shouldDropPreset = shouldDropPreset(dropTime, currentTime, preset);
            
            if (!shouldDropPreset) {
                foreachPresetCoveredChunkPoses(
                    preset.centerX,
                    preset.centerZ,
                    columnChunkPos -> {
                        Column column = columnMap.get(columnChunkPos);
                        column.mark = currentTime;
                    }
                );
            }
            
            return shouldDropPreset;
        });
        
        long timeThreshold = Helper.secondToNano(5);
        
        ArrayDeque<RenderSection> toDelete = new ArrayDeque<>();
        
        columnMap.long2ObjectEntrySet().removeIf(entry -> {
            Column column = entry.getValue();
            
            boolean shouldRemove = currentTime - column.mark > timeThreshold;
            if (shouldRemove) {
                toDelete.addAll(Arrays.asList(column.sections));
            }
            
            return shouldRemove;
        });
        
        if (!toDelete.isEmpty()) {
            IPGlobal.PRE_GAME_RENDER_TASK_LIST.addTask(() -> {
                int num = 0;
                while (!toDelete.isEmpty() && num < 100) {
                    toDelete.poll().reset();
                    num++;
                }
                
                return toDelete.isEmpty();
            });
        }
        
        Profiler.get().pop();
    }
    
    private boolean shouldDropPreset(long dropTime, long currentTime, Preset preset) {
        if (preset == currentPreset) {
            return false;
        }
        return currentTime - preset.lastActiveTime > dropTime;
    }
    
    public int getManagedSectionNum() {
        return columnMap.size() * sectionGridSizeY;
    }
    
    public String getDebugString() {
        return String.format(
            "Built Section Storage Columns:%s",
            columnMap.size()
        );
    }
    
    public int getRadius() {
        return radius;
    }
    
    public boolean isRegionActive(int cxStart, int czStart, int cxEnd, int czEnd) {
        for (int cx = cxStart; cx <= cxEnd; cx++) {
            for (int cz = czStart; cz <= czEnd; cz++) {
                if (columnMap.containsKey(ChunkPos.pack(cx, cz))) {
                    return true;
                }
            }
        }
        
        return false;
    }
    
    public void onChunkUnload(int chunkX, int chunkZ) {
        Column column = columnMap.get(ChunkPos.pack(chunkX, chunkZ));
        if (column != null) {
            for (RenderSection section : column.sections) {
                ((IERenderSection) section).portal_fullyReset();
            }
        }
    }
    
    @Nullable
    @Override
    public RenderSection getRenderSectionAt(BlockPos pos) {
        return getRenderSection(SectionPos.asLong(pos));
    }
    
    // NOTE it may be accessed from another thread
    @Nullable
    @Override
    protected RenderSection getRenderSection(long sectionNode) {
        Preset preset = currentPreset;
        
        if (preset == null) {
            return null;
        }
        
        int cx = SectionPos.x(sectionNode);
        int cy = SectionPos.y(sectionNode);
        int cz = SectionPos.z(sectionNode);
        
        if (cy < minSectionY || cy >= endSectionY) {
            return null;
        }
        if (Math.abs(cx - preset.centerX) > radius || Math.abs(cz - preset.centerZ) > radius) {
            return null;
        }
        
        return preset.data[getSectionIndex(cx, cy, cz)];
    }
    
    /**
     * Get the section no matter whether it's near the camera. It does not create the section.
     * It can only be used in the render thread.
     */
    @Nullable
    public RenderSection rawGet(int cx, int cy, int cz) {
        if (cy < minSectionY || cy >= endSectionY) {
            return null;
        }
        
        Column column = columnMap.get(ChunkPos.pack(cx, cz));
        
        if (column == null) {
            return null;
        }
        
        return column.sections[cy - minSectionY];
    }
    
    @Nullable
    public RenderSection rawGet(long sectionNode) {
        return rawGet(SectionPos.x(sectionNode), SectionPos.y(sectionNode), SectionPos.z(sectionNode));
    }
}
