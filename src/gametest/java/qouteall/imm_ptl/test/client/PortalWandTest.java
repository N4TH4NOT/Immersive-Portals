package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.peripheral.wand.ClientPortalWandPortalCreation;
import qouteall.imm_ptl.peripheral.wand.PortalWandItem;

import java.util.List;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.fill;

/**
 * Creates, moves and copies a portal with the portal wand.
 */
public class PortalWandTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.onServer(server -> {
                ServerLevel level = server.overworld();
                // the player looks at the blue wall, and the red wall is behind the player
                fill(level, new BlockPos(-20, GROUND, -12), new BlockPos(20, GROUND + 8, -12), Blocks.CONCRETE.blue());
                fill(level, new BlockPos(-20, GROUND, 14), new BlockPos(20, GROUND + 8, 14), Blocks.CONCRETE.red());
            });
            helper.movePlayer(0.5, GROUND, 4.5, 180, 0);
            helper.waitForRendering();
            
            testCreation(context, helper);
            testDragging(context, helper);
            testCopying(context, helper);
            testSettings(context, helper);
        }
    }
    
    private static void testCreation(ClientGameTestContext context, SceneHelper helper) {
        helper.command("item replace entity @p weapon.mainhand with immersive_portals:portal_wand");
        context.waitTicks(5);
        
        // undo the first point
        use(context, helper, new Vec3(2, GROUND, -3));
        expectPlacedPoint(context, true);
        context.getInput().pressKey(options -> options.keyAttack);
        context.waitTicks(5);
        expectPlacedPoint(context, false);
        
        use(context, helper, new Vec3(-6, GROUND, -3));
        use(context, helper, new Vec3(-4, GROUND, -3));
        helper.lookAt(new Vec3(-6, GROUND + 3, -3));
        context.waitTicks(20);
        helper.screenshot("wand_first_side");
        use(context, helper, new Vec3(-6, GROUND + 3, -3));
        use(context, helper, new Vec3(4, GROUND, -3));
        use(context, helper, new Vec3(6, GROUND, -3));
        helper.lookAt(new Vec3(4, GROUND + 3, -3));
        context.waitTicks(20);
        helper.screenshot("wand_second_side");
        use(context, helper, new Vec3(4, GROUND + 3, -3));
        context.waitTicks(5);
        
        // the portal connects two places in both directions, and it can be used from both sides
        expectPortals(helper, new Vec3(-5, GROUND + 1.5, -3), 2);
        expectPortals(helper, new Vec3(5, GROUND + 1.5, -3), 2);
        
        // the front of the portal connects to the front of the other side
        helper.movePlayer(-4.5, GROUND, 4.5, 180, 0);
        helper.lookAt(new Vec3(-5, GROUND + 1.5, -3));
        helper.waitForRendering();
        checkHue(helper.screenshot("wand_created"), 0.5, 0.45, 0, "the red wall through the portal");
    }
    
    private static void testDragging(ClientGameTestContext context, SceneHelper helper) {
        nextMode(context, helper, PortalWandItem.Mode.DRAG_PORTAL);
        helper.lookAt(new Vec3(-5, GROUND + 1.5, -3));
        context.waitTicks(20);
        helper.screenshot("wand_drag_select");
        context.getInput().holdKey(options -> options.keyUse);
        context.waitTicks(10);
        helper.lookAt(new Vec3(-3, GROUND + 2.5, -3));
        context.waitTicks(20);
        helper.screenshot("wand_drag");
        context.getInput().releaseKey(options -> options.keyUse);
        context.waitTicks(10);
        expectPortals(helper, new Vec3(-5, GROUND + 1.5, -3), 0);
        expectPortals(helper, new Vec3(-3, GROUND + 2.5, -3), 2);
        checkHue(helper.screenshot("wand_dragged"), 0.5, 0.45, 0, "the red wall through the moved portal");
        
        // the dragging can be cancelled by left-clicking
        context.getInput().holdKey(options -> options.keyUse);
        context.waitTicks(10);
        helper.lookAt(new Vec3(1, GROUND + 2.5, -3));
        context.waitTicks(20);
        context.getInput().pressKey(options -> options.keyAttack);
        context.waitTicks(10);
        context.getInput().releaseKey(options -> options.keyUse);
        context.waitTicks(10);
        expectPortals(helper, new Vec3(-3, GROUND + 2.5, -3), 2);
    }
    
    private static void testCopying(ClientGameTestContext context, SceneHelper helper) {
        nextMode(context, helper, PortalWandItem.Mode.COPY_PORTAL);
        helper.lookAt(new Vec3(-3, GROUND + 2.5, -3));
        context.waitTicks(20);
        helper.screenshot("wand_copy_select");
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(5);
        helper.lookAt(new Vec3(0.5, GROUND, -3));
        context.waitTicks(20);
        helper.screenshot("wand_copy_place");
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(20);
        helper.screenshot("wand_copied");
        List<Vec3> origins = getPortalOrigins(helper, new Vec3(0.5, GROUND + 1.5, -3), 0.6);
        if (origins.isEmpty()) {
            throw new AssertionError("The portal was not copied");
        }
        expectPortals(helper, new Vec3(-3, GROUND + 2.5, -3), 2);
    }
    
    private static void testSettings(ClientGameTestContext context, SceneHelper helper) {
        context.getInput().holdKey(options -> options.keyShift);
        context.waitTicks(3);
        context.getInput().pressKey(options -> options.keyAttack);
        context.waitTicks(3);
        context.getInput().releaseKey(options -> options.keyShift);
        context.waitTicks(3);
        helper.screenshot("wand_settings");
    }
    
    private static void use(ClientGameTestContext context, SceneHelper helper, Vec3 target) {
        helper.lookAt(target);
        // the cursor is updated in every tick
        context.waitTicks(3);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(5);
    }
    
    /** The mode is changed by using the wand while sneaking. */
    private static void nextMode(ClientGameTestContext context, SceneHelper helper, PortalWandItem.Mode expected) {
        context.getInput().holdKey(options -> options.keyShift);
        context.waitTicks(3);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(3);
        context.getInput().releaseKey(options -> options.keyShift);
        context.waitTicks(5);
        PortalWandItem.Mode mode = context.computeOnClient(
            client -> client.player.getMainHandItem().get(PortalWandItem.COMPONENT_TYPE)
        );
        if (mode != expected) {
            throw new AssertionError("Expected the mode %s but found %s".formatted(expected, mode));
        }
    }
    
    private static void expectPlacedPoint(ClientGameTestContext context, boolean expected) {
        boolean isPlaced = context.computeOnClient(client -> ClientPortalWandPortalCreation.protoPortal.firstSide != null);
        if (isPlaced != expected) {
            throw new AssertionError("Expected the first point to be placed: %s".formatted(expected));
        }
    }
    
    private static void expectPortals(SceneHelper helper, Vec3 origin, int number) {
        List<Vec3> origins = getPortalOrigins(helper, origin, 0.1);
        if (origins.size() != number) {
            throw new AssertionError("Expected %s portals at %s but found %s. All: %s"
                .formatted(number, origin, origins, getPortalOrigins(helper, origin, 100)));
        }
    }
    
    private static List<Vec3> getPortalOrigins(SceneHelper helper, Vec3 pos, double distance) {
        return helper.server.computeOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            Level level = player.level();
            return level.getEntitiesOfClass(Portal.class, new AABB(BlockPos.containing(pos)).inflate(distance + 10)).stream()
                .filter(portal -> portal.getOriginPos().distanceTo(pos) < distance)
                .filter(portal -> Math.abs(portal.getWidth() - 2) < 0.01 && Math.abs(portal.getHeight() - 3) < 0.01)
                .map(Portal::getOriginPos)
                .toList();
        });
    }
}
