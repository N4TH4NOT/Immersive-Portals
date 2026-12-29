package qouteall.imm_ptl.core.chunk_loading;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;

public enum PerformanceLevel {
    good, medium, bad;
    
    public static PerformanceLevel getClientPerformanceLevel(
        int averageFPS,
        int averageFreeMemoryMB
    ) {
        if (averageFPS > 50 && averageFreeMemoryMB > 800) {
            return good;
        }
        else if (averageFPS > 30 && averageFreeMemoryMB > 300) {
            return medium;
        }
        else {
            return bad;
        }
    }
    
    
    public static PerformanceLevel getServerPerformanceLevel(MinecraftServer server) {
        ServerTickRateManager tickRateManager = server.tickRateManager();
        long averageTickTimeNanos = server.getAverageTickTimeNanos();
        
        long nanosecondsPerTick = tickRateManager.nanosecondsPerTick();
        
        if (averageTickTimeNanos < nanosecondsPerTick * 0.8) {
            return good;
        }
        else if (averageTickTimeNanos < nanosecondsPerTick) {
            return medium;
        }
        else {
            return bad;
        }
    }
    
    /** A portal that is visible through a near portal would be empty if its destination wasn't loaded at all. */
    public static int getIndirectVisiblePortalRangeChunks(
        PerformanceLevel clientLevel, PerformanceLevel serverLevel
    ) {
        if (serverLevel == bad) {
            return 0;
        }
        return clientLevel == good && serverLevel == good ? 2 : 1;
    }
    
    public static int getIndirectLoadingRadiusCap(
        PerformanceLevel level
    ) {
        if (level == good) {
            return 32;
        }
        else if (level == medium) {
            return 7;
        }
        else {
            return 2;
        }
    }
    
    /**
     * The terrain in front of the portal is always displayed up to the whole distance. If the distance of the
     * things in the portal was limited without regard to the distance of the portal then the portal would be empty.
     *
     * @param distanceToPortal the distance between the camera and the portal, in chunks
     */
    public static int getPortalRenderingDistance(
        PerformanceLevel level, int originalDistance, int distanceToPortal
    ) {
        int distanceBehindPortal = switch (level) {
            case good -> originalDistance;
            case medium -> Math.max(4, originalDistance / 2);
            case bad -> 4;
        };
        return Math.min(originalDistance, distanceToPortal + distanceBehindPortal);
    }
}
