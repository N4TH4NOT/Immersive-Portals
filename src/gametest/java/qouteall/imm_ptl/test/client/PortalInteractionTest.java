package qouteall.imm_ptl.test.client;

import io.netty.buffer.Unpooled;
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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationServer;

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
                // the hidden places directly behind both sides of the portal should not matter
                fill(server.overworld(), new BlockPos(-1, GROUND, -3), new BlockPos(1, GROUND + 2, -3), Blocks.BRICKS);
                fill(nether, new BlockPos(-1, 100, -2), new BlockPos(1, 102, -2), Blocks.BRICKS);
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
            
            testDelayedBreaking(context, helper);
            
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
            
            // place a block on the side that touches the portal
            BlockPos touching = new BlockPos(0, 101, -3);
            BlockPos inFront = new BlockPos(0, GROUND + 1, -2);
            setBlockInNether(helper, touching, Blocks.STONE.defaultBlockState());
            helper.command("item replace entity @p weapon.mainhand with minecraft:gold_block");
            context.getInput().lookAt(180, 0);
            context.waitTicks(5);
            helper.screenshot("interaction_touching_outline");
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(10);
            helper.screenshot("interaction_touching_placed");
            boolean isPlaced = helper.server.computeOnServer(
                server -> server.overworld().getBlockState(inFront).is(Blocks.GOLD_BLOCK)
            ) && context.computeOnClient(client -> client.level.getBlockState(inFront).is(Blocks.GOLD_BLOCK));
            if (!isPlaced) {
                throw new AssertionError("The block was not placed in front of the portal");
            }
            expectBlock(context, helper, touching.south(), "the hidden block", state -> state.is(Blocks.BRICKS));
            helper.onServer(server -> server.overworld().setBlockAndUpdate(inFront, Blocks.AIR.defaultBlockState()));
            setBlockInNether(helper, touching, Blocks.AIR.defaultBlockState());
            context.getInput().lookAt(180, 28);
            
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
    
    /**
     * When the client finishes mining earlier than the server, the server breaks the block some ticks later.
     * The player also starts mining a block in the other dimension in the meantime.
     */
    private static void testDelayedBreaking(ClientGameTestContext context, SceneHelper helper) {
        BlockPos otherPos = new BlockPos(2, GROUND, 0);
        helper.command("execute in minecraft:the_nether run kill @e[type=item]");
        setBlockInNether(helper, TARGET, Blocks.DIRT.defaultBlockState());
        helper.onServer(server -> {
            // this must not be affected
            server.overworld().setBlockAndUpdate(TARGET, Blocks.DIRT.defaultBlockState());
            server.overworld().setBlockAndUpdate(otherPos, Blocks.OBSIDIAN.defaultBlockState());
            sendBreakingAction(server, Level.NETHER, TARGET, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
        });
        context.waitTicks(2);
        helper.onServer(server -> {
            sendBreakingAction(server, Level.NETHER, TARGET, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK);
            if (server.getLevel(Level.NETHER).getBlockState(TARGET).isAir()) {
                throw new AssertionError("The block should not be broken immediately");
            }
            sendBreakingAction(server, Level.OVERWORLD, otherPos, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
        });
        context.waitTicks(30);
        expectBlock(context, helper, TARGET, "air after delayed breaking", BlockState::isAir);
        helper.onServer(server -> {
            if (!server.overworld().getBlockState(TARGET).is(Blocks.DIRT)) {
                throw new AssertionError("The block at the same position in the overworld was broken");
            }
            int dropNum = server.getLevel(Level.NETHER).getEntities(
                EntityTypeTest.forClass(ItemEntity.class), e -> e.getItem().is(Items.DIRT)
            ).size();
            if (dropNum != 1) {
                throw new AssertionError("Expected one dropped item in the Nether but found " + dropNum);
            }
            sendBreakingAction(server, Level.OVERWORLD, otherPos, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK);
            server.overworld().setBlockAndUpdate(TARGET, Blocks.AIR.defaultBlockState());
            server.overworld().setBlockAndUpdate(otherPos, Blocks.AIR.defaultBlockState());
        });
        context.waitTicks(5);
    }
    
    /** Does the same as the server does when it receives the packet from the client. */
    private static void sendBreakingAction(
        MinecraftServer server, ResourceKey<Level> dimension, BlockPos pos, ServerboundPlayerActionPacket.Action action
    ) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        ServerboundPlayerActionPacket packet = new ServerboundPlayerActionPacket(action, pos, Direction.SOUTH, 0);
        if (player.level().dimension() == dimension) {
            player.connection.handlePlayerAction(packet);
        }
        else {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            ServerboundPlayerActionPacket.STREAM_CODEC.encode(buf, packet);
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            BlockManipulationServer.RemoteCallables.processPlayerActionPacket(player, dimension, bytes);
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
