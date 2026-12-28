package qouteall.imm_ptl.test.client;

import org.jetbrains.annotations.Nullable;

import java.util.function.IntConsumer;

/** Makes pictures comparable by rendering at a fixed time between two ticks. */
public class FrameTime {
    /** Null if the real time is used. */
    public static volatile @Nullable Float partialTick;
    
    /**
     * If it's not 0 then this number of frames is rendered between two ticks, no matter how fast the computer is.
     * They are distributed evenly.
     */
    public static volatile int framesPerTick = 0;
    /** The part of the time between two frames that is added to the time of every frame. */
    public static volatile float frameOffset = 0;
    /** Called after rendering each of these frames. */
    public static volatile @Nullable IntConsumer frameListener;
    
    /**
     * If it's not negative then the rotation of item entities is not random. It depends on how many were created.
     * So an item looks different after being replaced by another entity.
     */
    public static volatile int createdItems = -1;
    
    public static float getItemRotation(float randomValue) {
        return createdItems < 0 ? randomValue : createdItems++ * 0.3F % 1;
    }
    
    private static int frameInTick = 0;
    private static int pendingTicks = 0;
    
    public static int limitTicks(int ticks) {
        int number = framesPerTick;
        if (number == 0) {
            pendingTicks = 0;
            return ticks;
        }
        pendingTicks = Math.min(pendingTicks + ticks, 1);
        if (frameInTick < number || pendingTicks == 0) {
            return 0;
        }
        pendingTicks = 0;
        frameInTick = 0;
        return 1;
    }
    
    public static void onBeginFrame() {
        int number = framesPerTick;
        if (number != 0) {
            partialTick = (Math.min(frameInTick, number - 1) + frameOffset) / number;
        }
    }
    
    public static void onEndFrame() {
        IntConsumer listener = frameListener;
        if (framesPerTick != 0 && frameInTick < framesPerTick) {
            if (listener != null) {
                listener.accept(frameInTick);
            }
            frameInTick++;
        }
    }
    
    /**
     * Minecraft makes the walls that face north and south brighter than the walls that face east and west.
     * Without it, a corridor looks the same in every direction.
     */
    public static volatile boolean isLightingFlat = false;
}
