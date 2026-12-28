package qouteall.imm_ptl.core.mixin.common.container_gui;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

@Mixin(ContainerOpenersCounter.class)
public abstract class MixinContainerOpenersCounter {
    @Shadow
    private boolean hasContainerOpen(Entity entity, BlockPos blockPos) {
        throw new RuntimeException();
    }
    
    // the container could be opened via portal. the player could be anywhere in any dimension
    // check all players
    @ModifyReturnValue(method = "getEntitiesWithContainerOpen", at = @At("RETURN"))
    private List<ContainerUser> modifyEntitiesWithContainerOpen(
        List<ContainerUser> original, Level level, BlockPos pos
    ) {
        List<ContainerUser> list = new ArrayList<>();
        
        for (ContainerUser containerUser : original) {
            if (!(containerUser instanceof Player)) {
                list.add(containerUser);
            }
        }
        
        MinecraftServer server = level.getServer();
        assert server != null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (hasContainerOpen(player, pos)) {
                list.add(player);
            }
        }
        
        return list;
    }
}
