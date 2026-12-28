package qouteall.imm_ptl.peripheral.alternate_dimension;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.miscellaneous.IPVanillaCopy;

import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Vanilla generates the terrain shape, the surface and the carvers of a chunk in one pass
 * ({@link NoiseBasedChunkGenerator#buildTerrain}).
 * The alternate dimensions replace the terrain shape,
 * but keep the surface and the carvers of a vanilla generator.
 */
public class CustomShapeTerrain {
    
    @FunctionalInterface
    public interface ShapeFactory {
        /**
         * The returned object provides the solid blocks and the fluid blocks of the chunk.
         * Its {@link NoiseChunk#aquifer()} determines what fills the carved places.
         */
        NoiseChunk createShape(
            DensityVolume volume, ContextMap samplerFields, Aquifer surfaceAquifer
        );
    }
    
    /**
     * @param surfaceGenerator provides the surface, the carvers and the fluids in the carved places
     * @param shapeSettings    the vertical range of the terrain shape
     */
    @IPVanillaCopy
    public static CompletableFuture<ChunkAccess> buildTerrain(
        NoiseBasedChunkGenerator surfaceGenerator, NoiseSettings shapeSettings, ShapeFactory shapeFactory,
        ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
        @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes
    ) {
        NoiseSettings clampedShapeSettings =
            shapeSettings.clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        
        if (clampedShapeSettings.height() <= 0) {
            return CompletableFuture.completedFuture(chunk);
        }
        
        return CompletableFuture.supplyAsync(
            () -> {
                doBuildTerrain(
                    surfaceGenerator, clampedShapeSettings, shapeFactory,
                    chunk, blender, randomState, structureManager,
                    carverBiomeRegion, possibleBiomes
                );
                return chunk;
            },
            Util.backgroundExecutor().forName("buildTerrain")
        );
    }
    
    @IPVanillaCopy
    private static void doBuildTerrain(
        NoiseBasedChunkGenerator surfaceGenerator, NoiseSettings shapeSettings, ShapeFactory shapeFactory,
        ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
        @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes
    ) {
        NoiseGeneratorSettings surfaceSettings = surfaceGenerator.generatorSettings().value();
        
        DensityVolume volume = NoiseBasedChunkGenerator.chunkVolume(chunk, shapeSettings);
        ContextMap samplerFields = NoiseBasedChunkGenerator.chunkSamplerFields(
            chunk, blender, structureManager, volume
        );
        
        // the shape may use another random state,
        // so the surface needs its own samplers
        DensityBufferPool bufferPool = randomState.acquireDensityBufferPool();
        SamplerContext samplerContext = SamplerContext.builder()
            .setUserFields(samplerFields)
            .useBufferArena(bufferPool)
            .enableCaches()
            .build();
        
        try {
            DensitySamplerSet samplers = randomState.samplersWithContext(samplerContext);
            
            Aquifer.FluidPicker fluidPicker = surfaceGenerator.globalFluidPicker.get();
            Aquifer surfaceAquifer = surfaceSettings.aquifers()
                .map(config -> config.create(
                    samplers,
                    randomState.getOrCreateRandomFactory(Identifier.withDefaultNamespace("aquifer")),
                    volume, fluidPicker
                ))
                .orElseGet(() -> Aquifer.createDisabled(fluidPicker));
            
            NoiseBiomeResolver noiseBiomeResolver = surfaceGenerator.getBiomeSource().createResolver(
                surfaceSettings.noiseRouter().createClimateSampler(samplers)
            );
            CarvingMask carvingMask = surfaceGenerator.generateCarvingMask(
                chunk, blender, randomState, carverBiomeRegion, noiseBiomeResolver,
                chunk.getHeightAccessorForGeneration(), randomState.verticalAnchors()
            );
            
            try (NoiseChunk shape = shapeFactory.createShape(volume, samplerFields, surfaceAquifer)) {
                ChunkTerrainBuilder terrainBuilder = new ChunkTerrainBuilder(
                    randomState, samplers, shape.volumeWithBlocks(),
                    surfaceSettings.materialRule().value(), chunk, possibleBiomes
                );
                terrainBuilder.fillChunk(chunk, shape, carvingMask);
            }
        }
        finally {
            samplerContext.clearCaches();
            randomState.releaseDensityBufferPool(bufferPool);
        }
    }
}
