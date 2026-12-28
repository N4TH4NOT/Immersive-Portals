package qouteall.imm_ptl.core.compat.iris_compatibility;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector4d;
import org.joml.Vector4f;
import qouteall.imm_ptl.core.render.FrontClipping;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shader packs assume that the projection is a normal perspective projection,
 * so {@link FrontClipping#applyInnerClipping} cannot be used with them.
 * Instead, the fragments that are on the clipped side are discarded.
 */
@Environment(EnvType.CLIENT)
public class IrisClipping {
    public static final String UNIFORM_NAME = "iportal_ClippingEquation";
    
    private static final Pattern MAIN_FUNCTION =
        Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)\\s*\\{");
    
    public static String addClippingToFragmentShader(String source) {
        Matcher matcher = MAIN_FUNCTION.matcher(source);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Cannot find the main function in the fragment shader");
        }
        
        return source.substring(0, matcher.start())
            + "uniform vec4 " + UNIFORM_NAME + ";\n"
            + matcher.group()
            + "\nif (dot(" + UNIFORM_NAME + ", vec4(gl_FragCoord.xy, 1.0, gl_FragCoord.w)) < 0.0) discard;\n"
            + source.substring(matcher.end());
    }
    
    /**
     * @return The clipping equation of the current view, as a linear function of
     * (gl_FragCoord.x, gl_FragCoord.y, 1, gl_FragCoord.w).
     * It does not use gl_FragCoord.z because it's not accurate in distance.
     */
    public static Vector4f getClippingEquationUniform() {
        Vector4d equation = FrontClipping.getInnerClipEquation(
            Minecraft.getInstance().gameRenderer.mainCamera.position()
        );
        
        if (equation == null) {
            return new Vector4f(0, 0, 1, 0);
        }
        
        // a plane equation is transformed by the inverse transpose
        new Matrix4d(CapturedRenderingState.INSTANCE.getGbufferModelView())
            .invert().transpose().transform(equation);
        
        var mainRenderTarget = Minecraft.getInstance().gameRenderer.mainRenderTarget;
        return toFragCoord(
            equation, CapturedRenderingState.INSTANCE.getGbufferProjection(),
            mainRenderTarget.width, mainRenderTarget.height
        );
    }
    
    /**
     * @param equation The equation in the coordinate that the projection takes.
     */
    public static Vector4f toFragCoord(Vector4d equation, Matrix4fc projection, int width, int height) {
        // (clipX, clipY, clipW) = m * viewPos + t
        Matrix3d m = new Matrix3d(
            projection.m00(), projection.m01(), projection.m03(),
            projection.m10(), projection.m11(), projection.m13(),
            projection.m20(), projection.m21(), projection.m23()
        );
        Vector3d t = new Vector3d(projection.m30(), projection.m31(), projection.m33());
        
        // normal * viewPos + d = coefficient * (clipX, clipY, clipW) + constant
        Vector3d coefficient = m.invert().transpose()
            .transform(new Vector3d(equation.x, equation.y, equation.z));
        double constant = equation.w - coefficient.dot(t);
        
        // Divide it by clipW, which is positive.
        // clipX / clipW = gl_FragCoord.x / width * 2 - 1, gl_FragCoord.w = 1 / clipW
        return new Vector4f(
            (float) (coefficient.x * 2 / width),
            (float) (coefficient.y * 2 / height),
            (float) (coefficient.z - coefficient.x - coefficient.y),
            (float) constant
        );
    }
}
