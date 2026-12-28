package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.List;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/**
 * Goes through portals and checks that the positions on client and server are the same
 * and that the transition is seamless.
 */
public class PortalTeleportationTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("walk_same_dimension", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 90, GROUND, -20), new BlockPos(x + 110, GROUND + 10, -20), Blocks.CONCRETE.red());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4),
                        p -> PortalManipulation.completeBiWayPortal(p, Portal.ENTITY_TYPE));
                });
                helper.movePlayer(x + 0.5, GROUND, -1.0, 180, 0);
                helper.waitForRendering();
                helper.walkThroughPortal("same_dimension", 0);
                helper.expectPlayer(Level.OVERWORLD, x + 100.5, GROUND, 1);
            });
            
            helper.scene("walk_nether", x -> {
                helper.onServer(server -> {
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(nether, new BlockPos(x - 9, 99, -21), new BlockPos(x + 9, 111, 5), Blocks.BARRIER);
                    fill(nether, new BlockPos(x - 8, 100, -20), new BlockPos(x + 8, 110, 4), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 99, -20), new BlockPos(x + 8, 99, 4), Blocks.GLOWSTONE);
                    fill(nether, new BlockPos(x - 8, 100, -20), new BlockPos(x + 8, 110, -20), Blocks.CONCRETE.lime());
                    spawnPortal(server.overworld(), new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, Level.NETHER, new Vec3(x + 0.5, 101.5, -4),
                        p -> PortalManipulation.completeBiWayPortal(p, Portal.ENTITY_TYPE));
                });
                helper.movePlayer(x + 0.5, GROUND, -1.0, 180, 0);
                helper.waitForRendering();
                helper.walkThroughPortal("nether", 90);
                helper.expectPlayer(Level.NETHER, x + 0.5, 100, 1);
                
                // go back
                context.getInput().holdKey(options -> options.keyDown);
                context.waitFor(client -> client.player.getZ() > -1.5, 100);
                context.getInput().releaseKey(options -> options.keyDown);
                context.waitTicks(10);
                checkHue(helper.screenshot("walk_nether_returned"), 0.5, 0.45, 90, "the wall in the Nether");
                helper.expectPlayer(Level.OVERWORLD, x + 0.5, GROUND, 1);
            });
            
            helper.scene("walk_rotated", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    // the player looks to negative x after the teleportation
                    fill(level, new BlockPos(x + 80, GROUND, -10), new BlockPos(x + 80, GROUND + 10, 10), Blocks.CONCRETE.orange());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, 0.5),
                        p -> p.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), 90)));
                });
                helper.movePlayer(x + 0.5, GROUND, -1.0, 180, 0);
                helper.waitForRendering();
                helper.walkThroughPortal("rotated", 26);
                helper.expectPlayer(Level.OVERWORLD, x + 95, GROUND, 3);
            });
            
            helper.scene("walk_scaled", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 80, GROUND, -30), new BlockPos(x + 120, GROUND + 20, -30), Blocks.CONCRETE.purple());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 3, -4),
                        p -> p.setScaling(2));
                });
                helper.movePlayer(x + 0.5, GROUND, -1.0, 180, 0);
                helper.waitForRendering();
                helper.walkThroughPortal("scaled", 273);
                helper.expectPlayer(Level.OVERWORLD, x + 100.5, GROUND, 1);
                float height = context.computeOnClient(client -> client.player.getBbHeight());
                if (Math.abs(height - 3.6) > 0.01) {
                    throw new AssertionError("The player was not scaled. Height: " + height);
                }
                helper.command("attribute @p minecraft:scale modifier remove iportal:scaling");
            });
            
            helper.scene("fall_loop", x -> {
                helper.onServer(server -> {
                    // the portal on the floor leads to the ceiling
                    ServerLevel level = server.overworld();
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 0.1, 0.5), 3, 3, level.dimension(), new Vec3(x + 0.5, GROUND + 12, 0.5),
                        p -> p.setOrientation(new Vec3(1, 0, 0), new Vec3(0, 0, -1)));
                });
                helper.command("gamemode survival @a");
                helper.movePlayer(x + 0.5, GROUND + 8, 0.5, 180, 20);
                double lastSpeed = 0;
                double lastY = Double.POSITIVE_INFINITY;
                int teleportCount = 0;
                for (int i = 0; i < 60; i++) {
                    context.waitTick();
                    Vec3 velocity = context.computeOnClient(client -> client.player.getDeltaMovement());
                    double y = context.computeOnClient(client -> client.player.getY());
                    // the player stops when the server refuses a movement
                    if (-velocity.y < lastSpeed) {
                        throw new AssertionError("The fall was interrupted after %s teleportations at y=%s".formatted(teleportCount, y));
                    }
                    if (y > lastY) {
                        teleportCount++;
                    }
                    lastSpeed = -velocity.y;
                    lastY = y;
                }
                if (teleportCount < 5) {
                    throw new AssertionError("The player went through the portal only %s times".formatted(teleportCount));
                }
                helper.command("gamemode creative @a");
            });
            
            helper.scene("entities", x -> {
                helper.onServer(server -> {
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(nether, new BlockPos(x - 9, 99, -21), new BlockPos(x + 9, 111, 5), Blocks.BARRIER);
                    fill(nether, new BlockPos(x - 8, 100, -20), new BlockPos(x + 8, 110, 4), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 99, -20), new BlockPos(x + 8, 99, 4), Blocks.GLOWSTONE);
                    spawnPortal(server.overworld(), new Vec3(x + 0.5, GROUND + 1.5, -4), 7, 3, Level.NETHER, new Vec3(x + 0.5, 101.5, -4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 4.5, 180, 0);
                helper.waitForRendering();
                List.of(
                    "pig %s %s -3.0 {Motion:[0.0,0.2,-0.6]}".formatted(x - 1.5, GROUND),
                    "item %s %s -3.0 {Item:{id:\"minecraft:diamond\"},Motion:[0.0,0.2,-0.3],PickupDelay:1000}".formatted(x - 0.5, GROUND),
                    "arrow %s %s 0.0 {Motion:[0.0,0.1,-1.5]}".formatted(x + 0.5, GROUND + 1),
                    "oak_boat %s %s -3.0 {Motion:[0.0,0.2,-0.6],Passengers:[{id:\"minecraft:chicken\"}]}".formatted(x + 2, GROUND),
                    "tnt %s %s -3.0 {fuse:1000,Motion:[0.0,0.2,-0.3]}".formatted(x + 3.4, GROUND)
                ).forEach(entity -> helper.command("summon " + entity));
                context.waitTicks(3);
                helper.screenshot("entities_crossing");
                context.waitTicks(40);
                helper.screenshot("entities_crossed");
                for (EntityType<?> type : List.of(
                    EntityTypes.PIG, EntityTypes.ITEM, EntityTypes.ARROW, EntityTypes.OAK_BOAT, EntityTypes.CHICKEN, EntityTypes.TNT
                )) {
                    expectEntityInNether(context, helper, type);
                }
            });
            
            helper.scene("vehicle", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(level, new BlockPos(x - 3, GROUND - 1, -14), new BlockPos(x + 3, GROUND - 1, 4), Blocks.PACKED_ICE);
                    fill(nether, new BlockPos(x - 8, 100, -40), new BlockPos(x + 8, 110, 4), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 99, -40), new BlockPos(x + 8, 99, 4), Blocks.GLOWSTONE);
                    fill(nether, new BlockPos(x - 8, 100, -40), new BlockPos(x + 8, 110, -40), Blocks.CONCRETE.yellow());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 5, 3, Level.NETHER, new Vec3(x + 0.5, 101.5, -4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 2.5, 180, 0);
                helper.waitForRendering();
                helper.command("summon oak_boat %s %s 1.5 {Rotation:[180f,0f]}".formatted(x + 0.5, GROUND));
                helper.command("ride @p mount @n[type=oak_boat,x=%s,y=%s,z=1.5,distance=..1]".formatted(x + 0.5, GROUND));
                context.waitTicks(5);
                context.getInput().holdKeyFor(options -> options.keyUp, 30);
                context.waitTicks(20);
                checkHue(helper.screenshot("vehicle"), 0.5, 0.45, 42, "the wall in the Nether");
                helper.expectPlayer(Level.NETHER, x + 0.5, 99.5875, 0.1);
                boolean isRidingOnClient = context.computeOnClient(client -> client.player.isPassenger());
                boolean isRidingOnServer = helper.server.computeOnServer(
                    server -> server.getPlayerList().getPlayers().getFirst().isPassenger()
                );
                if (!isRidingOnClient || !isRidingOnServer) {
                    throw new AssertionError("The player left the boat. Riding on client: %s on server: %s"
                        .formatted(isRidingOnClient, isRidingOnServer));
                }
                helper.command("ride @p dismount");
            });
            
            // Minecraft discards all client worlds in these cases
            helper.scene("vanilla_dimension_change", x -> {
                helper.makePortalToNetherRoom(x);
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                checkHue(helper.screenshot("vanilla_dimension_change_0"), 0.5, 0.45, 239, "the wall in the Nether");
                
                helper.command("execute in minecraft:the_nether run tp @p %s 100 0.5 180 0".formatted(x + 0.5));
                helper.waitForRendering();
                helper.expectPlayer(Level.NETHER, x + 0.5, 100, 0.1);
                checkHue(helper.screenshot("vanilla_dimension_change_1"), 0.5, 0.45, 239, "the wall in the Nether");
                
                helper.command("execute in minecraft:overworld run tp @p %s %s 0.5 180 0".formatted(x + 0.5, GROUND));
                helper.waitForRendering();
                helper.expectPlayer(Level.OVERWORLD, x + 0.5, GROUND, 0.1);
                checkHue(helper.screenshot("vanilla_dimension_change_2"), 0.5, 0.45, 239, "the wall in the Nether");
                expectEntityInNether(context, helper, EntityTypes.ARMOR_STAND);
            });
            
            helper.scene("respawn", x -> {
                helper.makePortalToNetherRoom(x);
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.command("spawnpoint @p %s %s 0 180 0".formatted(x, GROUND));
                helper.command("kill @p");
                context.waitForScreen(DeathScreen.class);
                context.waitTicks(25);
                context.clickScreenButton("deathScreen.respawn");
                context.waitForScreen(null);
                helper.waitForRendering();
                helper.expectPlayer(Level.OVERWORLD, x + 0.5, GROUND, 0.1);
                checkHue(helper.screenshot("respawned"), 0.5, 0.45, 239, "the wall in the Nether");
                expectEntityInNether(context, helper, EntityTypes.ARMOR_STAND);
            });
        }
    }
    
    private static void expectEntityInNether(ClientGameTestContext context, SceneHelper helper, EntityType<?> type) {
        Vec3 serverPos = helper.server.computeOnServer(server -> {
            List<? extends Entity> entities = server.getLevel(Level.NETHER).getEntities(EntityTypeTest.forClass(Entity.class), e -> e.getType() == type);
            if (entities.size() != 1) {
                throw new AssertionError("Expected one %s in the Nether on server but found %s".formatted(type, entities));
            }
            return entities.getFirst().position();
        });
        context.runOnClient(client -> {
            for (Entity entity : ClientWorldLoader.getWorld(Level.NETHER).entitiesForRendering()) {
                if (entity.getType() == type && entity.position().distanceTo(serverPos) < 0.5) {
                    return;
                }
            }
            throw new AssertionError("The %s at %s is missing on client".formatted(type, serverPos));
        });
    }
}
