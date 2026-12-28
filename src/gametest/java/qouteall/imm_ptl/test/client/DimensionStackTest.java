package qouteall.imm_ptl.test.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.TabButton;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.portal.global_portals.VerticalConnectingPortal;
import qouteall.imm_ptl.core.portal.global_portals.VerticalConnectingPortal.ConnectorType;
import qouteall.imm_ptl.peripheral.alternate_dimension.AlternateDimensions;
import qouteall.imm_ptl.peripheral.dim_stack.DimEntryWidget;
import qouteall.imm_ptl.peripheral.dim_stack.DimListWidget;
import qouteall.imm_ptl.peripheral.dim_stack.DimStackManagement;
import qouteall.imm_ptl.peripheral.dim_stack.DimStackScreen;
import qouteall.imm_ptl.peripheral.dim_stack.SelectDimensionScreen;
import qouteall.q_misc_util.Helper;

import java.util.List;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.client.SceneHelper.isOnlySkyVisible;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.takeScreenshot;

/**
 * Tests the screens of the dimension stack, the worlds with a dimension stack and the alternate dimensions.
 */
public class DimensionStackTest implements FabricClientGameTest {
    private static final ResourceKey<Level> SKYLAND = AlternateDimensions.BRIGHT_SKYLAND;
    private static final ResourceKey<Level> TEST_VOID = Helper.dimIdToKey("immersive_portals_test:void");
    
    @Override
    public void runTest(ClientGameTestContext context) {
        // it's saved in the config file, so it may come from a previous run that crashed
        context.runOnClient(client -> DimStackManagement.setDimStackPreset(null));
        try {
            makeDefaultDimensionStack(context);
            // the default dimension stack is applied to new worlds
            try (SceneHelper helper = new SceneHelper(context)) {
                testDimensionStack(context, helper);
                testAlternateDimensions(context, helper);
                removeDimensionStack(context, helper);
            }
        }
        finally {
            context.runOnClient(client -> DimStackManagement.setDimStackPreset(null));
        }
    }
    
    private static void makeDefaultDimensionStack(ClientGameTestContext context) {
        context.runOnClient(client -> CreateWorldScreen.openFresh(client, () -> client.gui.setScreen(new TitleScreen())));
        context.waitForScreen(CreateWorldScreen.class);
        clickTab(context, "createWorld.tab.more.title");
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_create_world");
        
        context.clickScreenButton("imm_ptl.altius_screen_button");
        context.waitForScreen(DimStackScreen.class);
        context.clickScreenButton("imm_ptl.altius_toggle_false");
        clickDimension(context, Level.NETHER);
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_enabled");
        
        // the skyland is already above the overworld, so it conflicts when it's also below the Nether
        context.clickScreenButton("imm_ptl.dim_stack_add");
        context.waitForScreen(SelectDimensionScreen.class);
        clickDimension(context, SKYLAND);
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_select_dimension");
        context.clickScreenButton("imm_ptl.confirm_select_dimension");
        context.waitForScreen(DimStackScreen.class);
        context.clickScreenButton("imm_ptl.set_as_dim_stack_default");
        context.waitForScreen(AlertScreen.class);
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_conflict");
        context.clickScreenButton("gui.back");
        context.waitForScreen(DimStackScreen.class);
        if (context.computeOnClient(client -> DimStackManagement.getDimStackPreset()) != null) {
            throw new AssertionError("The conflicting dimension stack became the default");
        }
        
        // remove the upper one
        clickDimension(context, SKYLAND);
        context.clickScreenButton("imm_ptl.dim_stack_remove");
        clickDimension(context, SKYLAND);
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_no_conflict");
        
        context.clickScreenButton("imm_ptl.dim_stack_edit");
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_edit");
        context.clickScreenButton("imm_ptl.finish");
        context.waitForScreen(DimStackScreen.class);
        
        context.clickScreenButton("imm_ptl.set_as_dim_stack_default");
        context.waitForScreen(AlertScreen.class);
        context.clickScreenButton("gui.back");
        context.waitForScreen(DimStackScreen.class);
        context.clickScreenButton("imm_ptl.finish");
        context.waitForScreen(CreateWorldScreen.class);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(TitleScreen.class);
    }
    
