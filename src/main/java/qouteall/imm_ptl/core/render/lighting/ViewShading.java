package qouteall.imm_ptl.core.render.lighting;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

import java.nio.ByteBuffer;

/**
 * The brightness of a face depends on its direction. For example, walls that face to the north are brighter than
 * walls that face to the east. If a portal rotates the view, then a wall that continues on the other side
 * would suddenly have another brightness.
 * <p>
 * So the faces that are seen through a portal are shaded with the direction that they seem to have. After going
 * through the portal, the world keeps the shading that it had in the view of the portal.
 * Then it slowly returns to the normal shading.
 * <p>
 * The meshes of the sections contain the normal shading, because they can be visible in several views.
 * The shader multiplies it with a factor for every direction. The meshes also contain the direction of each face.
 */
@Environment(EnvType.CLIENT)
public class ViewShading {
    private static final Direction[] DIRECTIONS = Direction.values();
    
    /** It takes 20 seconds. The walls are at most 0.2 brighter or darker, so it's not recognizable. */
    private static final float WEIGHT_PER_TICK = 1 / 400F;
    private static final float RADIANS_PER_TICK = (float) Math.PI / 800;
    
    private static final float TOLERANCE = 0.001F;
    
    /**
     * The faces around the player are shaded like a mix of faces with other directions.
     * It contains the weights of these directions, for every direction. Null means the normal shading.
     */
    private static float @Nullable [][] playerShading = null;
    
    /** Converts the directions around the player to the ones that are used for shading entities. */
    private static final Quaternionf playerRotation = new Quaternionf();
    
    public static void init() {
        IPGlobal.POST_CLIENT_TICK_EVENT.register(ViewShading::tick);
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(ViewShading::reset);
    }
    
    public static void reset() {
        playerShading = null;
        playerRotation.identity();
        updateEntityLighting();
    }
    
    private static float[] getWeights(float @Nullable [][] shading, double x, double y, double z) {
        float[] result = new float[DIRECTIONS.length];
        addWeights(result, shading, x > 0 ? Direction.EAST : Direction.WEST, (float) (x * x));
        addWeights(result, shading, y > 0 ? Direction.UP : Direction.DOWN, (float) (y * y));
        addWeights(result, shading, z > 0 ? Direction.SOUTH : Direction.NORTH, (float) (z * z));
        return result;
    }
    
    private static void addWeights(float[] result, float @Nullable [][] shading, Direction direction, float weight) {
        if (shading == null) {
            result[direction.ordinal()] += weight;
            return;
        }
        for (int i = 0; i < result.length; i++) {
            result[i] += shading[direction.ordinal()][i] * weight;
        }
    }
    
    public static void onPlayerTeleported(Portal portal) {
        float[][] newShading = new float[DIRECTIONS.length][];
        for (Direction direction : DIRECTIONS) {
            Vec3 oldDirection = portal.inverseTransformLocalVecNonScale(direction.getUnitVec3());
            newShading[direction.ordinal()] =
                getWeights(playerShading, oldDirection.x, oldDirection.y, oldDirection.z);
        }
        playerShading = isNormal(newShading) ? null : newShading;
        if (portal.getRotation() != null) {
            playerRotation.mul(portal.getRotation().toMcQuaternion().conjugate()).normalize();
        }
        updateEntityLighting();
    }
    
    private static boolean isNormal(float[][] shading) {
        for (int i = 0; i < shading.length; i++) {
            if (shading[i][i] < 1 - TOLERANCE) {
                return false;
            }
        }
        return true;
    }
    
