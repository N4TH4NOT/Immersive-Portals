package qouteall.imm_ptl.core.render;

import java.util.function.Supplier;

/**
 * Makes the terrain buffers of the dimensions that the player is not in smaller.
 * With the vanilla size, every dimension would take about 400 MB of video memory, even if only few chunks are visible.
 * More buffers are allocated when they are full, so this does not limit the visible terrain.
 */
public class TerrainBufferSize {
    /** The mesh of one section must fit into a half of the staging buffer and into one heap. */
    private static final int REMOTE_STAGING_BUFFER_SIZE = 32 * 1024 * 1024;
    private static final int REMOTE_HEAP_SIZE = 16 * 1024 * 1024;
    
    private static boolean isCreatingForRemoteDimension = false;
    
    public static <T> T withRemoteDimension(boolean isRemoteDimension, Supplier<T> supplier) {
        boolean oldValue = isCreatingForRemoteDimension;
        isCreatingForRemoteDimension = isRemoteDimension;
        try {
            return supplier.get();
        }
        finally {
            isCreatingForRemoteDimension = oldValue;
        }
    }
    
    public static int getStagingBufferSize(int vanillaSize) {
        return isCreatingForRemoteDimension ? Math.min(vanillaSize, REMOTE_STAGING_BUFFER_SIZE) : vanillaSize;
    }
    
    public static int getHeapSize(int vanillaSize) {
        return isCreatingForRemoteDimension ? Math.min(vanillaSize, REMOTE_HEAP_SIZE) : vanillaSize;
    }
}
