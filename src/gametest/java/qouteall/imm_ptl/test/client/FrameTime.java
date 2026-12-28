package qouteall.imm_ptl.test.client;

import org.jetbrains.annotations.Nullable;

/** Makes pictures comparable by rendering at a fixed time between two ticks. */
public class FrameTime {
    /** Null if the real time is used. */
    public static volatile @Nullable Float partialTick;
}
