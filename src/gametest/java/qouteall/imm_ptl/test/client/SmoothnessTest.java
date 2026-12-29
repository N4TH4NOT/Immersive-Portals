package qouteall.imm_ptl.test.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.core.render.particle.PortalParticles;
import qouteall.imm_ptl.test.mixin.HudAccessor;
import qouteall.imm_ptl.core.render.lighting.ViewShading;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Runs through a portal several times and compares every displayed frame, also the ones between two ticks,
 * with the same run without portal. The surroundings of both sides of the portal are the same.
 */
public class SmoothnessTest implements FabricClientGameTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    private static final int FRAMES_PER_TICK = 4;
    
    /** For investigating. "tick.frame", separated by commas */
    private static final List<String> SAVED_FRAMES = List.of(System.getProperty("immptl.test.savedFrames", "").split(","));
    
    private static final ResourceKey<Level> OVERWORLD_COPY = ResourceKey.create(
        Registries.DIMENSION, Identifier.fromNamespaceAndPath("immersive_portals_test", "overworld_copy")
    );
    
    /**
     * @param distance     how far the destination is in the same dimension, or 0 if it's in the other dimension
     * @param quarterTurns how the destination is rotated
     */
    private record Destination(String name, int distance, int quarterTurns) {
        /** @param pos relative to the center of the portal, which is on the ground */
        Vec3 toWorld(int x, Vec3 pos) {
            // keep the blocks aligned
            return quarterTurns == 0 ? pos.add(x + distance + 0.5, GROUND, 0) :
                SeamlessnessTest.Corridor.turn(pos, quarterTurns).add(x + distance, GROUND, 0.5);
        }
        
        BlockPos toBlock(int x, Vec3 pos) {
            return BlockPos.containing(toWorld(x, pos));
        }
        
        ResourceKey<Level> dimension() {
            return distance == 0 ? OVERWORLD_COPY : Level.OVERWORLD;
        }
    }
    
    private static final List<Destination> DESTINATIONS =
        List.of(
            new Destination("dimension", 0, 0), new Destination("near", 100, 0), new Destination("far", 640, 0),
            new Destination("turning", 100, 1)
        );
    
    /** The place without portal */
    private static final Destination ORIGIN = new Destination("origin", 0, 0);
    
    private interface Movement {
        /** @param tick -1 when preparing it */
        void run(int tick, TestInput input, int x);
    }
    
    /** @param picture compressed because there are many */
    private record Frame(byte[] picture, int width, int height, double z) {}
    
    private static final Vec3 START = new Vec3(0.5, GROUND, 2.6);
    
    private SceneHelper helper;
    private OtherPlayer otherPlayer;
    private boolean hasIrregularStep;
    
    private static final UUID ITEM_ID = new UUID(5, 6);
    private final List<String> errors = new ArrayList<>();
    
    @Override
    public void runTest(ClientGameTestContext context) {
        FrameTime.isLightingFlat = true;
        try (SceneHelper helper = new SceneHelper(context)) {
            this.helper = helper;
            helper.command("gamerule spawn_mobs false");
            context.runOnClient(client -> {
                client.options.cloudStatus().set(CloudStatus.OFF);
                // sprinting creates random particles
                client.options.particles().set(ParticleStatus.MINIMAL);
            });
            for (Destination destination : DESTINATIONS) {
                for (CameraType camera : CameraType.values()) {
                    String view = camera.name().toLowerCase() + "_";
                    compare(view + "run_back_and_forth", destination, camera, START, 180, 110, (tick, input, x) -> runBackAndForth(tick, input, 110));
                    compare(view + "run_and_turn", destination, camera, START.add(0, 0, 1.3), 180, 120, (tick, input, x) -> runAndTurn(tick, input));
                }
                compare(
                    "other_player", destination, CameraType.FIRST_PERSON, new Vec3(1.4, GROUND, 5.5), 170, 110,
                    (tick, input, x) -> helper.onServer(server -> moveOtherPlayer(server, tick, x, destination))
                );
                compare(
                    "thrown_item", destination, CameraType.FIRST_PERSON, new Vec3(1.4, GROUND, 3.5), 165, 45,
                    (tick, input, x) -> helper.onServer(server -> throwItem(server, tick, x, Items.DIAMOND_SWORD))
                );
                compare(
                    "particles", destination, CameraType.THIRD_PERSON_BACK, START, 180, 110,
                    (tick, input, x) -> {
                        runBackAndForth(tick, input, 110);
                        helper.context.runOnClient(client -> addParticles(client, tick, x));
                    }
                );
                compare(
                    "one_way_third_person", destination, CameraType.THIRD_PERSON_BACK, START, 180, 60,
                    (tick, input, x) -> walkForAWhile(tick, input)
                );
                compare(
                    "one_way_other_player", destination, CameraType.FIRST_PERSON, new Vec3(1.4, GROUND, 5.5), 170, 14,
                    (tick, input, x) -> helper.onServer(server -> moveOtherPlayer(server, tick, x, destination))
                );
                // the wall directly behind the destination should not stop or lift the player
                compare(
                    "one_way_diagonally", destination, CameraType.FIRST_PERSON, START, 145, 40,
                    (tick, input, x) -> walkForAWhile(tick, input)
                );
                compare(
                    "walk_diagonally", destination, CameraType.FIRST_PERSON, START, 145, 40,
                    (tick, input, x) -> walkForAWhile(tick, input)
                );
                // the light sources are only on one side
                compare(
                    "dark_run_back_and_forth", destination, CameraType.THIRD_PERSON_BACK, START, 180, 40,
                    (tick, input, x) -> runBackAndForth(tick, input, 40)
                );
                if (FabricLoader.getInstance().isModLoaded("lambdynlights")) {
                    // the only light source is moving
                    compare(
                        "dark_torch_run_back_and_forth", destination, CameraType.THIRD_PERSON_BACK, START, 180, 80,
                        (tick, input, x) -> {
                            if (tick == -1) {
                                helper.onServer(server -> holdTorch(server.getPlayerList().getPlayers().getFirst()));
                            }
                            runBackAndForth(tick, input, 80);
                        }
                    );
                    // the player takes the light to the other side
                    compare(
                        "dark_torch_one_way", destination, CameraType.FIRST_PERSON, START, 180, 50,
                        (tick, input, x) -> {
                            if (tick == -1) {
                                helper.onServer(server -> holdTorch(server.getPlayerList().getPlayers().getFirst()));
                            }
                            walkForAWhile(tick, input);
                        }
                    );
                    compare(
                        "dark_torch_other_player", destination, CameraType.FIRST_PERSON, new Vec3(1.4, GROUND, 5.5), 170, 80,
                        (tick, input, x) -> helper.onServer(server -> {
                            moveOtherPlayer(server, tick, x, destination);
                            if (tick <= 0) {
                                holdTorch(otherPlayer.player);
                            }
                        })
                    );
                    compare(
                        "dark_torch_thrown_item", destination, CameraType.FIRST_PERSON, new Vec3(1.4, GROUND, 3.5), 165, 45,
                        (tick, input, x) -> helper.onServer(server -> throwItem(server, tick, x, Items.TORCH))
                    );
                }
            }
            context.runOnClient(client -> {
                client.options.cloudStatus().set(CloudStatus.FANCY);
                client.options.particles().set(ParticleStatus.ALL);
                client.options.setCameraType(CameraType.FIRST_PERSON);
            });
            if (!errors.isEmpty()) {
                throw new AssertionError("The picture flickers:\n" + String.join("\n", errors));
            }
        }
        finally {
            FrameTime.framesPerTick = 0;
            FrameTime.partialTick = null;
            FrameTime.isLightingFlat = false;
        }
    }
    
    private static void runBackAndForth(int tick, TestInput input, int ticks) {
        if (tick < 0) return;
        int phase = tick % 36;
        if (phase == 0) {
            input.releaseKey(options -> options.keyDown);
            input.holdKey(options -> options.keySprint);
            input.holdKey(options -> options.keyUp);
        }
        if (phase == 15 || tick == ticks - 1) {
            input.releaseKey(options -> options.keyUp);
            input.releaseKey(options -> options.keySprint);
            input.holdKey(options -> options.keyDown);
        }
        if (tick == ticks - 1) input.releaseKey(options -> options.keyDown);
    }
    
    private void runAndTurn(int tick, TestInput input) {
        if (tick < 0) return;
        if (tick == 0) {
            input.holdKey(options -> options.keySprint);
            input.holdKey(options -> options.keyUp);
        }
        if (tick % 20 >= 15) {
            helper.context.runOnClient(client -> client.player.turn(180 / 5 / 0.15, 0));
        }
        if (tick == 119) {
            input.releaseKey(options -> options.keyUp);
            input.releaseKey(options -> options.keySprint);
        }
    }
    
    private static void holdTorch(ServerPlayer player) {
        ItemStack torch = new ItemStack(Items.TORCH);
        player.setItemInHand(InteractionHand.MAIN_HAND, torch);
        // the other player is not ticked
        player.level().getChunkSource().sendToTrackingPlayers(player, new ClientboundSetEquipmentPacket(
            player.getId(), List.of(Pair.of(EquipmentSlot.MAINHAND, torch))
        ));
    }
    
    /** Like a player that stands one block in front of the portal and drops it. */
    private static void throwItem(MinecraftServer server, int tick, int x, Item type) {
        if (tick == -1) {
            Entity oldItem = SeamlessnessTest.findServerEntity(server, ITEM_ID);
            if (oldItem != null) {
                oldItem.discard();
            }
        }
        if (tick == 2) {
            ItemEntity item = new ItemEntity(
                server.overworld(), x + 0.5, GROUND + 1.32, 1, new ItemStack(type)
            );
            item.setUUID(ITEM_ID);
            item.setPickUpDelay(1000);
            item.setDeltaMovement(0, 0.1, -0.2);
            server.overworld().addFreshEntity(item);
        }
    }
    
    /**
     * A cloud of particles around the portal and particles that fall while going through it.
     * They are emitted in front of the portal.
     */
    private static void addParticles(Minecraft client, int tick, int x) {
        if (tick < 0) {
            client.particleEngine.clearParticles();
            return;
        }
        ClientLevel level = ClientWorldLoader.getWorld(Level.OVERWORLD);
        Vec3 source = new Vec3(x + 0.5, GROUND + 1, 1);
        PortalParticles.withSource(level, source, () -> {
            if (tick == 0) {
                for (int i = 0; i < 60; i++) {
                    Vec3 offset = new Vec3(i % 6 * 0.5 - 1.25, i % 5 * 0.3 - 0.7, -1 - 1 + i / 30.0);
                    client.particleEngine.add(TestParticle.floating(level, source.add(offset), i % 3 == 0));
                }
            }
            if (tick % 3 == 0 && tick < 100) {
                Vec3 offset = new Vec3(tick * 0.37 % 3 - 1.5, 0.5, tick * 0.13 % 0.8 - 0.6);
                Vec3 velocity = new Vec3(tick * 0.17 % 0.2 - 0.1, 0.05, -0.1 - tick * 0.11 % 0.3);
                client.particleEngine.add(TestParticle.falling(level, source.add(offset), velocity));
            }
        });
    }
    
    /** The first step of an entity that starts to move doesn't always have the same length. */
    private static void alignWalkAnimation(Minecraft client) {
        if (SeamlessnessTest.findClientEntity(OtherPlayer.ID) instanceof LivingEntity entity) {
            entity.walkAnimation.stop();
            entity.walkAnimation.setSpeed(0.5F);
        }
    }
    
    /** It runs through the portal and back several times. */
    private void moveOtherPlayer(MinecraftServer server, int tick, int x, Destination destination) {
        if (otherPlayer == null) {
            otherPlayer = new OtherPlayer(server);
        }
        if (tick < 0) {
            otherPlayer.place(server.overworld(), new Vec3(x + 0.5, GROUND, otherPlayerZ(0)), 180);
            return;
        }
        if (tick == 0) {
            OtherPlayer.alignPackets(otherPlayer.player);
        }
        boolean hasPortal = !server.overworld().getEntitiesOfClass(
            Portal.class, new AABB(new BlockPos(x, GROUND + 9, 0)).inflate(1)
        ).isEmpty();
        double z = otherPlayerZ(tick);
        double lastZ = otherPlayerZ(tick - 1);
        Destination place = hasPortal && lastZ < 0 ? destination : ORIGIN;
        boolean isGoingBack = tick % 32 >= 16;
        otherPlayer.move(place.toWorld(x, new Vec3(0, 0, z)), (isGoingBack ? 0 : 180) + 90 * place.quarterTurns);
        if (hasPortal && lastZ < 0 != z < 0) {
            otherPlayer.cross(portal -> portal.getNormal().dot(
                SeamlessnessTest.Corridor.turn(new Vec3(0, 0, 1), place.quarterTurns)
            ) > 0 == lastZ >= 0);
        }
    }
    
    private static double otherPlayerZ(int tick) {
        int phase = Math.floorMod(tick, 32);
        return 2.1 - 0.28 * (phase < 16 ? phase : 32 - phase);
    }
    
    private static void walkForAWhile(int tick, TestInput input) {
        if (tick == 0) {
            input.holdKey(options -> options.keyUp);
        }
        if (tick == 25) {
            input.releaseKey(options -> options.keyUp);
        }
    }
    
    private void compare(
        String movementName, Destination destination, CameraType camera,
        Vec3 start, float yaw, int ticks, Movement movement
    ) {
        String name = movementName + "_" + destination.name;
        helper.scene(name, x -> {
            boolean isDark = movementName.startsWith("dark");
            boolean hasLamps = isDark && !movementName.contains("torch");
            helper.onServer(server -> {
                // the light is not updated correctly when the chunks are unloaded immediately
                setLoaded(server.overworld(), x, ORIGIN, true);
                setLoaded(server.getLevel(destination.dimension()), x, destination, true);
                buildSurroundings(server.overworld(), x, ORIGIN);
                buildSurroundings(server.getLevel(destination.dimension()), x, destination);
                if (isDark) {
                    buildRoof(server.overworld(), x, ORIGIN);
                    buildRoof(server.getLevel(destination.dimension()), x, destination);
                }
                if (hasLamps) {
                    setLamps(server.overworld(), x, ORIGIN, Blocks.SEA_LANTERN);
                }
            });
            // the walls keep the shading of the last rotated portal for some time
            helper.context.runOnClient(client -> ViewShading.reset());
            if (isDark) {
                helper.movePlayer(Level.OVERWORLD, x + start.x, start.y, start.z, yaw, 10);
                helper.context.waitFor(client ->
                    client.level.getBrightness(LightLayer.SKY, client.player.blockPosition().above()) == 0
                );
            }
            List<Frame> expected = recordRegularly(x, camera, start, yaw, ticks, movement);
            // the player should not go back through the portal
            helper.movePlayer(Level.OVERWORLD, x + start.x, start.y, start.z, yaw, 10);
            helper.onServer(server -> spawnPortal(
                // it's so wide that the camera cannot go around it
                server.overworld(), new Vec3(x + 0.5, GROUND + 10, 0), 40, 20,
                destination.dimension(), destination.toWorld(x, new Vec3(0, 10, 0)),
                portal -> {
                    if (destination.quarterTurns != 0) {
                        portal.setRotation(DQuaternion.rotationByDegrees(
                            new Vec3(0, 1, 0), -90 * destination.quarterTurns
                        ));
                    }
                    if (!movementName.contains("one_way")) {
                        PortalManipulation.completeBiWayBiFacedPortal(portal, p -> {}, p -> {}, Portal.ENTITY_TYPE);
                    }
                }
            ));
            helper.onServer(server -> {
                // the places behind the portals, which can't be seen
                buildWall(server.overworld(), x, ORIGIN, -1);
                buildWall(server.getLevel(destination.dimension()), x, destination, 0);
                if (hasLamps) {
                    setLamps(server.overworld(), x, ORIGIN, Blocks.CONCRETE.black());
                    setLamps(server.getLevel(destination.dimension()), x, destination, Blocks.SEA_LANTERN);
                }
            });
            List<Frame> actual = recordRegularly(x, camera, start, yaw, ticks, movement);
            // the interpolation doesn't always start at the same time
            // and the textures of the blocks are not turned with the portal
            boolean toleratesSmallShifts = destination.quarterTurns != 0 ||
                movementName.contains("other_player") || movementName.contains("thrown_item");
            compare(name, expected, actual, toleratesSmallShifts);
            helper.onServer(server -> {
                setLoaded(server.overworld(), x, ORIGIN, false);
                setLoaded(server.getLevel(destination.dimension()), x, destination, false);
                server.getPlayerList().getPlayers().forEach(player -> player.getInventory().clearContent());
                if (otherPlayer != null) {
                    server.getPlayerList().remove(otherPlayer.player);
                    otherPlayer = null;
                }
            });
        });
    }
    
    private static void setLoaded(ServerLevel level, int centerX, Destination place, boolean isLoaded) {
        ChunkPos center = ChunkPos.containing(place.toBlock(centerX, Vec3.ZERO));
        ChunkPos.rangeClosed(center, 3).forEach(pos -> level.setChunkForced(pos.x(), pos.z(), isLoaded));
    }
    
    /** The pattern makes the parts of the picture different. */
    private static void buildSurroundings(ServerLevel level, int centerX, Destination place) {
        Block[] floors = {Blocks.CONCRETE.lime(), Blocks.CONCRETE.white(), Blocks.CONCRETE.blue(), Blocks.CONCRETE.gray()};
        Block[] pillars = {Blocks.CONCRETE.yellow(), Blocks.CONCRETE.cyan(), Blocks.CONCRETE.orange(), Blocks.GLASS};
        for (int x = -20; x <= 20; x++) {
            for (int z = -20; z < 20; z++) {
                BlockPos ground = place.toBlock(centerX, new Vec3(x, 0.5, z + 0.5));
                Block floor = floors[Math.floorMod(Math.floorDiv(x, 2) * 3 + Math.floorDiv(z, 2), 4)];
                level.setBlockAndUpdate(ground.below(), floor.defaultBlockState());
                int height = 0;
                if (Math.abs(x) == 20 || z == -20 || z == 19) {
                    // fewer chunks are loaded through portals, so the horizon should not be visible
                    height = 12;
                }
                else if (Math.floorMod(x, 5) == 3 && Math.floorMod(z, 5) == 2) {
                    height = 1 + Math.floorMod(x * 7 + z * 3, 5);
                }
                for (int y = 0; y < height; y++) {
                    Block block = height == 12 ? Blocks.CONCRETE.pink() : pillars[Math.floorMod(x + z + y, 4)];
                    level.setBlockAndUpdate(ground.above(y), block.defaultBlockState());
                }
            }
        }
    }
    
    private static void buildRoof(ServerLevel level, int centerX, Destination place) {
        for (int x = -20; x <= 20; x++) {
            for (int z = -20; z < 20; z++) {
                level.setBlockAndUpdate(
                    place.toBlock(centerX, new Vec3(x, 12.5, z + 0.5)), Blocks.CONCRETE.pink().defaultBlockState()
                );
            }
        }
    }
    
    /** The lamps are behind the portal. */
    private static void setLamps(ServerLevel level, int centerX, Destination place, Block block) {
        for (Vec3 pos : List.of(new Vec3(-3, 0.5, -3.5), new Vec3(6, 3.5, -1.5))) {
            level.setBlockAndUpdate(place.toBlock(centerX, pos), block.defaultBlockState());
        }
    }
    
    private static void buildWall(ServerLevel level, int centerX, Destination place, int z) {
        for (int x = -19; x <= 19; x++) {
            for (int y = 0; y < 12; y++) {
                level.setBlockAndUpdate(
                    place.toBlock(centerX, new Vec3(x, y + 0.5, z + 0.5)), Blocks.CONCRETE.red().defaultBlockState()
                );
            }
        }
    }
    
    /**
     * The packets with the position of the other player sometimes arrive one tick later, also without portal.
     * Try again in this case. It fails if it always happens.
     */
    private List<Frame> recordRegularly(
        int x, CameraType camera, Vec3 start, float yaw, int ticks, Movement movement
    ) {
        for (int i = 0; ; i++) {
            List<Frame> frames = record(x, camera, start, yaw, ticks, movement);
            if (!hasIrregularStep || i == 2) {
                return frames;
            }
            LOGGER.info("The other player walked irregularly. Trying again");
        }
    }
    
    private void checkStep(Minecraft client, int tick) {
        // it moves with a constant speed when it did not just turn around
        if (tick % 16 >= 8 && SeamlessnessTest.findClientEntity(OtherPlayer.ID) instanceof LivingEntity entity) {
            double distance = entity.position().distanceTo(new Vec3(entity.xo, entity.yo, entity.zo));
            hasIrregularStep |= Math.abs(distance - 0.28) > 0.03;
        }
    }
    
    private List<Frame> record(
        int x, CameraType camera, Vec3 start, float yaw, int ticks, Movement movement
    ) {
        ClientGameTestContext context = helper.context;
        helper.movePlayer(Level.OVERWORLD, x + start.x, start.y, start.z, yaw, 10);
        context.runOnClient(client -> client.options.setCameraType(camera));
        helper.waitForRendering();
        movement.run(-1, context.getInput(), x);
        FrameTime.createdItems = 0;
        hasIrregularStep = false;
        context.waitTicks(20);
        context.runOnClient(client -> {
            SeamlessnessTest.resetAnimations(client.player);
            Entity other = SeamlessnessTest.findClientEntity(OtherPlayer.ID);
            if (other != null) {
                SeamlessnessTest.resetAnimations(other);
            }
            client.gui.hud.vignetteBrightness = 1;
            client.gui.hud.getChat().clearMessages(false);
            // the name of the item that was selected
            ((HudAccessor) client.gui.hud).ip_setToolHighlightTimer(0);
        });
        FrameTime.framesPerTick = FRAMES_PER_TICK;
        context.waitTicks(3);
        List<CompletableFuture<Frame>> frames = new ArrayList<>();
        FrameTime.frameListener = frame -> frames.add(capture());
        for (int tick = 0; tick < ticks; tick++) {
            movement.run(tick, context.getInput(), x);
            // the portal is crossed at different times between two frames
            FrameTime.frameOffset = tick * 0.37F % 1;
            int currentTick = tick;
            context.runOnClient(client -> checkStep(client, currentTick));
            if (tick == 5) {
                context.runOnClient(SmoothnessTest::alignWalkAnimation);
            }
            context.waitTick();
            if (Boolean.getBoolean("immptl.test.trace")) {
                context.runOnClient(client -> LOGGER.info(
                    "tick {}: {} {} {} {}", currentTick, client.player.position(), client.player.getDeltaMovement(),
                    client.player.horizontalCollision, client.player.isSprinting()
                ));
            }
        }
        FrameTime.frameListener = null;
        FrameTime.createdItems = -1;
        FrameTime.framesPerTick = 0;
        FrameTime.partialTick = null;
        while (!context.computeOnClient(client -> frames.stream().allMatch(CompletableFuture::isDone))) {
            context.waitTick();
        }
        return frames.stream().map(CompletableFuture::join).toList();
    }
    
    private static CompletableFuture<Frame> capture() {
        CompletableFuture<Frame> result = new CompletableFuture<>();
        Minecraft client = Minecraft.getInstance();
        double z = client.player.getEyePosition(FrameTime.partialTick).z;
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            int width = image.getWidth();
            int height = image.getHeight();
            int[] pixels;
            try (image) {
                pixels = image.getPixels();
            }
            CompletableFuture.runAsync(() -> result.complete(new Frame(compress(pixels), width, height, z)));
        });
        return result;
    }
    
    private static byte[] compress(int[] pixels) {
        ByteBuffer buffer = ByteBuffer.allocate(pixels.length * 4);
        buffer.asIntBuffer().put(pixels);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Deflater deflater = new Deflater(Deflater.BEST_SPEED)) {
            deflater.setInput(buffer.array());
            deflater.finish();
            byte[] part = new byte[1 << 16];
            while (!deflater.finished()) {
                output.write(part, 0, deflater.deflate(part));
            }
        }
        return output.toByteArray();
    }
    
    private static int[] getPixels(Frame frame) {
        byte[] bytes = new byte[frame.width * frame.height * 4];
        try (Inflater inflater = new Inflater()) {
            inflater.setInput(frame.picture);
            int position = 0;
            while (position < bytes.length) {
                position += inflater.inflate(bytes, position, bytes.length - position);
            }
        }
        catch (DataFormatException e) {
            throw new IllegalStateException(e);
        }
        int[] pixels = new int[bytes.length / 4];
        ByteBuffer.wrap(bytes).asIntBuffer().get(pixels);
        return pixels;
    }
    
    private void compare(String name, List<Frame> expected, List<Frame> actual, boolean toleratesSmallShifts) {
        if (expected.size() != actual.size()) {
            errors.add("%s: %s frames instead of %s".formatted(name, actual.size(), expected.size()));
            return;
        }
        StringBuilder differentFrames = new StringBuilder();
        int number = 0;
        double worst = 0;
        int worstFrame = 0;
        // other entities don't always begin to move at exactly the same time
        int firstFrame = name.contains("other_player") || name.contains("thrown_item") ? 6 * FRAMES_PER_TICK : 0;
        double[] differences = new double[expected.size()];
        for (int i = firstFrame; i < expected.size(); i++) {
            differences[i] = toleratesSmallShifts ?
                getDifferenceWithoutSmallShifts(expected.get(i), actual.get(i)) :
                SeamlessnessTest.getDifference(getPixels(expected.get(i)), getPixels(actual.get(i)));
        }
        // the moving light in the view of a portal is sometimes brighter by one step than the light of the sections
        double limit = name.contains("torch") ? 0.002 : 0.001;
        // the sections that a moving light changes are built in other threads, sometimes one or two frames later.
        // the legs of other players sometimes differ by a few pixels in one frame.
        int maxToleratedFrames = name.contains("torch") ? 2 : name.contains("other_player") ? 1 : 0;
        double toleratedDifference = name.contains("torch") ? 0.02 : 0.01;
        for (int i = firstFrame; i < expected.size(); i++) {
            double difference = differences[i];
            int start = i;
            while (start >= 0 && differences[start] > limit) {
                start--;
            }
            int end = i;
            while (end < differences.length && differences[end] > limit) {
                end++;
            }
            if (difference > limit && difference < toleratedDifference && end - start - 1 <= maxToleratedFrames) {
                LOGGER.info("{}: tolerated {} % in frame {}", name, difference * 100, i);
                difference = 0;
            }
            if (difference > limit) {
                number++;
                if (number <= 400) {
                    differentFrames.append(" %s.%s(z=%.3f/%.3f):%.2f%%".formatted(
                        i / FRAMES_PER_TICK, i % FRAMES_PER_TICK, expected.get(i).z, actual.get(i).z, difference * 100
                    ));
                }
            }
            String frameName = "%s.%s".formatted(i / FRAMES_PER_TICK, i % FRAMES_PER_TICK);
            if (SAVED_FRAMES.contains(frameName)) {
                save(name + "_at_" + frameName + "_expected", expected.get(i));
                save(name + "_at_" + frameName + "_actual", actual.get(i));
            }
            if (difference > worst) {
                worst = difference;
                worstFrame = i;
            }
        }
        LOGGER.info("{}: {} of {} frames are different, at most {} %", name, number, expected.size(), worst * 100);
        if (number > 0) {
            errors.add("%s: %s different frames:%s".formatted(name, number, differentFrames));
            LOGGER.error(errors.getLast());
            save(name + "_expected", expected.get(worstFrame));
            save(name + "_actual", actual.get(worstFrame));
        }
    }
    
    /** The ratio of the pixels that look different from all pixels near them. */
    private static double getDifferenceWithoutSmallShifts(Frame expectedFrame, Frame actualFrame) {
        int radius = 7;
        int width = expectedFrame.width;
        int height = expectedFrame.height;
        int[] expected = getPixels(expectedFrame);
        int[] actual = getPixels(actualFrame);
        int number = 0;
        for (int i = 0; i < actual.length; i++) {
            if (actual[i] != expected[i] && !(
                hasSimilarPixel(expected, i, actual[i], radius, width, height) &&
                    hasSimilarPixel(actual, i, expected[i], radius, width, height)
            )) {
                number++;
            }
        }
        return (double) number / actual.length;
    }
    
    private static boolean hasSimilarPixel(int[] pixels, int index, int color, int radius, int width, int height) {
        int centerX = index % width;
        int centerY = index / width;
        for (int y = Math.max(0, centerY - radius); y <= Math.min(height - 1, centerY + radius); y++) {
            for (int x = Math.max(0, centerX - radius); x <= Math.min(width - 1, centerX + radius); x++) {
                int other = pixels[y * width + x];
                if (Math.abs((color >> 16 & 255) - (other >> 16 & 255)) <= 24 &&
                    Math.abs((color >> 8 & 255) - (other >> 8 & 255)) <= 24 &&
                    Math.abs((color & 255) - (other & 255)) <= 24
                ) {
                    return true;
                }
            }
        }
        return false;
    }
    
    private static void save(String name, Frame frame) {
        Path path = FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve("smooth_" + name + ".png");
        int[] pixels = getPixels(frame);
        try (NativeImage image = new NativeImage(frame.width, frame.height, false)) {
            for (int i = 0; i < pixels.length; i++) {
                image.setPixel(i % frame.width, i / frame.width, pixels[i]);
            }
            Files.createDirectories(path.getParent());
            image.writeToFile(path);
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
