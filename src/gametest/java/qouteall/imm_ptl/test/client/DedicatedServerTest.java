package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.peripheral.alternate_dimension.AlternateDimensions;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.fill;

/**
 * Uses portals on a dedicated server, where the server does not share anything with the client.
 */
public class DedicatedServerTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context, true, false)) {
            int x = 0;
            helper.makePortalToNetherRoom(x);
            helper.onServer(server -> fill(
                server.overworld(), new BlockPos(x - 6, GROUND, -12), new BlockPos(x + 6, GROUND + 8, -12), Blocks.CONCRETE.red()
            ));
            helper.movePlayer(x + 0.5, GROUND, -1.0, 180, 0);
            helper.waitForRendering();
            helper.walkThroughPortal("dedicated_server", 239);
            helper.expectPlayer(Level.NETHER, x + 0.5, 100, 1);
            
            // the other dimensions are loaded again after joining again
            helper.movePlayer(Level.OVERWORLD, x + 0.5, GROUND, -1.0, 180, 0);
            helper.reconnect();
            helper.waitForRendering();
            checkHue(helper.screenshot("dedicated_server_joined_again"), 0.5, 0.45, 239, "the wall behind the portal");
            helper.expectPlayer(Level.OVERWORLD, x + 0.5, GROUND, 1);
            
            // the client knows the dimension that's added while it's connected
            helper.playerCommand("dims add_dimension \"%s\" bright_void".formatted(AlternateDimensions.BRIGHT_VOID.identifier()));
            helper.onServer(server -> fill(
                server.getLevel(AlternateDimensions.BRIGHT_VOID), new BlockPos(-3, 99, -3), new BlockPos(3, 99, 3), Blocks.CONCRETE.orange()
            ));
            helper.movePlayer(AlternateDimensions.BRIGHT_VOID, 0.5, 100, 0.5, 180, 80);
            helper.waitForRendering();
            checkHue(helper.screenshot("dedicated_server_new_dimension"), 0.5, 0.45, 26, "the platform in the new dimension");
            helper.movePlayer(Level.OVERWORLD, x + 0.5, GROUND, -1.0, 180, 0);
            helper.waitForRendering();
            helper.playerCommand("dims remove_dimension " + AlternateDimensions.BRIGHT_VOID.identifier());
            context.waitTicks(20);
            if (context.computeOnClient(client -> ClientWorldLoader.getClientWorlds().stream()
                .anyMatch(level -> level.dimension() == AlternateDimensions.BRIGHT_VOID)
            )) {
                throw new AssertionError("The dimension was not removed on the client");
            }
            checkHue(helper.screenshot("dedicated_server_removed_dimension"), 0.5, 0.45, 239, "the wall behind the portal");
        }
    }
}
