package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.api.example.ExampleGuiPortalRendering;
import qouteall.imm_ptl.core.platform_specific.IPConfigGUI;

import java.awt.image.BufferedImage;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/**
 * Tests the portal inside a screen, the config screen and the rendering modes.
 */
public class ClientFeatureTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("gui_portal", x -> {
                // the camera moves in a circle with radius 30 and rotates into all directions.
                // the center of the End contains end crystals
                int centerX = x + 500;
                helper.onServer(server -> {
                    ServerLevel level = server.getLevel(Level.END);
                    fill(level, new BlockPos(centerX - 35, 90, -35), new BlockPos(centerX + 35, 110, 35), Blocks.GLOWSTONE);
                    fill(level, new BlockPos(centerX - 34, 91, -34), new BlockPos(centerX + 34, 109, 34), Blocks.AIR);
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.playerCommand("portal debug gui_portal minecraft:the_end %s 100 0".formatted(centerX));
                context.waitForScreen(ExampleGuiPortalRendering.GuiPortalScreen.class);
                helper.waitForRendering();
                // the camera rotates, so new chunk sections become visible all the time
                context.waitTicks(100);
                for (int i = 0; i < 3; i++) {
                    BufferedImage image = helper.screenshot("gui_portal_" + i);
                    // the average color of the texture depends on the angle
                    checkHue(image, 0.3, 0.7, 35, 20, "the glowstone inside the screen");
                    checkHue(image, 0.7, 0.7, 35, 20, "the glowstone inside the screen");
                    context.waitTicks(20);
                }
                context.getInput().pressKey(options -> options.keyInventory);
                context.waitForScreen(null);
            });
            
            helper.scene("config_screen", x -> {
                context.setScreen(() -> IPConfigGUI.createClothConfigScreen(null));
                context.waitTicks(5);
                helper.screenshot("config_screen");
                context.clickScreenButton("text.cloth-config.save_and_done");
                context.waitTicks(5);
                context.setScreen(() -> null);
            });
            
            helper.scene("render_modes", x -> {
                helper.onServer(server -> {
                    ServerLevel overworld = server.overworld();
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(overworld, new BlockPos(x - 6, GROUND, -8), new BlockPos(x + 6, GROUND + 7, -8), Blocks.CONCRETE.blue());
                    fill(nether, new BlockPos(x - 6, 100, -8), new BlockPos(x + 6, 107, 4), Blocks.AIR);
                    fill(nether, new BlockPos(x - 6, 99, -8), new BlockPos(x + 6, 99, 4), Blocks.GLOWSTONE);
                    fill(nether, new BlockPos(x - 6, 100, -8), new BlockPos(x + 6, 107, -8), Blocks.CONCRETE.red());
                    spawnPortal(overworld, new Vec3(x + 0.5, GROUND + 1.5, -2), 3, 3, Level.NETHER, new Vec3(x + 0.5, 101.5, -2), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 3.5, 180, 0);
                helper.waitForRendering();
                checkMode(context, helper, "normal", 0);
                checkMode(context, helper, "compatibility", 0);
                checkMode(context, helper, "debug", 0);
                checkMode(context, helper, "none", 239);
                checkMode(context, helper, "normal", 0);
            });
        }
    }
    
    private static void checkMode(ClientGameTestContext context, SceneHelper helper, String mode, double hue) {
        context.runOnClient(client -> client.player.connection.sendCommand("imm_ptl_client_debug render_mode_" + mode));
        context.waitTicks(10);
        checkHue(helper.screenshot("render_mode_" + mode), 0.5, 0.45, hue, "the view in the rendering mode " + mode);
    }
}
