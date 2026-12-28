package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.entity.EntityTypeTest;
import qouteall.imm_ptl.core.portal.BreakableMirror;
import qouteall.imm_ptl.core.portal.EndPortalEntity;
import qouteall.imm_ptl.core.portal.LoadingIndicatorEntity;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.custom_portal_gen.CustomPortalGeneration;
import qouteall.imm_ptl.core.portal.nether_portal.BreakablePortalEntity;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.TestPortals.fill;

/** Creates portals in the ways that are available to players and data packs. */
public class PortalGenerationTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("nether_portal", x -> {
                buildFrame(helper, new BlockPos(x, GROUND - 1, -4), 2, 3, Blocks.OBSIDIAN);
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 22);
                helper.command("item replace entity @p weapon.mainhand with minecraft:flint_and_steel");
                helper.waitForRendering();
                context.getInput().pressKey(options -> options.keyUse);
                helper.server.waitFor(server -> !getEntities(server, Level.OVERWORLD, LoadingIndicatorEntity.class).isEmpty());
                context.waitTicks(3);
                helper.screenshot("nether_portal_loading");
                waitForPortals(helper, Level.OVERWORLD, 2);
                waitForPortals(helper, Level.NETHER, 2);
                helper.command("item replace entity @p weapon.mainhand with minecraft:air");
                helper.waitForRendering();
                helper.screenshot("nether_portal");
                
                // go through the portal
                context.getInput().lookAt(180, 0);
                context.getInput().holdKeyFor(options -> options.keyUp, 24);
                context.waitTicks(5);
                helper.screenshot("nether_portal_other_side");
                context.runOnClient(client -> {
                    if (client.player.level().dimension() != Level.NETHER) {
                        throw new AssertionError("The player is not in the Nether");
                    }
                });
                
                // the portals disappear on both sides when the frame is broken
                helper.onServer(server -> server.overworld().destroyBlock(new BlockPos(x - 1, GROUND + 1, -4), false));
                waitForPortals(helper, Level.OVERWORLD, 0);
                waitForPortals(helper, Level.NETHER, 0);
                context.waitTicks(5);
                helper.screenshot("nether_portal_broken");
            });
            
            helper.scene("mirror", x -> {
                helper.command("gamemode creative @a");
                helper.onServer(server ->
                    fill(server.overworld(), new BlockPos(x - 1, GROUND, -4), new BlockPos(x + 1, GROUND + 2, -4), Blocks.GLASS)
                );
                helper.command("execute in minecraft:overworld run tp @a %s %s 0.5 180 0".formatted(x + 0.5, GROUND));
                helper.command("item replace entity @p weapon.mainhand with minecraft:flint_and_steel");
                helper.waitForRendering();
                context.getInput().pressKey(options -> options.keyUse);
                helper.server.waitFor(server -> getEntities(server, Level.OVERWORLD, BreakableMirror.class).size() == 1);
                helper.waitForRendering();
                helper.screenshot("mirror_created");
                context.getInput().pressKey(options -> options.keyAttack);
                helper.server.waitFor(server -> getEntities(server, Level.OVERWORLD, BreakableMirror.class).isEmpty());
                context.waitTicks(5);
                helper.screenshot("mirror_broken");
            });
            
            helper.scene("end_portal", x -> {
                helper.onServer(server -> {
                    for (Direction direction : Direction.Plane.HORIZONTAL) {
                        for (int i = -1; i <= 1; i++) {
                            BlockPos pos = new BlockPos(x, GROUND, -4).relative(direction, 2).relative(direction.getClockWise(), i);
                            boolean isLastOne = direction == Direction.SOUTH && i == 0;
                            server.overworld().setBlockAndUpdate(pos, Blocks.END_PORTAL_FRAME.defaultBlockState()
                                .setValue(EndPortalFrameBlock.FACING, direction.getOpposite())
                                .setValue(EndPortalFrameBlock.HAS_EYE, !isLastOne));
                        }
                    }
                });
                helper.command("execute in minecraft:overworld run tp @a %s %s 0.5 180 30".formatted(x + 0.5, GROUND));
                helper.command("item replace entity @p weapon.mainhand with minecraft:ender_eye");
                helper.waitForRendering();
                helper.screenshot("end_portal_incomplete");
                context.getInput().pressKey(options -> options.keyUse);
                helper.server.waitFor(server -> getEntities(server, Level.OVERWORLD, EndPortalEntity.class).size() == 1);
                helper.command("item replace entity @p weapon.mainhand with minecraft:air");
                helper.waitForRendering();
                helper.screenshot("end_portal");
                helper.command("tp @a %s %s -3.5 180 60".formatted(x + 0.5, GROUND + 3));
                helper.waitForRendering();
                helper.screenshot("end_portal_above");
                context.waitTicks(40);
                helper.screenshot("end_portal_fallen");
                context.runOnClient(client -> {
                    if (client.player.level().dimension() != Level.END) {
                        throw new AssertionError("The player is not in the End");
                    }
                });
            });
            
            helper.scene("custom_classical", x -> {
                buildFrame(helper, new BlockPos(x, GROUND - 1, -4), 3, 3, Blocks.EMERALD_BLOCK);
                useStick(context, helper, x);
                waitForPortals(helper, Level.OVERWORLD, 2);
                waitForPortals(helper, Level.NETHER, 2);
                helper.waitForRendering();
                helper.screenshot("custom_classical");
                removePortals(helper);
            });
            
            helper.scene("custom_scaling", x -> {
                buildFrame(helper, new BlockPos(x, GROUND - 1, -4), 2, 2, Blocks.LAPIS_BLOCK);
                useStick(context, helper, x);
                waitForPortals(helper, Level.OVERWORLD, 2);
                waitForPortals(helper, Level.NETHER, 2);
                helper.waitForRendering();
                helper.screenshot("custom_scaling");
                removePortals(helper);
            });
            
            helper.scene("custom_pool", x -> {
                helper.onServer(server -> {
                    fill(server.overworld(), new BlockPos(x - 2, GROUND - 1, -6), new BlockPos(x + 2, GROUND - 1, -2), Blocks.QUARTZ_BLOCK);
                    fill(server.overworld(), new BlockPos(x - 1, GROUND - 1, -5), new BlockPos(x + 1, GROUND - 1, -3), Blocks.WATER);
                });
                helper.command("execute in minecraft:overworld run tp @a %s %s -1.5 180 45".formatted(x + 0.5, GROUND));
                helper.command("item replace entity @p weapon.mainhand with minecraft:quartz");
                helper.waitForRendering();
                helper.screenshot("custom_pool_water");
                context.getInput().pressKey(options -> options.keyDrop);
                waitForPortals(helper, Level.OVERWORLD, 1);
                waitForPortals(helper, Level.NETHER, 1);
                helper.waitForRendering();
                helper.screenshot("custom_pool");
                removePortals(helper);
            });
            
            // go through a vanilla portal
            helper.scene("custom_converted", x -> {
                buildFrame(helper, new BlockPos(x, GROUND - 1, -4), 2, 3, Blocks.OBSIDIAN);
                helper.command("execute in minecraft:overworld run tp @a %s %s 0.5 180 0".formatted(x + 0.5, GROUND));
                helper.waitForRendering();
                helper.onServer(server ->
                    fill(server.overworld(), new BlockPos(x, GROUND, -4), new BlockPos(x + 1, GROUND + 2, -4), Blocks.NETHER_PORTAL)
                );
                context.waitTicks(5);
                helper.screenshot("custom_converted_before");
                helper.command("tp @a %s %s -3.5 180 0".formatted(x + 0.5, GROUND));
                helper.server.waitFor(
                    server -> server.getPlayerList().getPlayers().getFirst().level().dimension() == Level.NETHER, 600
                );
                waitForPortals(helper, Level.OVERWORLD, 2);
                waitForPortals(helper, Level.NETHER, 2);
                helper.waitForRendering();
                helper.screenshot("custom_converted");
            });
            
            // the pool of the example data pack that is in the root folder of the repository
            helper.scene("example_data_pack", x -> {
                // the pack uses these dimensions, but they don't exist by default
                for (String name : List.of("skyland", "chaos", "void")) {
                    helper.playerCommand("dims add_dimension \"immersive_portals:%s\" %s".formatted(name, name));
                }
                helper.reopen(world -> copyExampleDataPack(world.resolve("datapacks")));
                helper.onServer(server -> {
                    long count = server.registryAccess().lookupOrThrow(CustomPortalGeneration.LEGACY_REGISTRY_KEY)
                        .keySet().stream().filter(id -> id.getNamespace().equals("i_am_namespace")).count();
                    if (count != 7) {
                        throw new AssertionError("%s portal generations of the example data pack are loaded".formatted(count));
                    }
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 1, GROUND - 1, -6), new BlockPos(x + 2, GROUND - 1, -3), Blocks.GRASS_BLOCK);
                    fill(level, new BlockPos(x - 1, GROUND, -6), new BlockPos(x + 2, GROUND, -3), Blocks.POPPY);
                    fill(level, new BlockPos(x, GROUND, -5), new BlockPos(x + 1, GROUND, -4), Blocks.AIR);
                    fill(level, new BlockPos(x, GROUND - 1, -5), new BlockPos(x + 1, GROUND - 1, -4), Blocks.WATER);
                });
                helper.command("execute in minecraft:overworld run tp @a %s %s -2.4 180 45".formatted(x + 1.0, GROUND));
                helper.command("item replace entity @p weapon.mainhand with minecraft:diamond");
                helper.waitForRendering();
                helper.screenshot("example_pool_water");
                context.getInput().pressKey(options -> options.keyDrop);
                waitForPortals(helper, Level.OVERWORLD, 1);
                helper.waitForRendering();
                helper.screenshot("example_pool");
                removePortals(helper);
            });
        }
    }
    
    private static void copyExampleDataPack(Path dataPackFolder) {
        String name = "example_custom_portal_gen.zip";
        try (InputStream stream = PortalGenerationTest.class.getResourceAsStream("/" + name)) {
            Files.createDirectories(dataPackFolder);
            Files.copy(Objects.requireNonNull(stream), dataPackFolder.resolve(name));
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
    
    /** Builds a vertical frame that faces z. The position is the lower left block of the frame without corner. */
    private static void buildFrame(SceneHelper helper, BlockPos pos, int width, int height, Block block) {
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            fill(level, pos.offset(-1, 0, 0), pos.offset(width, height + 1, 0), block);
            fill(level, pos.offset(0, 1, 0), pos.offset(width - 1, height, 0), Blocks.AIR);
        });
    }
    
    private static void useStick(ClientGameTestContext context, SceneHelper helper, int x) {
        helper.command("execute in minecraft:overworld run tp @a %s %s 0.5 180 22".formatted(x + 0.5, GROUND));
        helper.command("item replace entity @p weapon.mainhand with minecraft:stick");
        helper.waitForRendering();
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(5);
        helper.command("item replace entity @p weapon.mainhand with minecraft:air");
    }
    
    private static void waitForPortals(SceneHelper helper, ResourceKey<Level> dimension, int count) {
        try {
            helper.server.waitFor(server -> getEntities(server, dimension, BreakablePortalEntity.class).size() == count, 1200);
        }
        catch (AssertionError e) {
            List<String> portals = helper.server.computeOnServer(
                server -> getEntities(server, dimension, BreakablePortalEntity.class).stream().map(Portal::toString).toList()
            );
            throw new AssertionError("Expected %s portals in %s but found %s".formatted(count, dimension.identifier(), portals), e);
        }
    }
    
    private static void removePortals(SceneHelper helper) {
        helper.onServer(server -> {
            for (ServerLevel level : server.getAllLevels()) {
                getEntities(server, level.dimension(), BreakablePortalEntity.class).forEach(Portal::discard);
            }
        });
    }
    
    private static <T extends Entity> List<? extends T> getEntities(
        MinecraftServer server, ResourceKey<Level> dimension, Class<T> entityClass
    ) {
        return server.getLevel(dimension).getEntities(EntityTypeTest.forClass(entityClass), entity -> true);
    }
}
