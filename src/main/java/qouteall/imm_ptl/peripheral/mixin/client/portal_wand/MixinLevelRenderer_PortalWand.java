package qouteall.imm_ptl.peripheral.mixin.client.portal_wand;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.peripheral.wand.PortalWandItem;

@Mixin(LevelRenderer.class)
public class MixinLevelRenderer_PortalWand {
    @Inject(
        method = "submitFeatures",
        at = @At("RETURN")
    )
    private void onSubmitFeatures(
        LevelRenderState levelRenderState, SubmitNodeCollector submitNodeCollector,
        boolean renderOutline, CallbackInfo ci
    ) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        
        ItemStack itemStack = player.getMainHandItem();
        
        if (itemStack.getItem() == PortalWandItem.instance) {
            Vec3 cameraPos = levelRenderState.cameraRenderState.pos;
            submitNodeCollector.submitCustomGeometry(
                new PoseStack(), RenderTypes.linesTranslucent(),
                (pose, vertexConsumer) -> PortalWandItem.clientRender(
                    player, itemStack, new PoseStack(), vertexConsumer,
                    cameraPos.x, cameraPos.y, cameraPos.z
                )
            );
        }
    }
}
