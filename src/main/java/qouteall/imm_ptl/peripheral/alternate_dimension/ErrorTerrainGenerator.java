package qouteall.imm_ptl.peripheral.alternate_dimension;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import qouteall.q_misc_util.Helper;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public class ErrorTerrainGenerator extends DelegatedChunkGenerator<NoiseBasedChunkGenerator> {
    
    public static final MapCodec<ErrorTerrainGenerator> MAP_CODEC = RecordCodecBuilder.mapCodec(
        instance -> instance.group(
                RegistryOps.retrieveGetter(Registries.BIOME),
                RegistryOps.retrieveGetter(Registries.NOISE_SETTINGS)
            )
            .apply(instance, ErrorTerrainGenerator::create)
    );
    
    public static ErrorTerrainGenerator create(
        HolderGetter<Biome> biomeHolderGetter,
        HolderGetter<NoiseGeneratorSettings> noiseGeneratorSettingsHolderGetter
    ) {
        ChaosBiomeSource chaosBiomeSource = ChaosBiomeSource.createChaosBiomeSource(biomeHolderGetter);
        
        NoiseGeneratorSettings skylandSetting = noiseGeneratorSettingsHolderGetter
            .getOrThrow(NoiseGeneratorSettings.FLOATING_ISLANDS).value();
        
        NoiseBasedChunkGenerator islandChunkGenerator = new NoiseBasedChunkGenerator(
            chaosBiomeSource, Holder.direct(skylandSetting)
        );
        
        return new ErrorTerrainGenerator(
            chaosBiomeSource, islandChunkGenerator
        );
    }
    
    public static final int regionChunkNum = 4;
    public static final int averageY = 64;
    public static final int maxY = 128;
    
    private final LoadingCache<ChunkPos, RegionErrorTerrainGenerator> cache;
    
    
    public ErrorTerrainGenerator(
        BiomeSource biomeSource, NoiseBasedChunkGenerator delegate
    ) {
        super(biomeSource, delegate);
        
        cache = CacheBuilder.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .build(
                new CacheLoader<ChunkPos, RegionErrorTerrainGenerator>() {
                    public RegionErrorTerrainGenerator load(ChunkPos key) {
                        return new RegionErrorTerrainGenerator(
                            key.x(), key.z(),
                            System.nanoTime()
                            // use the system time as seed
                            // there is no need to keep the error terrain generation consistent
                        );
                    }
                });
    }
    
    @Override
    protected @NotNull MapCodec<? extends ChunkGenerator> codec() {
        return MAP_CODEC;
    }
    
    @Override
    public @NotNull CompletableFuture<ChunkAccess> buildTerrain(
        ChunkAccess chunkAccess, Blender blender, RandomState randomState, StructureManager structureManager,
        @Nullable WorldGenRegion worldGenRegion, Set<Holder<Biome>> possibleBiomes
    ) {
        return CustomShapeTerrain.buildTerrain(
            delegate, delegate.generatorSettings().value().noiseSettings(),
            (volume, samplerFields, surfaceAquifer) -> new ErrorTerrainShape(
                randomState, volume, samplerFields, surfaceAquifer,
                delegate.globalFluidPicker.get(), getRegionGenerator(chunkAccess.getPos())
            ),
            chunkAccess, blender, randomState, structureManager, worldGenRegion, possibleBiomes
        );
    }
    
    private RegionErrorTerrainGenerator getRegionGenerator(ChunkPos pos) {
        int regionX = Math.floorDiv(pos.x(), regionChunkNum);
        int regionZ = Math.floorDiv(pos.z(), regionChunkNum);
        return Helper.noError(() ->
            cache.get(new ChunkPos(regionX, regionZ))
        );
    }
    
    /**
     * It replaces the blocks from the noise with the blocks from {@link RegionErrorTerrainGenerator}.
     */
    private static class ErrorTerrainShape extends NoiseChunk {
        private final Aquifer surfaceAquifer;
        private final BlockState[] blocks;
        private final int[] columnTopIndices;
        private final int topIndex;
        
        private ErrorTerrainShape(
            RandomState randomState, DensityVolume volume, ContextMap samplerFields, Aquifer surfaceAquifer,
            Aquifer.FluidPicker fluidPicker, RegionErrorTerrainGenerator generator
        ) {
            super(randomState, volume, samplerFields, DensityFunctions.zero(), null, fluidPicker);
            this.surfaceAquifer = surfaceAquifer;
            this.blocks = new BlockState[volume.size()];
            this.columnTopIndices = new int[volume.sizeX() * volume.sizeZ()];
            
            int maxTopIndex = -1;
            for (int z = 0; z < volume.sizeZ(); z++) {
                for (int x = 0; x < volume.sizeX(); x++) {
                    int columnTopIndex = -1;
                    for (int y = 0; y < volume.sizeY(); y++) {
                        BlockState block = generator.getBlockComposition(
                            volume.blockX(x), volume.blockY(y), volume.blockZ(z)
                        );
                        blocks[volume.indexUnchecked(x, y, z)] = block;
                        if (!block.isAir()) {
                            columnTopIndex = y;
                        }
                    }
                    columnTopIndices[x + z * volume.sizeX()] = columnTopIndex;
                    maxTopIndex = Math.max(maxTopIndex, columnTopIndex);
                }
            }
            this.topIndex = maxTopIndex;
        }
        
        private int getColumnTopIndex(int x, int z) {
            DensityVolume volume = volume();
            return columnTopIndices[
                Math.clamp(x, 0, volume.sizeX() - 1)
                    + Math.clamp(z, 0, volume.sizeZ() - 1) * volume.sizeX()
                ];
        }
        
        @Override
        public Aquifer aquifer() {
            return surfaceAquifer;
        }
        
        @Override
        public NoiseColumn prepareColumn(int x, int z) {
            DensityVolume volume = volume();
            NoiseColumn column = new NoiseColumn(volume.minBlockY(), volume.sizeY());
            
            for (int y = 0; y <= getColumnTopIndex(x, z); y++) {
                BlockState block = blocks[volume.indexUnchecked(x, y, z)];
                if (block.isAir()) {
                    continue;
                }
                if (block.getFluidState().isEmpty()) {
                    column.setSolid(volume.blockY(y));
                }
                else {
                    column.setFluid(volume.blockY(y), block);
                }
            }
            
            column.surfaceGradientX = getColumnTopIndex(x + 1, z) - getColumnTopIndex(x - 1, z);
            column.surfaceGradientZ = getColumnTopIndex(x, z + 1) - getColumnTopIndex(x, z - 1);
            
            return column;
        }
        
        @Override
        public DensityVolume volumeWithBlocks() {
            DensityVolume volume = volume();
            return new DensityVolume(
                volume.sizeX(), Math.max(topIndex + 1, 1), volume.sizeZ(),
                volume.minBlockX(), volume.minBlockY(), volume.minBlockZ()
            );
        }
    }
}
