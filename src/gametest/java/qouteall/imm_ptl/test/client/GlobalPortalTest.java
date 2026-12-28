package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.mc_utils.NbtCompatibility;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.portal.global_portals.VerticalConnectingPortal;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/**
 * Tests the portals that are not entities in the world and the saving of portals.
 */
public class GlobalPortalTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("wrapping_zone", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 8, GROUND, 4), new BlockPos(x + 8, GROUND + 8, 4), Blocks.CONCRETE.red());
                    // it's outside the zone
                    fill(level, new BlockPos(x - 8, GROUND, -20), new BlockPos(x + 8, GROUND + 8, -20), Blocks.CONCRETE.blue());
                });
                helper.movePlayer(x + 0.5, GROUND, -12, 180, 0);
                helper.waitForRendering();
                checkHue(helper.screenshot("global_no_wrapping"), 0.5, 0.45, 239, "the wall outside the zone");
                
                helper.playerCommand("portal global create_inward_wrapping %s -16 %s 15".formatted(x - 16, x + 15));
                context.waitTicks(3);
                expectGlobalPortalNum(helper, Level.OVERWORLD, 4);
                helper.waitForRendering();
                helper.walkThroughPortal("global_wrapping", 0);
                double z = context.computeOnClient(client -> client.player.getZ());
                if (z < 5 || z > 16) {
                    throw new AssertionError("The player was not wrapped: " + z);
                }
                
                // the first command only shows a warning
                helper.playerCommand("portal global clear_wrapping_border");
                helper.playerCommand("portal global clear_wrapping_border");
                expectBlock(helper, new BlockPos(x, GROUND - 1, -17), Blocks.AIR);
                expectBlock(helper, new BlockPos(x - 17, GROUND - 1, 0), Blocks.AIR);
                expectBlock(helper, new BlockPos(x, GROUND - 1, -16), Blocks.GRASS_BLOCK);
                
                helper.playerCommand("portal global view_wrapping_zones");
                helper.playerCommand("portal global remove_wrapping_zone");
                context.waitTicks(3);
                expectGlobalPortalNum(helper, Level.OVERWORLD, 0);
            });
            
            helper.scene("floor_and_ceiling", x -> {
                helper.onServer(server -> {
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(server.overworld(), new BlockPos(x - 3, -64, -3), new BlockPos(x + 3, GROUND - 1, 3), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 100, -8), new BlockPos(x + 8, 127, 8), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 99, -8), new BlockPos(x + 8, 99, 8), Blocks.CONCRETE.lime());
                });
                helper.playerCommand("portal global connect_floor minecraft:overworld minecraft:the_nether");
                helper.playerCommand("portal global connect_ceil minecraft:the_nether minecraft:overworld");
                helper.playerCommand("portal global view_global_portals");
                context.waitTicks(3);
                expectGlobalPortalNum(helper, Level.OVERWORLD, 1);
                expectGlobalPortalNum(helper, Level.NETHER, 1);
                
                // look down from the edge of the hole
                helper.movePlayer(x + 0.5, GROUND, 3.95, 180, 90);
                helper.waitForRendering();
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 90);
                for (int i = 0; i < 25; i++) {
                    checkHue(helper.screenshot("global_fall_" + i), 0.5, 0.45, 75, 25, "the floor in the Nether");
                }
                helper.expectPlayer(Level.NETHER, x + 0.5, 100, 0.1);
                
                // look up into the sky of the overworld, but not into the sun
                helper.command("time set day");
                helper.movePlayer(Level.NETHER, x + 0.5, 100, 0.5, 180, -90);
                helper.waitForRendering();
                checkHue(helper.screenshot("global_ceiling"), 0.5, 0.45, 215, "the sky of the overworld");
                helper.command("time set noon");
                
                helper.movePlayer(Level.OVERWORLD, x + 0.5, GROUND, 8.5, 180, 0);
                helper.playerCommand("portal global connection_floor_remove minecraft:overworld");
                helper.playerCommand("portal global connection_ceil_remove minecraft:the_nether");
                context.waitTicks(3);
                expectGlobalPortalNum(helper, Level.OVERWORLD, 0);
                expectGlobalPortalNum(helper, Level.NETHER, 0);
            });
            
            helper.scene("save", x -> {
                helper.makePortalToNetherRoom(x);
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    Portal globalPortal = spawnPortal(
                        level, new Vec3(x + 0.5, GROUND + 1.5, 20), 30, 40, Level.END, new Vec3(1, 200, 3),
                        p -> {
                            p.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(1, 2, 3).normalize(), 40));
                            p.setScaling(3);
                        }
                    );
                    GlobalPortalStorage.convertNormalPortalIntoGlobalPortal(globalPortal);
                    VerticalConnectingPortal.connectMutually(Level.OVERWORLD, Level.NETHER, true);
                    setBedrockReplacement(level, Blocks.OAK_LOG.defaultBlockState());
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                List<CompoundTag> oldPortals = getSavedPortals(helper, x);
                if (oldPortals.size() != 4) {
                    throw new AssertionError("Expected 4 portals but found " + oldPortals);
                }
                
                helper.reopen(path -> {});
                helper.waitForRendering();
                checkHue(helper.screenshot("global_reopened"), 0.5, 0.45, 239, "the wall in the Nether");
                List<CompoundTag> newPortals = getSavedPortals(helper, x);
                if (!oldPortals.equals(newPortals)) {
                    throw new AssertionError("The portals changed after opening the world again.\n%s\n%s".formatted(oldPortals, newPortals));
                }
                expectBedrockReplacement(helper, Blocks.OAK_LOG.defaultBlockState());
                expectGlobalPortalNum(helper, Level.OVERWORLD, 2);
                expectGlobalPortalNum(helper, Level.NETHER, 1);
            });
            
            helper.scene("old_file", x -> {
                helper.reopen(path -> {
                    // this file was saved by version 6.0.6 for Minecraft 1.21.1.
                    // it connects the bottom of the overworld to the Nether and replaces bedrock with obsidian
                    try (InputStream input = GlobalPortalTest.class.getResourceAsStream("/legacy_world/global_portal_1.21.1.dat")) {
                        Path dataPath = path.resolve("data");
                        Files.createDirectories(dataPath);
                        Files.copy(Objects.requireNonNull(input), dataPath.resolve("global_portal.dat"));
                        Files.deleteIfExists(path.resolve("dimensions/minecraft/overworld/data/immersive_portals/global_portal.dat"));
                    }
                    catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
                context.waitTicks(5);
                expectGlobalPortalNum(helper, Level.OVERWORLD, 1);
                expectBedrockReplacement(helper, Blocks.OBSIDIAN.defaultBlockState());
                helper.onServer(server -> {
                    Portal portal = VerticalConnectingPortal.getConnectingPortal(
                        server.overworld(), VerticalConnectingPortal.ConnectorType.floor
                    );
                    if (portal == null || portal.getDestDim() != Level.NETHER || portal.getOriginPos().y != -64 || portal.getDestPos().y != 128) {
                        throw new AssertionError("Wrong portal: " + portal);
                    }
                });
            });
        }
    }
    
    private static void expectGlobalPortalNum(SceneHelper helper, ResourceKey<Level> dimension, int num) {
        int numOnServer = helper.server.computeOnServer(
            server -> GlobalPortalStorage.getGlobalPortals(server.getLevel(dimension)).size()
        );
        int numOnClient = helper.context.computeOnClient(
            client -> GlobalPortalStorage.getGlobalPortals(ClientWorldLoader.getWorld(dimension)).size()
        );
        if (numOnServer != num || numOnClient != num) {
            throw new AssertionError("Expected %s global portals in %s but found %s on server and %s on client"
                .formatted(num, dimension.identifier(), numOnServer, numOnClient));
        }
    }
    
    private static void setBedrockReplacement(ServerLevel level, BlockState state) {
        GlobalPortalStorage storage = GlobalPortalStorage.get(level);
        storage.bedrockReplacement = state;
        storage.onDataChanged();
    }
    
    private static void expectBedrockReplacement(SceneHelper helper, BlockState state) {
        BlockState actual = helper.server.computeOnServer(
            server -> GlobalPortalStorage.get(server.overworld()).bedrockReplacement
        );
        if (actual != state) {
            throw new AssertionError("Expected bedrock replacement %s but found %s".formatted(state, actual));
        }
    }
    
    private static void expectBlock(SceneHelper helper, BlockPos pos, Block block) {
        helper.server.waitFor(server -> server.overworld().getBlockState(pos).is(block), 100);
    }
    
    /** The normal portals near the player and the global portals in all dimensions. */
    private static List<CompoundTag> getSavedPortals(SceneHelper helper, int x) {
        return helper.server.computeOnServer(server -> {
            List<Portal> portals = McHelper.findEntitiesRough(
                Portal.class, server.overworld(), new Vec3(x, GROUND, 0), 2, p -> true
            );
            for (ServerLevel level : server.getAllLevels()) {
                portals.addAll(GlobalPortalStorage.getGlobalPortals(level));
            }
            return portals.stream().map(NbtCompatibility::save).toList();
        });
    }
}
