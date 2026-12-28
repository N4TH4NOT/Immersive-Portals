package qouteall.imm_ptl.test.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.test.mixin.ClientAvatarStateAccessor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Does the same movements in a normal corridor and in a corridor that is divided by a portal.
 * The player should not be able to notice any difference, so all pictures and values must be the same.
 */
public class SeamlessnessTest implements FabricClientGameTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    private static final int PORTAL_Z = -4;
    /** The distance between the two parts of the corridor that is divided by the portal */
    private static final int PART_DISTANCE = 100;
    
    private record Frame(Map<String, Double> values, int[] pixels, int width) {}
    
    private record Recording(List<Frame> frames) {}
    
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            List<String> errors = new ArrayList<>();
            for (CameraType camera : CameraType.values()) {
                String name = camera.name().toLowerCase();
                compare(helper, errors, name + "_walk", camera, 180, 0, tick -> {
                    if (tick == 0) context.getInput().holdKey(options -> options.keyUp);
                    if (tick == 34) context.getInput().releaseKey(options -> options.keyUp);
                }, 45);
                compare(helper, errors, name + "_look_aside", camera, 235, 20, tick -> {
                    if (tick == 0) {
                        context.getInput().holdKey(options -> options.keyUp);
                        context.getInput().holdKey(options -> options.keyLeft);
                    }
                    if (tick == 34) {
                        context.getInput().releaseKey(options -> options.keyUp);
                        context.getInput().releaseKey(options -> options.keyLeft);
                    }
                }, 40);
            }
            compare(helper, errors, "sprint_jump", CameraType.FIRST_PERSON, 180, 10, tick -> {
                if (tick == 0) {
                    context.getInput().holdKey(options -> options.keySprint);
                    context.getInput().holdKey(options -> options.keyUp);
                    context.getInput().holdKey(options -> options.keyJump);
                }
                if (tick == 30) {
                    context.getInput().releaseKey(options -> options.keySprint);
                    context.getInput().releaseKey(options -> options.keyUp);
                    context.getInput().releaseKey(options -> options.keyJump);
                }
            }, 40);
            if (!errors.isEmpty()) {
                throw new AssertionError("The portal is noticeable:\n" + String.join("\n", errors));
            }
        }
    }
    
    private static void compare(
        SceneHelper helper, List<String> errors, String name,
        CameraType camera, float yaw, float pitch, IntConsumer input, int ticks
    ) {
        helper.scene(name, x -> {
            helper.onServer(server -> {
                ServerLevel level = server.overworld();
                buildCorridor(level, x, 9, -24);
                buildCorridor(level, x + 50, 9, PORTAL_Z);
                buildWrongPart(level, x + 50, PORTAL_Z - 1, -24);
                buildCorridor(level, x + 50 + PART_DISTANCE, PORTAL_Z - 1, -24);
                buildWrongPart(level, x + 50 + PART_DISTANCE, 9, PORTAL_Z);
                spawnPortal(
                    level, new Vec3(x + 50.5, GROUND + 1.5, PORTAL_Z), 3, 3,
                    level.dimension(), new Vec3(x + 50.5 + PART_DISTANCE, GROUND + 1.5, PORTAL_Z),
                    p -> PortalManipulation.completeBiWayPortal(p, Portal.ENTITY_TYPE)
                );
            });
            Recording expected = record(helper, x, camera, yaw, pitch, input, ticks);
            Recording actual = record(helper, x + 50, camera, yaw, pitch, input, ticks);
            int errorNumber = errors.size();
            compare(name, expected, actual, errors);
            errors.subList(errorNumber, errors.size()).forEach(LOGGER::error);
        });
    }
    
    /** A corridor with a pattern that depends on z. It's completely closed, so the sky is not visible. */
    private static void buildCorridor(ServerLevel level, int x, int fromZ, int toZ) {
        Block[] floors = {Blocks.CONCRETE.lime(), Blocks.CONCRETE.white(), Blocks.CONCRETE.blue()};
        Block[] walls = {Blocks.CONCRETE.yellow(), Blocks.CONCRETE.cyan(), Blocks.CONCRETE.lightGray(), Blocks.CONCRETE.black()};
        for (int z = fromZ; z >= toZ; z--) {
            fill(level, new BlockPos(x - 2, GROUND, z), new BlockPos(x + 2, GROUND + 3, z), walls[Math.floorMod(z, 4)]);
            fill(level, new BlockPos(x - 2, GROUND - 1, z), new BlockPos(x + 2, GROUND - 1, z), floors[Math.floorMod(z, 3)]);
            fill(level, new BlockPos(x - 1, GROUND, z), new BlockPos(x + 1, GROUND + 2, z), Blocks.AIR);
            level.setBlockAndUpdate(new BlockPos(x, GROUND + 3, z), Blocks.SEA_LANTERN.defaultBlockState());
        }
        closeEnds(level, x, fromZ, toZ);
    }
    
    /** The part of the corridor that nobody should see. It has the same light. */
    private static void buildWrongPart(ServerLevel level, int x, int fromZ, int toZ) {
        fill(level, new BlockPos(x - 2, GROUND - 1, toZ), new BlockPos(x + 2, GROUND + 3, fromZ), Blocks.CONCRETE.red());
        fill(level, new BlockPos(x - 1, GROUND, toZ), new BlockPos(x + 1, GROUND + 2, fromZ), Blocks.AIR);
        fill(level, new BlockPos(x, GROUND + 3, toZ), new BlockPos(x, GROUND + 3, fromZ), Blocks.SEA_LANTERN);
        closeEnds(level, x, fromZ, toZ);
    }
    
    private static void closeEnds(ServerLevel level, int x, int fromZ, int toZ) {
        for (int z : new int[]{fromZ, toZ}) {
            if (z != PORTAL_Z && z != PORTAL_Z - 1) {
                fill(level, new BlockPos(x - 1, GROUND, z), new BlockPos(x + 1, GROUND + 2, z), Blocks.CONCRETE.purple());
            }
        }
    }
    
    private static Recording record(
        SceneHelper helper, int x, CameraType camera, float yaw, float pitch, IntConsumer input, int ticks
    ) {
        ClientGameTestContext context = helper.context;
        helper.movePlayer(x + 0.5, GROUND, -0.5, yaw, pitch);
        context.runOnClient(client -> client.options.setCameraType(camera));
        helper.waitForRendering();
        context.runOnClient(client -> {
            LocalPlayer player = client.player;
            // the arms move slightly according to the age
            player.tickCount = 1000;
            player.yBodyRot = player.yBodyRotO = yaw;
            player.setYHeadRot(yaw);
            player.yHeadRotO = yaw;
            player.walkAnimation.stop();
            // the phase of the view bobbing
            ClientAvatarStateAccessor avatarState = (ClientAvatarStateAccessor) player.avatarState();
            avatarState.ip_setWalkDist(0);
            avatarState.ip_setWalkDistO(0);
            // it changes slowly, depending on the light at the player
            client.gui.hud.vignetteBrightness = 1;
        });
        FrameTime.partialTick = 0F;
        context.waitTicks(2);
        
        List<Map<String, Double>> values = new ArrayList<>();
        List<CompletableFuture<int[]>> pictures = new ArrayList<>();
        int[] width = new int[1];
        for (int tick = 0; tick < ticks; tick++) {
            input.accept(tick);
            // the portal is crossed at different times between the ticks
            FrameTime.partialTick = tick * 0.37F % 1;
            context.waitTick();
            context.runOnClient(client -> {
                values.add(getValues(client, x));
                CompletableFuture<int[]> picture = new CompletableFuture<>();
                Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                    try (image) {
                        width[0] = image.getWidth();
                        picture.complete(image.getPixels());
                    }
                });
                pictures.add(picture);
            });
        }
        FrameTime.partialTick = null;
        while (!pictures.stream().allMatch(CompletableFuture::isDone)) {
            context.waitTick();
        }
        context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
        
        List<Frame> frames = new ArrayList<>();
        for (int i = 0; i < ticks; i++) {
            frames.add(new Frame(values.get(i), pictures.get(i).join(), width[0]));
        }
        return new Recording(frames);
    }
    
    private static Map<String, Double> getValues(Minecraft client, int startX) {
        LocalPlayer player = client.player;
        Camera camera = client.gameRenderer.mainCamera();
        // both parts of the corridor count as the same place
        double offset = player.getX() > startX + PART_DISTANCE / 2 ? startX + PART_DISTANCE : startX;
        double cameraOffset = camera.position().x > startX + PART_DISTANCE / 2 ? startX + PART_DISTANCE : startX;
        Map<String, Double> values = new LinkedHashMap<>();
        values.put("partialTick", (double) client.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        values.put("x", player.getX() - offset);
        values.put("y", player.getY());
        values.put("z", player.getZ());
        values.put("xo", player.xo - offset);
        values.put("yo", player.yo);
        values.put("zo", player.zo);
        values.put("velocityX", player.getDeltaMovement().x);
        values.put("velocityY", player.getDeltaMovement().y);
        values.put("velocityZ", player.getDeltaMovement().z);
        values.put("yaw", (double) player.getYRot());
        values.put("yawO", (double) player.yRotO);
        values.put("pitch", (double) player.getXRot());
        values.put("bodyYaw", (double) player.yBodyRot);
        values.put("bodyYawO", (double) player.yBodyRotO);
        values.put("headYaw", (double) player.yHeadRot);
        values.put("handYaw", (double) player.yBob);
        values.put("handPitch", (double) player.xBob);
        values.put("walkPosition", (double) player.walkAnimation.position());
        values.put("walkSpeed", (double) player.walkAnimation.speed());
        values.put("age", (double) player.tickCount);
        values.put("onGround", player.onGround() ? 1.0 : 0.0);
        values.put("sprinting", player.isSprinting() ? 1.0 : 0.0);
        values.put("fallDistance", player.fallDistance);
        values.put("cameraX", camera.position().x - cameraOffset);
        values.put("cameraY", camera.position().y);
        values.put("cameraZ", camera.position().z);
        values.put("cameraYaw", (double) camera.yRot());
        values.put("cameraPitch", (double) camera.xRot());
        return values;
    }
    
    private static void compare(
        String name, Recording expected, Recording actual, List<String> errors
    ) {
        Map<String, String> valueErrors = new LinkedHashMap<>();
        double worst = 0;
        int worstFrame = 0;
        StringBuilder pictureErrors = new StringBuilder();
        for (int i = 0; i < expected.frames.size(); i++) {
            Frame expectedFrame = expected.frames.get(i);
            Frame actualFrame = actual.frames.get(i);
            for (String key : expectedFrame.values.keySet()) {
                double expectedValue = expectedFrame.values.get(key);
                double actualValue = actualFrame.values.get(key);
                if (Math.abs(expectedValue - actualValue) > 0.0002) {
                    valueErrors.putIfAbsent(key, "%s at tick %s z=%.3f: expected %.4f but found %.4f".formatted(
                        key, i, actualFrame.values.get("z"), expectedValue, actualValue
                    ));
                }
            }
            double difference = getDifference(expectedFrame, actualFrame);
            if (difference > 0.0005) {
                pictureErrors.append(" %s(z=%.2f):%.2f%%".formatted(i, actualFrame.values.get("z"), difference * 100));
            }
            if (difference > worst) {
                worst = difference;
                worstFrame = i;
            }
        }
        valueErrors.values().forEach(error -> errors.add(name + ": " + error));
        if (!pictureErrors.isEmpty()) {
            errors.add(name + ": different pixels:" + pictureErrors);
            save(name + "_expected", expected.frames.get(worstFrame));
            save(name + "_actual", actual.frames.get(worstFrame));
        }
    }
    
    /** The ratio of pixels that look different. */
    private static double getDifference(Frame expected, Frame actual) {
        int number = 0;
        for (int i = 0; i < expected.pixels.length; i++) {
            int a = expected.pixels[i];
            int b = actual.pixels[i];
            int difference = Math.max(
                Math.abs((a >> 16 & 255) - (b >> 16 & 255)),
                Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255)))
            );
            if (difference > 12) {
                number++;
            }
        }
        return (double) number / expected.pixels.length;
    }
    
    private static void save(String name, Frame frame) {
        Path path = FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve("seamless_" + name + ".png");
        int height = frame.pixels.length / frame.width;
        try (NativeImage image = new NativeImage(frame.width, height, false)) {
            for (int i = 0; i < frame.pixels.length; i++) {
                image.setPixel(i % frame.width, i / frame.width, frame.pixels[i]);
            }
            Files.createDirectories(path.getParent());
            image.writeToFile(path);
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
