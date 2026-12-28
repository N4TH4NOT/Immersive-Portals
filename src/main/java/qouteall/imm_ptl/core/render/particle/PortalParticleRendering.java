package qouteall.imm_ptl.core.render.particle;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4d;
import org.joml.Vector4f;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.FeatureClipping;
import qouteall.imm_ptl.core.render.FrontClipping;
import qouteall.q_misc_util.my_util.DQuaternion;
import qouteall.q_misc_util.my_util.Plane;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the particles that touch a portal.
 * One part is in front of the portal, the other part is on the other side of it.
 */
@Environment(EnvType.CLIENT)
public class PortalParticleRendering {
    // the vertices of the outer view are already built when the inner view is extracted
    private static final List<ClippedState> pool = new ArrayList<>();
    
    public static void extract(
        Iterable<SingleQuadParticle> particles, ClientLevel level, Camera camera, float partialTick,
        ParticlesRenderState output
    ) {
        pool.forEach(ClippedState::reset);
        
        for (SingleQuadParticle particle : particles) {
            IEPortalParticle ie = (IEPortalParticle) particle;
            List<Portal> portals = ie.ip_getTouchedPortals();
            if (portals.isEmpty()) {
                continue;
            }
            if (ie.ip_getLevel() == level) {
                particle.extract(getState(portals, false, camera), camera, partialTick);
            }
            for (Portal portal : portals) {
                if (portal.getDestDim() == level.dimension()) {
                    ClippedState state = getState(List.of(portal), true, camera);
                    particle.extract(state, state.originCamera, partialTick);
                }
            }
        }
        
        for (ClippedState state : pool) {
            if (!state.isEmpty()) {
                output.add(state);
            }
        }
    }
    
    private static ClippedState getState(List<Portal> portals, boolean isOtherSide, Camera camera) {
        for (ClippedState state : pool) {
            if (state.portals != null && state.isOtherSide == isOtherSide && state.portals.equals(portals)) {
                return state;
            }
        }
        ClippedState state = pool.stream().filter(s -> s.portals == null).findFirst().orElse(null);
        if (state == null) {
            state = new ClippedState();
            pool.add(state);
        }
        state.begin(portals, isOtherSide, camera);
        return state;
    }
    
    private static class ClippedState extends QuadParticleRenderState {
        private @Nullable List<Portal> portals;
        private boolean isOtherSide;
        private final List<Vector4f> clippingPlanes = new ArrayList<>();
        
        /** The camera seen from the side of the portal where the particle is */
        private final Camera originCamera = new Camera();
        private final Quaternionf rotation = new Quaternionf();
        private float scale;
        
        private void begin(List<Portal> portals, boolean isOtherSide, Camera camera) {
            this.portals = List.copyOf(portals);
            this.isOtherSide = isOtherSide;
            clippingPlanes.clear();
            for (Portal portal : portals) {
                if (portals.stream().anyMatch(other -> other.getNormal().dot(portal.getNormal()) < -0.99 &&
                    Math.abs(other.getDistanceToPlane(portal.getOriginPos())) < 1.0E-6
                )) {
                    // it's exactly between the two faces of a portal. each half is in front of one of them
                    continue;
                }
                Plane plane = isOtherSide ? portal.getInnerClipping() :
                    portal.getPortalShape().getOuterClipping(portal.getThisSideState());
                if (plane != null) {
                    Vector4d equation = FrontClipping.getClipEquation(plane, camera.position(), 0);
                    clippingPlanes.add(new Vector4f(equation));
                }
            }
            
            if (isOtherSide) {
                Portal portal = portals.getFirst();
                DQuaternion portalRotation = portal.getRotation();
                rotation.identity();
                if (portalRotation != null) {
                    rotation.set(portalRotation.toMcQuaternion());
                }
                scale = (float) portal.getScale();
                
                Vec3 cameraPos = portal.inverseTransformPoint(camera.position());
                originCamera.setPosition(cameraPos);
                Quaternionf inverse = rotation.conjugate(new Quaternionf());
                originCamera.rotation().set(inverse.mul(camera.rotation()));
                originCamera.rotation().transform(originCamera.forwards.set(0, 0, -1));
                originCamera.rotation().transform(originCamera.up.set(0, 1, 0));
                originCamera.rotation().transform(originCamera.left.set(-1, 0, 0));
            }
        }
        
        private void reset() {
            portals = null;
            clear();
        }
        
        @Override
        public void add(
            SingleQuadParticle.Layer layer, float x, float y, float z,
            float xRot, float yRot, float zRot, float wRot, float size,
            float u0, float u1, float v0, float v1, int color, int lightCoords
        ) {
            if (isOtherSide) {
                Vector3f pos = rotation.transform(new Vector3f(x, y, z)).mul(scale);
                Quaternionf quadRotation = new Quaternionf(rotation).mul(new Quaternionf(xRot, yRot, zRot, wRot));
                super.add(
                    layer, pos.x, pos.y, pos.z,
                    quadRotation.x, quadRotation.y, quadRotation.z, quadRotation.w, size * scale,
                    u0, u1, v0, v1, color, lightCoords
                );
            }
            else {
                super.add(layer, x, y, z, xRot, yRot, zRot, wRot, size, u0, u1, v0, v1, color, lightCoords);
            }
        }
        
        @Override
        public void buildLayer(SingleQuadParticle.Layer layer, VertexConsumer bufferBuilder) {
            FeatureClipping.ClippingVertexConsumer consumer = null;
            for (Vector4f plane : clippingPlanes) {
                consumer = new FeatureClipping.ClippingVertexConsumer(
                    consumer == null ? bufferBuilder : consumer, PrimitiveTopology.QUADS, plane
                );
            }
            super.buildLayer(layer, consumer == null ? bufferBuilder : consumer);
            if (consumer != null) {
                consumer.finish();
            }
        }
    }
}