    private static void clickTab(ClientGameTestContext context, String translationKey) {
        Vec3 pos = context.computeOnClient(client -> {
            TabNavigationBar tabBar = (TabNavigationBar) client.gui.screen().children().stream()
                .filter(widget -> widget instanceof TabNavigationBar).findFirst().orElseThrow();
            TabButton tab = (TabButton) tabBar.children().stream()
                .filter(widget -> widget instanceof TabButton button && button.getMessage().equals(Component.translatable(translationKey)))
                .findFirst().orElseThrow();
            double guiScale = client.getWindow().getGuiScale();
            return new Vec3((tab.getX() + tab.getWidth() / 2.0) * guiScale, (tab.getY() + tab.getHeight() / 2.0) * guiScale, 0);
        });
        context.getInput().setCursorPos(pos.x, pos.y);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    }
    
    /** Clicks on a dimension in the list of the current screen. */
    private static void clickDimension(ClientGameTestContext context, ResourceKey<Level> dimension) {
        for (int i = 0; i < 100; i++) {
            Vec3 pos = context.computeOnClient(client -> findDimension(client, dimension));
            if (pos != null) {
                context.getInput().setCursorPos(pos.x, pos.y);
                context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                return;
            }
            Vec3 center = context.computeOnClient(client -> new Vec3(
                client.getWindow().getScreenWidth() / 2.0, client.getWindow().getScreenHeight() / 2.0, 0
            ));
            context.getInput().setCursorPos(center.x, center.y);
            // scroll to the end of the list and then to the start
            context.getInput().scroll(i < 50 ? -1 : 1);
            context.waitTick();
        }
        throw new AssertionError("Cannot find " + dimension.identifier());
    }
    
    /** It returns null when the entry is outside the visible area of the list. */
    private static @Nullable Vec3 findDimension(Minecraft client, ResourceKey<Level> dimension) {
        DimListWidget list = (DimListWidget) client.gui.screen().children().stream()
            .filter(widget -> widget instanceof DimListWidget).findFirst().orElseThrow();
        DimEntryWidget entry = list.children().stream()
            .filter(widget -> widget.dimension == dimension).findFirst().orElseThrow();
        double x = entry.getContentXMiddle();
        double y = entry.getContentYMiddle();
        if (y < list.getY() || y > list.getBottom()) {
            return null;
        }
        double guiScale = client.getWindow().getGuiScale();
        return new Vec3(x * guiScale, y * guiScale, 0);
    }
    
    private static void testDimensionStack(ClientGameTestContext context, SceneHelper helper) {
        expectConnection(helper, Level.OVERWORLD, ConnectorType.floor, Level.NETHER);
        expectConnection(helper, Level.NETHER, ConnectorType.ceil, Level.OVERWORLD);
        expectConnection(helper, Level.NETHER, ConnectorType.floor, SKYLAND);
        expectConnection(helper, SKYLAND, ConnectorType.ceil, Level.NETHER);
        helper.onServer(server -> {
            for (BlockPos pos : BlockPos.betweenClosed(-32, -64, -32, 32, -63, 32)) {
                if (server.overworld().getBlockState(pos).is(Blocks.BEDROCK)) {
                    throw new AssertionError("The bedrock was not replaced at " + pos);
                }
            }
        });
        
        // fall from the overworld through the Nether into the skyland
        helper.onServer(server -> {
            fill(server.overworld(), new BlockPos(-3, -64, -3), new BlockPos(3, GROUND - 1, 3), Blocks.AIR);
            fill(server.getLevel(Level.NETHER), new BlockPos(-3, 0, -3), new BlockPos(3, 127, 3), Blocks.AIR);
            fill(server.getLevel(SKYLAND), new BlockPos(-3, 60, -3), new BlockPos(3, 255, 3), Blocks.AIR);
            fill(server.getLevel(SKYLAND), new BlockPos(-3, 59, -3), new BlockPos(3, 59, 3), Blocks.CONCRETE.magenta());
        });
        helper.movePlayer(0.5, GROUND, 3.95, 180, 90);
        helper.waitForRendering();
        helper.screenshot("dim_stack_fall_0");
        helper.movePlayer(0.5, GROUND, 0.5, 180, 90);
        for (int i = 1; i <= 8; i++) {
            context.waitTicks(20);
            helper.screenshot("dim_stack_fall_" + i);
        }
        helper.waitForRendering();
        checkHue(helper.screenshot("dim_stack_landed"), 0.5, 0.45, 305, "the floor in the skyland");
        helper.expectPlayer(SKYLAND, 0.5, 60, 0.1);
    }
    
