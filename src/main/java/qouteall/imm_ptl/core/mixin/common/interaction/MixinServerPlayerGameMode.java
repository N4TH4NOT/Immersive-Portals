package qouteall.imm_ptl.core.mixin.common.interaction;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationServer;

@Mixin(ServerPlayerGameMode.class)
public class MixinServerPlayerGameMode {
    @Shadow
    protected ServerLevel level;
    
    @Shadow
    @Final
    protected ServerPlayer player;
    
    @Shadow
    private boolean hasDelayedDestroy;
    @Shadow
    private boolean isDestroyingBlock;
    
    @Unique
    private ServerLevel ip_destroyPosLevel;
    
    // It can be different to the level of destroyPos,
    // because the player can start destroying another block before the delayed one is destroyed.
    @Unique
    private ServerLevel ip_delayedDestroyPosLevel;
    
    @Unique
    private ServerLevel ip_getActualWorld() {
        BlockManipulationServer.Context redirect =
            BlockManipulationServer.REDIRECT_CONTEXT.get();
        if (redirect != null) {
            return redirect.world();
        }
        return level;
    }
    
    // use the actual dimension
    @Redirect(
        method = {
            "incrementDestroyProgress",
            "handleBlockBreakAction",
            "destroyAndAck",
            "destroyBlock",
            "tick",
        },
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;level:Lnet/minecraft/server/level/ServerLevel;"
        )
    )
    private ServerLevel redirectGetLevel(
        ServerPlayerGameMode serverPlayerGameMode
    ) {
        return ip_getActualWorld();
    }
    
    // use the actual dimension
    @Redirect(
        method = {
            "incrementDestroyProgress",
            "handleBlockBreakAction"
        },
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;level()Lnet/minecraft/server/level/ServerLevel;"
        )
    )
    private ServerLevel redirectGetLevel(ServerPlayer instance) {
        return ip_getActualWorld();
    }
    
    // use the actual dimension
    @Redirect(
        method = "useItemOn",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/item/context/UseOnContext;"
        )
    )
    private UseOnContext redirectNewUseOnContext(
        Player player, InteractionHand interactionHand, BlockHitResult blockHitResult
    ) {
        return new UseOnContext(
            ip_getActualWorld(), player, interactionHand,
            player.getItemInHand(interactionHand), blockHitResult
        );
    }
    
    // disable distance check when doing cross-portal interaction
    @WrapOperation(
        method = "handleBlockBreakAction",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isWithinBlockInteractionRange(Lnet/minecraft/core/BlockPos;D)Z"
        )
    )
    private boolean wrapDistanceInHandleBlockBreakAction(
        ServerPlayer instance, BlockPos blockPos, double v, Operation<Boolean> original
    ) {
        BlockManipulationServer.Context redirect =
            BlockManipulationServer.REDIRECT_CONTEXT.get();
        if (redirect != null) {
            return true;
        }
        return original.call(instance, blockPos, v);
    }
    
    // record the world for the destroying pos
    @Inject(
        method = "handleBlockBreakAction",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;destroyPos:Lnet/minecraft/core/BlockPos;"
        )
    )
    private void onSetDestroyPos(
        BlockPos pos, ServerboundPlayerActionPacket.Action action,
        Direction face, int maxY, int sequence, CallbackInfo ci
    ) {
        ip_destroyPosLevel = ip_getActualWorld();
    }
    
    // record the world for the delayed destroy pos
    @Inject(
        method = "handleBlockBreakAction",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;delayedDestroyPos:Lnet/minecraft/core/BlockPos;"
        )
    )
    private void onSetDelayedDestroyPos(
        BlockPos pos, ServerboundPlayerActionPacket.Action action,
        Direction face, int maxY, int sequence, CallbackInfo ci
    ) {
        ip_delayedDestroyPosLevel = ip_getActualWorld();
    }
    
    // Use the recorded world of the block that is being destroyed.
    // The redirection also applies to the methods that are called by ticking.
    @WrapMethod(method = "tick")
    private void wrapTick(Operation<Void> original) {
        ServerLevel destroyingLevel = hasDelayedDestroy ? ip_delayedDestroyPosLevel :
            isDestroyingBlock ? ip_destroyPosLevel : null;
        
        if (destroyingLevel != null && destroyingLevel != level) {
            BlockManipulationServer.withRedirect(
                new BlockManipulationServer.Context(destroyingLevel, null), original::call
            );
        }
        else {
            original.call();
        }
        
        if (!hasDelayedDestroy) {
            ip_delayedDestroyPosLevel = null;
        }
        if (!isDestroyingBlock) {
            ip_destroyPosLevel = null;
        }
    }
}
