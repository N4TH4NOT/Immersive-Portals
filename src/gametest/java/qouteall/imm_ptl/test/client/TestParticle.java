package qouteall.imm_ptl.test.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** The particles of Minecraft are random. */
public class TestParticle extends SingleQuadParticle {
    private final boolean isLying;
    private final Layer layer;
    
    private TestParticle(ClientLevel level, Vec3 pos, Vec3 velocity, Block block, boolean isLying) {
        super(
            level, pos.x, pos.y, pos.z,
            Minecraft.getInstance().getModelManager().getBlockStateModelSet()
                .getParticleMaterial(block.defaultBlockState()).sprite()
        );
        this.isLying = isLying;
        this.layer = Layer.bySprite(sprite);
        quadSize = 0.12F;
        lifetime = 60;
        setParticleSpeed(velocity.x, velocity.y, velocity.z);
    }
    
    public static TestParticle floating(ClientLevel level, Vec3 pos, boolean isLying) {
        TestParticle particle = new TestParticle(level, pos, Vec3.ZERO, Blocks.WOOL.red(), isLying);
        particle.lifetime = 1000;
        return particle;
    }
    
    public static TestParticle falling(ClientLevel level, Vec3 pos, Vec3 velocity) {
        TestParticle particle = new TestParticle(level, pos, velocity, Blocks.WOOL.magenta(), false);
        particle.gravity = 0.8F;
        return particle;
    }
    
    @Override
    protected Layer getLayer() {
        return layer;
    }
    
    /** Some are like footprints, which don't face the camera. */
    @Override
    public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
        if (isLying) {
            extractRotatedQuad(state, camera, new Quaternionf().rotationX((float) Math.toRadians(-90)), partialTick);
        }
        else {
            super.extract(state, camera, partialTick);
        }
    }
}
