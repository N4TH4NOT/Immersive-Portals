package qouteall.imm_ptl.core.compat.mixin.presence_footsteps;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import eu.ha3.presencefootsteps.sound.FootstepsTargetSelector;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** The entities on the other side of portals also make footstep sounds. */
@Mixin(value = FootstepsTargetSelector.class, remap = false)
public class MixinPresenceFootstepsTargetSelector {
    private static final double IP_RANGE = 16;
    
    private static boolean ip_isEnabled(Entity cameraEntity) {
        return IPGlobal.enableCrossPortalSound && cameraEntity == Minecraft.getInstance().player;
    }
    
    @WrapOperation(
        method = "test",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;distanceToSqr(Lnet/minecraft/world/entity/Entity;)D"
        )
    )
    private double wrapDistance(Entity entity, Entity cameraEntity, Operation<Double> original) {
        if (!ip_isEnabled(cameraEntity)) {
            return original.call(entity, cameraEntity);
        }
        Vec3 apparentPos = CrossPortalSound.getApparentPosition(entity);
        return apparentPos == null ? Double.MAX_VALUE : cameraEntity.distanceToSqr(apparentPos);
    }
    
    @WrapOperation(
        method = "getTargets",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
        )
    )
    private List<Entity> wrapGetEntities(
        Level level, Entity cameraEntity, AABB box, Predicate<Entity> predicate, Operation<List<Entity>> original
    ) {
        List<Entity> entities = original.call(level, cameraEntity, box, predicate);
        if (!ip_isEnabled(cameraEntity)) {
            return entities;
        }
        Set<Entity> result = new LinkedHashSet<>(entities);
        result.addAll(CrossPortalSound.getEntitiesThroughPortals(IP_RANGE, predicate));
        return List.copyOf(result);
    }
    
    @WrapOperation(
        method = "getTargets",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;players()Ljava/util/List;")
    )
    private List<? extends Player> wrapPlayers(Level level, Operation<List<? extends Player>> original) {
        List<? extends Player> players = original.call(level);
        if (!IPGlobal.enableCrossPortalSound) {
            return players;
        }
        List<Player> result = new ArrayList<>(players);
        // the players of the same dimension are already there
        CrossPortalSound.getEntitiesThroughPortals(
            IP_RANGE, entity -> entity instanceof Player && entity.level() != level
        ).forEach(entity -> result.add((Player) entity));
        return result;
    }
}
