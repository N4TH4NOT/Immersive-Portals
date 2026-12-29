package qouteall.imm_ptl.core.compat.sodium_compatibility;

import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.minecraft.core.Direction;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/**
 * Sodium only uses 3 bits of the material in the vertices. The next bit tells that the brightness doesn't depend on
 * the direction. After that there are 3 bits with the direction. See {@link ViewShading}
 */
public class SodiumFaceDirection {
    public static final int NOT_SHADED = 1 << 3;
    private static final int OFFSET = 4;
    
    public static int encode(int materialBits, ChunkVertexEncoder.Vertex[] vertices) {
        if ((materialBits & NOT_SHADED) != 0) {
            return materialBits;
        }
        float ax = vertices[2].x - vertices[0].x;
        float ay = vertices[2].y - vertices[0].y;
        float az = vertices[2].z - vertices[0].z;
        float bx = vertices[3].x - vertices[1].x;
        float by = vertices[3].y - vertices[1].y;
        float bz = vertices[3].z - vertices[1].z;
        Direction direction = Direction.getApproximateNearest(
            ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx
        );
        return materialBits | ViewShading.encodeFace(null, direction) << OFFSET;
    }
}
