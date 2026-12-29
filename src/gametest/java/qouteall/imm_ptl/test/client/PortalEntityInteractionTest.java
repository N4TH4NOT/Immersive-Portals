package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import qouteall.q_misc_util.my_util.DQuaternion;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Interacts with entities behind two portals.
 * The first portal turns to the right. The second portal leads to the Nether.
 */
public class PortalEntityInteractionTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.onServer(server -> {
                ServerLevel overworld = server.overworld();
                ServerLevel nether = server.getLevel(Level.NETHER);
                fill(nether, new BlockPos(-4, 100, -4), new BlockPos(8, 106, 4), Blocks.AIR);
                fill(nether, new BlockPos(-4, 99, -4), new BlockPos(8, 99, 4), Blocks.GLOWSTONE);
                spawnPortal(
                    overworld, new Vec3(0.5, GROUND + 1.5, -0.2), 3, 3,
                    Level.OVERWORLD, new Vec3(100.3, GROUND + 1.5, 0.5),
                    portal -> portal.setRotation(DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), -90))
                );
                spawnPortal(
                    overworld, new Vec3(101, GROUND + 1.5, 0.5), 3, 3,
                    Level.NETHER, new Vec3(0, 101.5, 0.5), portal -> portal.setAxisW(new Vec3(0, 0, 1))
                );
            });
            helper.movePlayer(0.5, GROUND, 0.5, 180, 0);
            helper.waitForRendering();
            
            // attack. The distance is 0.7 + 0.7 + 0.7
            helper.command("gamemode survival @a");
            helper.command(
                "execute in the_nether run summon villager 1 100 0.5 " +
                    "{NoAI:1b,VillagerData:{profession:\"minecraft:farmer\",level:1,type:\"minecraft:plains\"}}"
            );
            context.waitTicks(20);
            helper.screenshot("entity_interaction_villager");
            context.runOnClient(client -> {
                if (!(client.hitResult instanceof EntityHitResult hitResult && hitResult.getEntity() instanceof Villager)) {
                    throw new AssertionError("The villager is not targeted: %s at %s".formatted(
                        client.hitResult.getType(), client.hitResult.getLocation()
                    ));
                }
            });
            context.getInput().pressKey(options -> options.keyAttack);
            context.waitTicks(1);
            helper.onServer(server -> {
                Villager villager = find(server, Villager.class);
                if (villager.getHealth() >= villager.getMaxHealth()) {
                    throw new AssertionError("The villager was not attacked");
                }
                Vec3 velocity = villager.getDeltaMovement();
                if (velocity.x < 0.1 || Math.abs(velocity.z) > 0.05) {
                    throw new AssertionError("Wrong direction of the knockback: " + velocity);
                }
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                if (player.level() != server.overworld() || player.position().distanceTo(new Vec3(0.5, GROUND, 0.5)) > 0.1) {
                    throw new AssertionError("The player was moved to " + player.position());
                }
            });
            
            // trade
            context.waitTicks(20);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(20);
            helper.screenshot("entity_interaction_trading");
            context.runOnClient(client -> {
                if (!(client.gui.screen() instanceof MerchantScreen)) {
                    throw new AssertionError("The trading screen is not open: " + client.gui.screen());
                }
                client.player.closeContainer();
            });
            helper.command("execute in the_nether run kill @e[type=villager]");
            
            // ride
            helper.command(
                "execute in the_nether run summon pig 1 100 0.5 {equipment:{saddle:{id:\"minecraft:saddle\"}}}"
            );
            helper.onServer(server -> find(server, Pig.class).removeFreeWill());
            context.getInput().lookAt(180, 30);
            context.waitTicks(20);
            helper.screenshot("entity_interaction_pig");
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(20);
            helper.screenshot("entity_interaction_riding");
            helper.onServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                if (player.getVehicle() != find(server, Pig.class) || player.level().dimension() != Level.NETHER) {
                    throw new AssertionError("The player does not ride the pig on the server");
                }
            });
            context.runOnClient(client -> {
                if (!(client.player.getVehicle() instanceof Pig pig) || pig.level() != client.level ||
                    client.level.dimension() != Level.NETHER
                ) {
                    throw new AssertionError("The player does not ride the pig on the client");
                }
            });
        }
    }
    
    private static <T extends LivingEntity> T find(MinecraftServer server, Class<T> type) {
        return server.getLevel(Level.NETHER).getEntities(EntityTypeTest.forClass(type), LivingEntity::isAlive).getFirst();
    }
}
