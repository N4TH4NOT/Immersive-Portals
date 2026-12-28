package qouteall.dimlib;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.dimlib.ducks.IMappedRegistry;
import qouteall.dimlib.mixin.common.IEWorldGenSettings;

import java.util.HashSet;

public class DimensionImpl {
    
    public static final Logger LOGGER = LoggerFactory.getLogger(DimensionImpl.class);
    
    public static final HashSet<String> STABLE_NAMESPACES = new HashSet<>();
    public static boolean suppressExperimentalWarning = false;
    
    public static void directlyRegisterLevelStem(
        MinecraftServer server, Identifier dimensionId, LevelStem levelStem
    ) {
        RegistryAccess.Frozen registryAccess = server.registryAccess();
        
        MappedRegistry<LevelStem> levelStems = (MappedRegistry<LevelStem>)
            registryAccess.lookupOrThrow(Registries.LEVEL_STEM);
        
        if (!levelStems.containsKey(dimensionId)) {
            // the vanilla freezing mechanism is used for validating dangling object references
            // for this API, that thing won't happen
            boolean oldIsFrozen = ((IMappedRegistry) levelStems).dimlib_getIsFrozen();
            ((IMappedRegistry) levelStems).dimlib_setIsFrozen(false);
            
            try {
                levelStems.register(
                    ResourceKey.create(Registries.LEVEL_STEM, dimensionId),
                    levelStem,
                    RegistrationInfo.BUILT_IN // use built-in registration info for now
                );
            }
            finally {
                ((IMappedRegistry) levelStems).dimlib_setIsFrozen(oldIsFrozen);
            }
            
            saveDimensionConfigs(server);
        }
        else {
            LOGGER.error(
                "The dimension {} already exists",
                dimensionId,
                new Throwable()
            );
        }
    }
    
    /**
     * Vanilla no longer encodes the dimension registry when saving `level.dat`.
     * It saves {@link WorldGenSettings}, which has its own copy of the dimension configs.
     * That copy has to follow the registry, otherwise the changes will be lost on restart.
     */
    public static void saveDimensionConfigs(MinecraftServer server) {
        WorldGenSettings worldGenSettings = server.getWorldGenSettings();
        ((IEWorldGenSettings) (Object) worldGenSettings).dimlib_setDimensions(
            new WorldDimensions(getDimensionRegistry(server))
        );
        worldGenSettings.setDirty();
    }
    
    public static MappedRegistry<LevelStem> getDimensionRegistry(MinecraftServer server) {
        return ((MappedRegistry<LevelStem>)
            server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM)
        );
    }
}
