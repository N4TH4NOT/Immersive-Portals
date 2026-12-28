package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.commands.PortalCommand;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.shape.RectangularPortalShape;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.List;
import java.util.function.Predicate;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.TestPortals.fill;

/** Runs the portal commands as a player that looks at a portal. */
public class PortalCommandTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("edit", x -> {
                makePointedPortal(helper, x);
                
                editPortal(helper, "view_portal_data", p -> p.getDestDim() == Level.NETHER && p.getDestPos().equals(new Vec3(0, 100, 0)));
                editPortal(helper, "set_portal_custom_name \"test\"", p -> p.getCustomName().getString().equals("test"));
                editPortal(helper, "nbt {teleportable:false}", p -> !p.isTeleportable());
                editPortal(helper, "toggle teleportable", Portal::isTeleportable);
                editPortal(helper, "toggle fuseView", Portal::isFuseView);
                editPortal(helper, "toggle fuseView", p -> !p.isFuseView());
                editPortal(helper, "set_portal_destination minecraft:the_end 1 90 2", p -> p.getDestDim() == Level.END && p.getDestPos().y == 90);
                editPortal(helper, "move_portal_destination 1", p -> p.getDestPos().distanceTo(new Vec3(1, 90, 1)) < 0.01);
                editPortal(helper, "relatively_move_portal_destination 0 1 0", p -> p.getDestPos().y == 91);
                editPortal(helper, "move_portal 0.5", p -> true);
                editPortal(helper, "relatively_move_portal 0 0 -0.5", p -> true);
                editPortal(helper, "set_portal_scale 2", p -> p.getScale() == 2);
                editPortal(helper, "multiply_portal_scale 3", p -> p.getScale() == 6);
                editPortal(helper, "divide_portal_scale 6", p -> p.getScale() == 1);
                editPortal(helper, "set_portal_rotation_along y 90", p -> isRotatedAroundY(p, 90));
                editPortal(helper, "rotate_portal_rotation_along y 45", p -> isRotatedAroundY(p, 135));
                editPortal(helper, "rotate_portal_rotation 0 1 0 -45", p -> isRotatedAroundY(p, 90));
                editPortal(helper, "set_portal_rotation 0 1 0 0", p -> isRotatedAroundY(p, 0));
                editPortal(helper, "rotate_portal_body_along y 10", p -> Math.abs(p.getNormal().z - Math.cos(Math.toRadians(10))) < 0.001);
                editPortal(helper, "rotate_portal_body 0 1 0 -10", p -> p.getNormal().z > 0.9999);
                editPortal(helper, "set_portal_size 2 2.5", p -> p.getWidth() == 2 && p.getHeight() == 2.5);
                editPortal(helper, "make_portal_round", p -> !(p.getPortalShape() instanceof RectangularPortalShape));
                editPortal(helper, "shape reset", p -> p.getPortalShape() instanceof RectangularPortalShape);
                editPortal(helper, "add_command_on_teleported say hi", p -> p.getCommandsOnTeleported().equals(List.of("say hi")));
                editPortal(helper, "set_command_on_teleported_at 0 say hello", p -> p.getCommandsOnTeleported().equals(List.of("say hello")));
                editPortal(helper, "remove_command_on_teleported_at 0", p -> p.getCommandsOnTeleported().isEmpty());
                editPortal(helper, "clear_commands_on_teleported", p -> p.getCommandsOnTeleported() == null);
                editPortal(helper, "set_portal_specific_accessor @p", p -> p.specificPlayerId != null);
                editPortal(helper, "set_portal_specific_accessor", p -> p.specificPlayerId == null);
                
                editPortal(helper, "animation rotate_along_normal 2", p -> p.animation.hasRunningAnimationDriver());
                editPortal(helper, "animation view", p -> true);
                editPortal(helper, "animation pause", p -> !p.animation.hasRunningAnimationDriver());
                editPortal(helper, "animation resume", p -> p.animation.hasRunningAnimationDriver());
                context.waitTicks(10);
                helper.screenshot("command_animation");
                editPortal(helper, "animation clear", p -> !p.animation.hasRunningAnimationDriver());
                helper.playerCommand("portal animation build begin");
                helper.playerCommand("portal relatively_move_portal 0.5 0 0");
                helper.playerCommand("portal animation build append_phase 10 sine");
                editPortal(helper, "animation build finish 100", p -> p.animation.hasRunningAnimationDriver());
                context.waitTicks(10);
                editPortal(helper, "animation remove_last", p -> p.getAnimationView().getThisSideAnimations().isEmpty());
                
                helper.playerCommand("portal delete_portal");
                expectPortalNum(helper, 0, 0);
            });
            
            helper.scene("connect", x -> {
                makePointedPortal(helper, x);
                editPortal(helper, "set_portal_destination minecraft:the_nether %s 100 0".formatted(x), p -> true);
                helper.waitForRendering();
                helper.playerCommand("portal complete_bi_way_bi_faced_portal");
                expectPortalNum(helper, 2, 2);
                helper.playerCommand("portal remove_connected_portals");
                expectPortalNum(helper, 1, 0);
                helper.playerCommand("portal complete_bi_way_portal");
                expectPortalNum(helper, 1, 1);
                helper.playerCommand("portal complete_bi_faced_portal");
                expectPortalNum(helper, 2, 1);
                helper.playerCommand("portal eradicate_portal_cluster");
                expectPortalNum(helper, 0, 0);
            });
            
            helper.scene("sculpt", x -> {
                helper.onServer(server -> {
                    fill(server.overworld(), new BlockPos(x - 2, GROUND, -4), new BlockPos(x + 2, GROUND + 4, -4), Blocks.STONE);
                    fill(server.overworld(), new BlockPos(x - 1, GROUND, -4), new BlockPos(x + 1, GROUND + 2, -4), Blocks.AIR);
                    fill(server.overworld(), new BlockPos(x, GROUND + 3, -4), new BlockPos(x, GROUND + 3, -4), Blocks.AIR);
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.playerCommand("portal euler make_portal %s %s -3.5 0 0 5 5 1 {dimensionTo:\"minecraft:the_nether\"}".formatted(x + 0.5, GROUND + 2.5));
                editPortal(helper, "shape sculpt", p -> !(p.getPortalShape() instanceof RectangularPortalShape));
                editPortal(helper, "set_portal_destination minecraft:the_nether %s 100 0".formatted(x), p -> true);
                helper.waitForRendering();
                helper.screenshot("command_sculpt");
                helper.command("kill @e[type=immersive_portals:portal]");
            });
            
            helper.scene("create", x -> {
                helper.movePlayer(x + 0.5, GROUND, 8.5, 180, 0);
                helper.command("summon armor_stand %s %s -3 {Rotation:[0f,0f],Tags:[from],NoGravity:true}".formatted(x + 0.5, GROUND + 1.5));
                helper.command("summon armor_stand %s %s -3 {Rotation:[0f,0f],Tags:[to],NoGravity:true}".formatted(x + 50.5, GROUND + 1.5));
                helper.waitForRendering();
                helper.playerCommand("portal cb_make_portal 2 2 @e[tag=from,limit=1] @e[tag=to,limit=1] name");
                expectPortalNum(helper, 1, 0);
                helper.command("kill @e[type=immersive_portals:portal]");
                
                helper.playerCommand("portal create_diagonal_portal %s %s -4 %s %s -6 x".formatted(x, GROUND, x + 3, GROUND + 2));
                expectPortalNum(helper, 2, 0);
                helper.command("kill @e[type=immersive_portals:portal]");
                
                helper.playerCommand("portal create_small_inward_wrapping %s %s -8 %s %s 12".formatted(x - 8, GROUND - 1, x + 8, GROUND + 8));
                expectPortalNum(helper, 6, 0);
                helper.waitForRendering();
                helper.screenshot("command_inward_wrapping");
                helper.command("kill @e[type=immersive_portals:portal]");
                
                helper.playerCommand("portal create_small_outward_wrapping %s %s -8 %s %s -4".formatted(x - 2, GROUND, x + 2, GROUND + 4));
                expectPortalNum(helper, 6, 0);
                helper.waitForRendering();
                helper.screenshot("command_outward_wrapping");
                helper.command("kill @e[type=immersive_portals:portal]");
                
                helper.onServer(server -> fill(server.overworld(), new BlockPos(x - 2, GROUND, -6), new BlockPos(x + 1, GROUND + 3, -3), Blocks.STONE));
                helper.playerCommand("portal create_cube_surface_unwrapping %s %s -6 %s %s -3 8".formatted(x - 2, GROUND, x + 1, GROUND + 3));
                expectPortalNum(helper, 24, 0);
                helper.waitForRendering();
                helper.screenshot("command_cube_unwrapping");
                helper.command("kill @e[type=immersive_portals:portal]");
            });
            
            helper.scene("scaled_box_view", x -> {
                helper.onServer(server -> {
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(nether, new BlockPos(x - 8, 100, -8), new BlockPos(x + 8, 110, 8), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 99, -8), new BlockPos(x + 8, 99, 8), Blocks.GLOWSTONE);
                    fill(nether, new BlockPos(x - 2, 100, -2), new BlockPos(x + 2, 104, 2), Blocks.CONCRETE.lime());
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 15);
                helper.command("summon armor_stand %s %s -3 {Tags:[target],Invisible:true}".formatted(x + 0.5, GROUND));
                helper.waitForRendering();
                helper.playerCommand("execute in minecraft:the_nether run portal create_scaled_box_view_optimized %s 99 -8 %s 110 7 8 @e[tag=target,limit=1]"
                    .formatted(x - 8, x + 7));
                helper.server.waitFor(server -> !getPortals(server.getLevel(Level.NETHER)).isEmpty(), 200);
                expectPortalNum(helper, 1, 1);
                helper.waitForRendering();
                helper.screenshot("command_scaled_box_view");
                helper.command("kill @e[type=immersive_portals:portal]");
            });
            
            helper.scene("rooms", x -> {
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.playerCommand("portal create_connected_rooms roomSize 6 4 6 roomNumber 4");
                helper.server.waitFor(server -> getPortals(server.overworld()).size() >= 8, 600);
                helper.waitForRendering();
                helper.screenshot("command_rooms");
                helper.command("kill @e[type=immersive_portals:portal]");
            });
            
            helper.scene("teleport", x -> {
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.playerCommand("portal tpme minecraft:the_end 0 80 0");
                helper.waitForRendering();
                expectPlayerDimension(context, helper, Level.END);
                helper.playerCommand("portal tpme %s 80 5".formatted(x));
                context.waitTicks(10);
                helper.playerCommand("execute in minecraft:the_nether run portal tp @s %s 100 5".formatted(x));
                helper.waitForRendering();
                expectPlayerDimension(context, helper, Level.NETHER);
                helper.command("execute in minecraft:overworld run tp @a %s %s 0.5".formatted(x + 0.5, GROUND));
                helper.waitForRendering();
                expectPlayerDimension(context, helper, Level.OVERWORLD);
                helper.screenshot("command_teleported");
            });
            
            helper.scene("command_stick", x -> {
                makePointedPortal(helper, x);
                helper.command("clear @a");
                helper.playerCommand("portal create_command_stick /portal set_portal_scale 4");
                context.waitTicks(5);
                helper.screenshot("command_stick");
                context.getInput().pressKey(options -> options.keyUse);
                context.waitTicks(5);
                helper.onServer(server -> {
                    Portal portal = getPointedPortal(server);
                    if (portal.getScale() != 4) {
                        throw new AssertionError("The command stick did not work. Scale: " + portal.getScale());
                    }
                });
                helper.command("clear @a");
                helper.command("kill @e[type=immersive_portals:portal]");
            });
            
            helper.scene("debug", x -> {
                makePointedPortal(helper, x);
                for (String command : List.of(
                    "wiki", "debug report_chunk_loaders", "debug report_server_entities_nearby", "debug report_loaded_portals",
                    "debug is_chunk_loaded minecraft:overworld 0 0", "debug report_chunk_at minecraft:overworld 0 0 0",
                    "debug report_player_status", "debug report_resource_consumption", "debug report_per_player_chunk_loading",
                    "debug report_chunk_ticket_stat", "debug list_portals", "debug check_biome_registry", "debug report_air",
                    "debug isometric_enable 50", "debug isometric_disable", "debug nofog_enable", "debug nofog_disable",
                    "debug accelerate 1", "debug profile gc", "debug save_all_chunks", "debug align"
                )) {
                    helper.playerCommand("portal " + command);
                }
                helper.waitForRendering();
                helper.command("kill @e[type=immersive_portals:portal]");
            });
        }
    }
    
    /** Places a portal on the ground in front of the player, then looks at the portal. */
    private static void makePointedPortal(SceneHelper helper, int x) {
        helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 28);
        helper.context.waitTicks(20);
        helper.playerCommand("portal make_portal 3 3 minecraft:the_nether 0 100 0");
        expectPortalNum(helper, 1, 0);
        helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
        helper.context.waitTicks(5);
    }
    
    private static void editPortal(SceneHelper helper, String command, Predicate<Portal> check) {
        helper.playerCommand("portal " + command);
        // some commands do their work asynchronously
        for (int i = 0; i < 20; i++) {
            helper.context.waitTick();
            if (helper.server.computeOnServer(server -> isPointingTo(server, check))) {
                return;
            }
        }
        helper.onServer(server -> {
            throw new AssertionError("Unexpected portal after \"portal %s\": %s".formatted(command, getPointedPortal(server)));
        });
    }
    
    private static boolean isPointingTo(MinecraftServer server, Predicate<Portal> check) {
        Portal portal = getPointedPortal(server);
        return portal != null && check.test(portal);
    }
    
    private static Portal getPointedPortal(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        return PortalCommand.getPlayerPointingPortal(player, false);
    }
    
    private static boolean isRotatedAroundY(Portal portal, double degrees) {
        DQuaternion expected = DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), degrees);
        return DQuaternion.isClose(portal.getRotationD(), expected, 0.001)
            || DQuaternion.isClose(portal.getRotationD(), expected.multiply(-1), 0.001);
    }
    
    private static void expectPortalNum(SceneHelper helper, int numInOverworld, int numInNether) {
        helper.context.waitTicks(3);
        helper.onServer(server -> {
            List<? extends Portal> inOverworld = getPortals(server.overworld());
            List<? extends Portal> inNether = getPortals(server.getLevel(Level.NETHER));
            if (inOverworld.size() != numInOverworld || inNether.size() != numInNether) {
                throw new AssertionError("Expected %s portals in the overworld and %s in the Nether but found %s %s"
                    .formatted(numInOverworld, numInNether, inOverworld, inNether));
            }
        });
    }
    
    private static List<? extends Portal> getPortals(ServerLevel level) {
        return level.getEntities(EntityTypeTest.forClass(Portal.class), portal -> true);
    }
    
    private static void expectPlayerDimension(
        ClientGameTestContext context, SceneHelper helper, ResourceKey<Level> dimension
    ) {
        context.runOnClient(client -> {
            if (client.player.level().dimension() != dimension) {
                throw new AssertionError("The client player is in " + client.player.level().dimension());
            }
        });
        helper.onServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            if (player.level().dimension() != dimension) {
                throw new AssertionError("The server player is in " + player.level().dimension());
            }
        });
    }
}
