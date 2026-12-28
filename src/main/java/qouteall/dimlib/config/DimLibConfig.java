package qouteall.dimlib.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.dimlib.DimLibEntry;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The standalone DimLib stores this with MidnightLib.
 * The embedded version reads and writes the same file in the same format without that dependency.
 */
public class DimLibConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(DimLibConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String SUPPRESS_EXPERIMENTAL_WARNING = "suppressExperimentalWarning";
    
    public static boolean suppressExperimentalWarning = false;
    
    private static Path getPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(DimLibEntry.MODID + ".json");
    }
    
    public static void load() {
        Path path = getPath();
        
        if (!Files.exists(path)) {
            write();
            return;
        }
        
        try {
            JsonObject json = GSON.fromJson(Files.readString(path), JsonObject.class);
            if (json != null && json.has(SUPPRESS_EXPERIMENTAL_WARNING)) {
                suppressExperimentalWarning = json.get(SUPPRESS_EXPERIMENTAL_WARNING).getAsBoolean();
            }
        }
        catch (Exception e) {
            LOGGER.error("Cannot read {}", path, e);
        }
    }
    
    public static void write() {
        Path path = getPath();
        
        JsonObject json = new JsonObject();
        json.addProperty(SUPPRESS_EXPERIMENTAL_WARNING, suppressExperimentalWarning);
        
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(json));
        }
        catch (Exception e) {
            LOGGER.error("Cannot write {}", path, e);
        }
    }
}
