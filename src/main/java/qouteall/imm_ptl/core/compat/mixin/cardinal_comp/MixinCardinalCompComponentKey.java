package qouteall.imm_ptl.core.compat.mixin.cardinal_comp;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;
import qouteall.imm_ptl.core.network.PacketRedirection;

@Pseudo
@Mixin(targets = "org.ladysnake.cca.api.v3.component.ComponentKey", remap = false)
public class MixinCardinalCompComponentKey {
    // redirect the entity and block entity component sync packet
    @WrapMethod(
        method = "syncWith(Lnet/minecraft/server/level/ServerPlayer;Lorg/ladysnake/cca/api/v3/component/ComponentProvider;Lorg/ladysnake/cca/api/v3/component/sync/ComponentPacketWriter;Lorg/ladysnake/cca/api/v3/component/sync/PlayerSyncPredicate;)V"
    )
    private void wrapSyncWith(
        ServerPlayer recipient, @Coerce Object provider,
        @Coerce Object writer, @Coerce Object predicate,
        Operation<Void> original
    ) {
        Level world = null;
        if (provider instanceof Entity entity) {
            world = entity.level();
        }
        else if (provider instanceof BlockEntity blockEntity) {
            world = blockEntity.getLevel();
        }
        
        if (world instanceof ServerLevel serverWorld) {
            PacketRedirection.withForceRedirect(
                serverWorld,
                () -> original.call(recipient, provider, writer, predicate)
            );
        }
        else {
            original.call(recipient, provider, writer, predicate);
        }
    }
}
