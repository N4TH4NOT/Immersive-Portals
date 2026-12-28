package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.particle.PortalParticles;

import java.util.List;

@Mixin(Particle.class)
public abstract class MixinParticle implements IEPortalParticle {
    @Mutable
    @Shadow
    @Final
    protected ClientLevel level;
    @Shadow
    protected double xo;
    @Shadow
    protected double yo;
    @Shadow
    protected double zo;
    @Shadow
    protected double x;
    @Shadow
    protected double y;
    @Shadow
    protected double z;
    @Shadow
    protected double xd;
    @Shadow
    protected double yd;
    @Shadow
    protected double zd;
    
    @Unique
    private List<Portal> ip_touchedPortals = List.of();
    
    @Shadow
    public abstract void setPos(double x, double y, double z);
    
    @WrapOperation(
        method = "move",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/phys/shapes/CollisionContext;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"
        )
    )
    private Vec3 wrapCollide(
        CollisionContext context, Vec3 movement, AABB box, Level level, List<VoxelShape> shapes,
        Operation<Vec3> original
    ) {
        Vec3 result = PortalParticles.collide((Particle) (Object) this, movement);
        return result == null ? original.call(context, movement, box, level, shapes) : result;
    }
    
    @Override
    public ClientLevel ip_getLevel() {
        return level;
    }
    
    @Override
    public void ip_setLevel(ClientLevel level) {
        this.level = level;
    }
    
    @Override
    public Vec3 ip_getPos() {
        return new Vec3(x, y, z);
    }
    
    @Override
    public Vec3 ip_getOldPos() {
        return new Vec3(xo, yo, zo);
    }
    
    @Override
    public Vec3 ip_getVelocity() {
        return new Vec3(xd, yd, zd);
    }
    
    @Override
    public void ip_setMovement(Vec3 oldPos, Vec3 pos, Vec3 velocity) {
        xo = oldPos.x;
        yo = oldPos.y;
        zo = oldPos.z;
        setPos(pos.x, pos.y, pos.z);
        xd = velocity.x;
        yd = velocity.y;
        zd = velocity.z;
    }
    
    @Override
    public List<Portal> ip_getTouchedPortals() {
        return ip_touchedPortals;
    }
    
    @Override
    public void ip_setTouchedPortals(List<Portal> portals) {
        ip_touchedPortals = portals;
    }
}
