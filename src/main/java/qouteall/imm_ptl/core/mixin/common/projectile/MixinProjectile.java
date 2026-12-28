package qouteall.imm_ptl.core.mixin.common.projectile;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.ducks.IEProjectile;

@Mixin(Projectile.class)
public abstract class MixinProjectile extends Entity implements IEProjectile {
    @Unique
    private static final int IP_DURATION = 3;
    
    @Unique
    private @Nullable IgnoredSide ip_ignoredSide;
    
    public MixinProjectile(EntityType<?> type, Level level) {
        super(type, level);
    }
    
    @Override
    public void ip_ignoreHitsBehind(Vec3 planePos, Vec3 planeNormal) {
        ip_ignoredSide = new IgnoredSide(planePos, planeNormal, tickCount + IP_DURATION);
    }
    
    @Override
    public @Nullable IgnoredSide ip_getIgnoredSide() {
        if (ip_ignoredSide != null && tickCount > ip_ignoredSide.endTick()) {
            ip_ignoredSide = null;
        }
        return ip_ignoredSide;
    }
}