    private static void testAlternateDimensions(ClientGameTestContext context, SceneHelper helper) {
        helper.playerCommand("dims add_dimension \"%s\" chaos".formatted(AlternateDimensions.CHAOS.identifier()));
        helper.playerCommand("dims add_dimension \"%s\" bright_void".formatted(TEST_VOID.identifier()));
        helper.playerCommand("dims list");
        List<ResourceKey<Level>> dimensions = List.of(SKYLAND, AlternateDimensions.CHAOS, TEST_VOID);
        helper.movePlayer(Level.OVERWORLD, 100.5, GROUND, 6.5, 180, 0);
        helper.onServer(server -> {
            for (int i = 0; i < dimensions.size(); i++) {
                spawnPortal(
                    server.overworld(), new Vec3(96.5 + i * 4, GROUND + 2, 0), 3.8, 4,
                    dimensions.get(i), new Vec3(96.5 + i * 4, 90, 0), p -> {}
                );
            }
        });
        helper.waitForRendering();
        helper.screenshot("alternate_dimensions");
        
        // The random terrain of the chaos dimension can be dark. The vignette would then stay for some time.
        context.runOnClient(client -> client.options.vignette().set(false));
        for (ResourceKey<Level> dimension : dimensions) {
            helper.movePlayer(dimension, 0.5, 120, 40.5, 180, 40);
            context.runOnClient(client -> client.player.getAbilities().flying = true);
            helper.waitForRendering();
            boolean isOnlySkyVisible = isOnlySkyVisible(
                helper.screenshot("alternate_dimension_" + dimension.identifier().getPath())
            );
            // the terrain of the chaos dimension is different every time
            if (dimension != AlternateDimensions.CHAOS && isOnlySkyVisible != (dimension == TEST_VOID)) {
                throw new AssertionError("Wrong terrain in " + dimension.identifier());
            }
        }
        context.runOnClient(client -> client.options.vignette().set(true));
        
        helper.movePlayer(Level.OVERWORLD, 100.5, GROUND, 6.5, 180, 0);
        helper.waitForRendering();
        helper.playerCommand("dims remove_dimension " + TEST_VOID.identifier());
        context.waitTicks(20);
        helper.screenshot("alternate_dimension_removed");
        boolean existsOnClient = context.computeOnClient(
            client -> ClientWorldLoader.getClientWorlds().stream().anyMatch(level -> level.dimension() == TEST_VOID)
        );
        boolean existsOnServer = helper.server.computeOnServer(server -> server.getLevel(TEST_VOID) != null);
        if (existsOnClient || existsOnServer) {
            throw new AssertionError("The dimension was not removed. On client: %s on server: %s"
                .formatted(existsOnClient, existsOnServer));
        }
    }
    
    /** Uses the screen that is opened by the command. */
    private static void removeDimensionStack(ClientGameTestContext context, SceneHelper helper) {
        helper.playerCommand("portal dimension_stack");
        context.waitForScreen(DimStackScreen.class);
        context.waitTicks(2);
        takeScreenshot(context, "dim_stack_command");
        context.clickScreenButton("imm_ptl.altius_toggle_true");
        context.clickScreenButton("imm_ptl.finish");
        context.waitForScreen(null);
        context.waitTicks(5);
        helper.onServer(server -> {
            for (ServerLevel level : server.getAllLevels()) {
                List<Portal> portals = GlobalPortalStorage.getGlobalPortals(level);
                if (!portals.isEmpty()) {
                    throw new AssertionError("The dimension stack was not removed: " + portals);
                }
            }
        });
    }
    
    private static void expectConnection(
        SceneHelper helper, ResourceKey<Level> from, ConnectorType type, ResourceKey<Level> to
    ) {
        helper.onServer(server -> {
            Portal portal = VerticalConnectingPortal.getConnectingPortal(server.getLevel(from), type);
            if (portal == null || portal.getDestDim() != to) {
                throw new AssertionError("Wrong connection of %s %s: %s".formatted(from.identifier(), type, portal));
            }
        });
    }
}
