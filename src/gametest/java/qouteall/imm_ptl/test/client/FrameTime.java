package qouteall.imm_ptl.test.client;

import org.jetbrains.annotations.Nullable;

/** Makes pictures comparable by rendering at a fixed time between two ticks. */
public class FrameTime {
    /** Null if the real time is used. */
    public static volatile @Nullable Float partialTick;
    
    /**
     * Minecraft makes the walls that face north and south brighter than the walls that face east and west.
     * Without it, a corridor looks the same in every direction.
     */
    public static volatile boolean isLightingFlat = false;
}
