package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ClientWorldLoader;

import java.util.function.Predicate;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/** Interacts with blocks in the Nether while standing in the overworld. */
public class PortalInteractionTest implements FabricClientGameTest {
    /** The block in the center of the view behind the portal. */
    private static final BlockPos TARGET = new BlockPos(0, 101, -4);
    
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.onServer(server -> {
                ServerLevel nether = server.getLevel(Level.NETHER);
                fill(nether, new BlockPos(-8, 100, -20), new BlockPos(8, 110, 4), Blocks.AIR);
                fill(nether, new BlockPos(-8, 99, -20), new BlockPos(8, 99, 4), Blocks.GLOWSTONE);
                spawnPortal(server.overworld(), new Vec3(0.5, GROUND + 1.5, -2), 3, 3, Level.NETHER, new Vec3(0.5, 101.5, -2), p -> {});
            });
            helper.movePlayer(0.5, GROUND, 0.5, 180, 0);
            helper.waitForRendering();
            
            // break a block instantly
            setBlockInNether(helper, TARGET, Blocks.STONE.defaultBlockState());
            context.waitTicks(5);
            helper.screenshot("interaction_outline");
            context.getInput().pressKey(options -> options.keyAttack);
            context.waitTicks(5);
            expectBlock(context, helper, TARGET, "air after breaking", BlockState::isAir);
            
            // break a block slowly
            helper.command("gamemode survival @a");
            setBlockInNether(helper, TARGET, Blocks.DIRT.defaultBlockState());
            context.waitTicks(5);
            context.getInput().holdKey(options -> options.keyAttack);
            context.waitTicks(8);
            helper.screenshot("interaction_breaking");
            context.waitTicks(20);
            context.getInput().releaseKey(options -> options.keyAttack);
            context.waitTicks(5);
            expectBlock(context, helper, TARGET, "air after mining", BlockState::isAir);
            helper.onServer(server -> {
                if (server.getLevel(Level.NETHER).getEntities(
                    EntityTypeTest.forClass(ItemEntity.class), e -> e.getItem().is(Items.DIRT)
                ).size() != 1) {
                    throw new AssertionError("The mined block did not drop in the Nether");
                }
            });
            
            // place a block
            BlockPos floorTarget = new BlockPos(0, 100, -3);
            helper.command("item replace entity @p weapon.mainhand with minecraft:stone 2");
            context.getInput().lookAt(180, 28);
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(5);
            helper.screenshot("interaction_placed");
            expectBlock(context, helper, floorTarget, "the placed block", state -> state.is(Blocks.STONE));
            helper.onServer(server -> {
                int count = server.getPlayerList().getPlayers().getFirst().getMainHandItem().getCount();
                if (count != 1) {
                    throw new AssertionError("Expected one remaining block but found " + count);
                }
            });
            setBlockInNether(helper, floorTarget, Blocks.AIR.defaultBlockState());
            helper.command("gamemode creative @a");
            
            // use a bucket
            helper.command("item replace entity @p weapon.mainhand with minecraft:lava_bucket");
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(5);
            helper.screenshot("interaction_lava");
            expectBlock(context, helper, floorTarget, "lava", state -> state.is(Blocks.LAVA));
            setBlockInNether(helper, floorTarget, Blocks.AIR.defaultBlockState());
            helper.command("item replace entity @p weapon.mainhand with minecraft:air");
            context.getInput().lookAt(180, 0);
            
            // use a lever
            setBlockInNether(helper, TARGET.north(), Blocks.STONE.defaultBlockState());
            setBlockInNether(helper, TARGET, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.SOUTH));
            context.getInput().lookAt(180, 5);
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(5);
            helper.screenshot("interaction_lever");
            expectBlock(context, helper, TARGET, "a powered lever", state -> state.is(Blocks.LEVER) && state.getValue(LeverBlock.POWERED));
            
            // pick a block
            setBlockInNether(helper, TARGET, Blocks.GOLD_BLOCK.defaultBlockState());
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.keyPickItem);
            context.waitTicks(5);
            context.runOnClient(client -> {
                if (!client.player.getMainHandItem().is(Items.GOLD_BLOCK)) {
                    throw new AssertionError("The block was not picked: " + client.player.getMainHandItem());
                }
            });
            helper.command("item replace entity @p weapon.mainhand with minecraft:air");
            
            // open a chest
            setBlockInNether(helper, TARGET, Blocks.CHEST.defaultBlockState());
            context.waitTicks(5);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(30);
            helper.screenshot("interaction_chest");
            context.runOnClient(client -> {
                if (!(client.gui.screen() instanceof ContainerScreen)) {
                    throw new AssertionError("The chest is not open. Screen: " + client.gui.screen());
                }
                client.player.closeContainer();
            });
            context.waitTicks(15);
            helper.screenshot("interaction_chest_closed");
        }
    }
    
    private static void setBlockInNether(SceneHelper helper, BlockPos pos, BlockState state) {
        helper.onServer(server -> server.getLevel(Level.NETHER).setBlock(pos, state, Block.UPDATE_CLIENTS));
    }
    
    private static void expectBlock(
        ClientGameTestContext context, SceneHelper helper, BlockPos pos, String description, Predicate<BlockState> predicate
    ) {
        BlockState serverState = helper.server.computeOnServer(server -> server.getLevel(Level.NETHER).getBlockState(pos));
        BlockState clientState = context.computeOnClient(client -> ClientWorldLoader.getWorld(Level.NETHER).getBlockState(pos));
        if (!predicate.test(serverState) || !predicate.test(clientState)) {
            throw new AssertionError("Expected %s at %s but found %s on server and %s on client"
                .formatted(description, pos.toShortString(), serverState, clientState));
        }
    }
}
