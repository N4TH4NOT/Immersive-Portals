package qouteall.imm_ptl.core.mixin.common.portal_generation;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalStructurePlacement;

import java.util.Optional;

@Mixin(StructureTemplate.class)
public class MixinStructureTemplate {
    @Shadow
    private Vec3i size;
    
    @WrapOperation(
        method = "placeEntities",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate;createEntityIgnoreException(Lnet/minecraft/util/ProblemReporter;Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/nbt/CompoundTag;)Ljava/util/Optional;"
        )
    )
    private Optional<Entity> wrapCreateEntity(
        ProblemReporter reporter, ServerLevelAccessor level, CompoundTag tag, Operation<Optional<Entity>> original,
        @Local StructureTemplate.StructureEntityInfo entityInfo,
        @Local(argsOnly = true) Mirror mirror, @Local(argsOnly = true) Rotation rotation
    ) {
        Optional<Entity> result = original.call(reporter, level, tag);
        if (result.orElse(null) instanceof Portal portal) {
            PortalStructurePlacement.onPlaced(
                portal, entityInfo.nbt, entityInfo.pos, Vec3.atLowerCornerOf(size),
                level.getLevel().dimension(), mirror, rotation
            );
        }
        return result;
    }
}
