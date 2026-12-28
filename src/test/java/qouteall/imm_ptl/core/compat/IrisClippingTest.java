package qouteall.imm_ptl.core.compat;

import org.joml.Matrix4f;
import org.joml.Vector4d;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisClipping;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class IrisClippingTest {
    /** The equation gives the distance to the plane divided by clipW. */
    @Test
    public void testFragCoordEquation() {
        int width = 1280;
        int height = 720;
        Matrix4f projection = new Matrix4f().setPerspective(1.2f, (float) width / height, 0.05f, 500);
        Vector4d equation = new Vector4d(0.6, 0, -0.8, -3);
        Vector4f result = IrisClipping.toFragCoord(equation, projection, width, height);
        
        Random random = new Random(1);
        for (int i = 0; i < 1000; i++) {
            float z = -0.1f - random.nextFloat() * 100;
            Vector4f pos = new Vector4f((random.nextFloat() - 0.5f) * z, (random.nextFloat() - 0.5f) * z, z, 1);
            Vector4f clipPos = projection.transform(new Vector4f(pos));
            double fragX = (clipPos.x / clipPos.w * 0.5 + 0.5) * width;
            double fragY = (clipPos.y / clipPos.w * 0.5 + 0.5) * height;
            double actual = result.x * fragX + result.y * fragY + result.z + result.w / clipPos.w;
            assertEquals(equation.dot(pos.x, pos.y, pos.z, 1) / clipPos.w, actual, 1e-3);
        }
    }
    
    @Test
    public void testShaderTransformation() {
        String result = IrisClipping.addClippingToFragmentShader("""
            #version 330 core
            out vec4 color;
            float domain(float x) { return x; }
            void main( void )
            {
                color = vec4(domain(1.0));
            }
            """);
        int uniform = result.indexOf("uniform vec4 " + IrisClipping.UNIFORM_NAME);
        int main = result.indexOf("void main( void )");
        int discard = result.indexOf("discard;");
        int original = result.indexOf("color = vec4");
        assertTrue(result.startsWith("#version 330 core\n"));
        assertTrue(0 < uniform && uniform < main && main < discard && discard < original);
    }
    
    @Test
    public void testShaderWithoutMain() {
        assertThrows(IllegalArgumentException.class, () -> IrisClipping.addClippingToFragmentShader("void f() {}"));
    }
}