    private static void updateEntityLighting() {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) {
            client.gameRenderer.lighting().updateLevel(client.level.dimensionType().cardinalLightType());
        }
    }
    
    private static void tick() {
        if (playerShading != null) {
            for (int i = 0; i < playerShading.length; i++) {
                for (int j = 0; j < playerShading.length; j++) {
                    float difference = (i == j ? 1 : 0) - playerShading[i][j];
                    playerShading[i][j] += Math.clamp(difference, -WEIGHT_PER_TICK, WEIGHT_PER_TICK);
                }
            }
            if (isNormal(playerShading)) {
                playerShading = null;
            }
        }
        float angle = 2 * (float) Math.acos(Math.min(1, Math.abs(playerRotation.w)));
        if (angle > 0) {
            if (angle <= RADIANS_PER_TICK) {
                playerRotation.identity();
            }
            else {
                playerRotation.slerp(new Quaternionf(), RADIANS_PER_TICK / angle).normalize();
            }
            updateEntityLighting();
        }
    }
    
    /** @return null if the current view should not be changed */
    private static @Nullable Matrix4f getViewTransformation() {
        Matrix4f result = WorldRenderInfo.getAdditionalTransformation();
        // a mirror shows the same shading
        return result == null || result.determinant3x3() <= 0 ? null : result;
    }
    
    /**
     * @param lighting the shading that the faces already have
     * @return the factors by the ordinal of the direction, or null if nothing should be changed in the current view
     */
    private static float @Nullable [] getFactors(CardinalLighting lighting) {
        if (!IPGlobal.enableLightThroughPortals || playerShading == null && !WorldRenderInfo.isRendering()) {
            return null;
        }
        Matrix4f transformation = getViewTransformation();
        if (transformation == null) {
            return null;
        }
        float[] result = new float[DIRECTIONS.length];
        boolean isChanged = false;
        Vector3f vec = new Vector3f();
        for (Direction direction : DIRECTIONS) {
            transformation.transformDirection(vec.set(direction.getUnitVec3f())).normalize();
            float[] weights = getWeights(playerShading, vec.x, vec.y, vec.z);
            float brightness = 0;
            for (Direction other : DIRECTIONS) {
                brightness += weights[other.ordinal()] * lighting.byFace(other);
            }
            float factor = brightness / lighting.byFace(direction);
            isChanged |= Math.abs(factor - 1) > TOLERANCE;
            result[direction.ordinal()] = factor;
        }
        return isChanged ? result : null;
    }
    
    private static CardinalLighting getRenderedCardinalLighting() {
        Minecraft client = Minecraft.getInstance();
        return client.level == null ? CardinalLighting.DEFAULT : client.level.dimensionType().cardinalLightType().get();
    }
    
    /** For the blocks that are not in the meshes of the sections, such as falling blocks. */
    public static CardinalLighting getCardinalLighting(CardinalLighting original) {
        if (!Minecraft.getInstance().isSameThread()) {
            return original;
        }
        float[] factors = getFactors(original);
        return factors == null ? original : new CardinalLighting(
            original.down() * factors[0], original.up() * factors[1], original.north() * factors[2],
            original.south() * factors[3], original.west() * factors[4], original.east() * factors[5]
        );
    }
    
    /** @return the factor for a face whose vertices contain the normal shading */
    static float getFactor(float @Nullable [] factors, Direction direction) {
        return factors == null ? 1 : factors[direction.ordinal()];
    }
    
    static float @Nullable [] getFactorsForRenderedLevel() {
        return getFactors(getRenderedCardinalLighting());
    }
    
    /** Entities use two directional lights. */
    public static Vector3fc transformEntityLight(Vector3fc direction) {
        if (!IPGlobal.enableLightThroughPortals) {
            return direction;
        }
        Matrix4f transformation = getViewTransformation();
        if (transformation == null) {
            return direction;
        }
        Vector3f result = playerRotation.transformInverse(new Vector3f(direction));
        return transformation.invert().transformDirection(result).normalize();
    }
    
    // the following is for the shaders
    
    private static final String MARKER = "IMM_PTL_VIEW_SHADING";
    
    private static final String FUNCTION = """
        
        #ifndef IMM_PTL_VIEW_SHADING
        #define IMM_PTL_VIEW_SHADING
        // The face is 0 if the brightness doesn't depend on the direction, otherwise it's the ordinal of the direction plus 1.
        float ip_getShadingFactor(uint face) {
            if (face == 0u || face > 6u) {
                return 1.0;
            }
            return face <= 4u ? ip_ShadingFactors0[face - 1u] : ip_ShadingFactors1[face - 5u];
        }
        #endif
        """;
    
    /** {@link #writeUniform} */
    private static final String FIELDS = "\n    vec4 ip_ShadingFactors0;\n    vec4 ip_ShadingFactors1;\n";
    
    private static final int UNIFORM_SIZE = 32;
    
    /** @return where the fields begin if they are added to a uniform block. They are aligned to 16 bytes. */
    private static int getUniformStart(int originalSize) {
        return Mth.roundToward(originalSize, 16);
    }
    
    public static int getSizeWithUniform(int originalSize) {
        return getUniformStart(originalSize) + UNIFORM_SIZE;
    }
    
    /** Resource packs and other mods can replace shaders. Then the shading stays as it is. */
    public static String modifyShader(Identifier location, String source) {
        return switch (location.toString()) {
            case "minecraft:shaders/include/terrainglobals.glsl" ->
                addToUniformBlock(source, "ivec2 TextureSize;", "ivec2 TextureSize;" + FIELDS);
            case "sodium:shaders/include/globals.glsl" ->
                addToUniformBlock(source, "bool u_UseRGSS;", "bool u_UseRGSS;" + FIELDS);
            case "minecraft:shaders/core/terrain.vsh" -> insertAfter(
                source, "float brightness = brightnessUint / 255.0;", "brightness *= ip_getShadingFactor(packedData1.x >> 24u);"
            );
            case "sodium:shaders/blocks/block_layer_opaque.vsh" -> insertAfter(
                source, "    _vert_init();", "_vert_color.rgb *= ip_getShadingFactor(_material_params >> 4u);"
            );
            default -> source;
        };
    }
    
    private static String addToUniformBlock(String source, String lastField, String replacement) {
        int fieldIndex = source.indexOf(lastField);
        int end = source.indexOf("};", fieldIndex);
        if (fieldIndex < 0 || end < 0 || !source.substring(fieldIndex + lastField.length(), end).isBlank()) {
            return source;
        }
        return source.substring(0, fieldIndex) + replacement + "};\n" + FUNCTION + source.substring(end + 2);
    }
    
    private static String insertAfter(String source, String line, String newLine) {
        return source.replace(line, line + "\n#ifdef " + MARKER + "\n    " + newLine + "\n#endif\n");
    }
    
    /** @param originalSize the size of the uniform block without the fields for the shading */
    public static void writeWithUniform(ByteBuffer buffer, int originalSize, Operation<Void> original) {
        int start = buffer.position() + getUniformStart(originalSize);
        original.call(buffer);
        // the limit of the buffer can be at the end of the original fields
        ByteBuffer output = buffer.duplicate().order(buffer.order()).clear();
        float[] factors = getFactorsForRenderedLevel();
        for (int i = 0; i < UNIFORM_SIZE / 4; i++) {
            output.putFloat(start + i * 4, factors == null || i >= factors.length ? 1 : factors[i]);
        }
    }
    
    /** @return the value for the shader */
    public static int encodeFace(@Nullable Direction shadeDirectionOverride, Direction direction) {
        return shadeDirectionOverride != null ? 0 : direction.ordinal() + 1;
    }
}
