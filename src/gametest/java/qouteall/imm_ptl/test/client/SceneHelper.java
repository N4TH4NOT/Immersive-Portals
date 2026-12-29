package qouteall.imm_ptl.test.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.Portal;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/**
 * A flat world with helper methods for building scenes and checking the rendered image.
 */
public class SceneHelper implements AutoCloseable {
    /** The y coordinate above the ground of the flat world. */
    public static final int GROUND = -60;
    
    private static int screenshotNumber = 0;
    
    /** Selects scenes by name. */
    private static final Pattern SCENES = Pattern.compile(System.getProperty("immptl.test.scenes", ""));
    
    public final ClientGameTestContext context;
    public TestServerContext server;
    public TestServerConnection connection;
    
    // one of them is null
    private TestSingleplayerContext singleplayer;
    private TestDedicatedServerContext dedicatedServer;
    
    private int sceneCount = 0;
    
    private final String testName = StackWalker.getInstance().walk(frames -> frames
        .map(StackWalker.StackFrame::getClassName).filter(name -> !name.equals(SceneHelper.class.getName()))
        .findFirst().map(name -> name.substring(name.lastIndexOf('.') + 1)).orElse("")
    );
    
    public SceneHelper(ClientGameTestContext context) {
        this(context, false, false);
    }
    
    public SceneHelper(ClientGameTestContext context, boolean isDedicatedServer, boolean generatesStructures) {
        this.context = context;
        if (isDedicatedServer) {
            Properties properties = new Properties();
            properties.setProperty("online-mode", "false");
            properties.setProperty("server-port", "25571");
            properties.setProperty("view-distance", "5");
            dedicatedServer = context.worldBuilder().createServer(properties);
            server = dedicatedServer;
            connection = dedicatedServer.connect();
        }
        else {
            setSingleplayer(
                context.worldBuilder().adjustSettings(settings -> {
                    settings.setAllowCommands(true);
                    settings.setGenerateStructures(generatesStructures);
                }).create()
            );
        }
        checkGraphicsBackend();
        command("time set noon");
        command("gamerule send_command_feedback false");
        command("gamemode creative @a");
    }
    
    /** Minecraft uses another graphics backend when the requested one is not available. */
    private void checkGraphicsBackend() {
        String expected = System.getProperty("immptl.test.backend");
        String actual = context.computeOnClient(client -> RenderSystem.getDevice().getDeviceInfo().backendName());
        if (expected != null && !expected.equalsIgnoreCase(actual)) {
            throw new AssertionError("Expected the graphics backend %s but %s is used".formatted(expected, actual));
        }
    }
    
    private void setSingleplayer(TestSingleplayerContext newSingleplayer) {
        singleplayer = newSingleplayer;
        server = singleplayer.getServer();
        connection = singleplayer.getConnection();
    }
    
    /** Closes the singleplayer world, runs the action with the world folder and opens the world again. */
    public void reopen(Consumer<Path> action) {
        TestWorldSave worldSave = singleplayer.getWorldSave();
        singleplayer.close();
        action.accept(worldSave.getSaveDirectory());
        setSingleplayer(worldSave.open());
    }
    
    /** Leaves the dedicated server and joins it again. */
    public void reconnect() {
        ((TestDedicatedServerConnection) connection).close();
        connection = dedicatedServer.connect();
    }
    
    /** Runs a command as the server console. */
    public void command(String command) {
        server.runCommand(command);
    }
    
    /** Runs a command as the player with full permission. It throws when the command fails. */
    public void playerCommand(String command) {
        onServer(server -> {
            List<String> errors = new ArrayList<>();
            CommandSourceStack source = server.getPlayerList().getPlayers().getFirst().createCommandSourceStack()
                .withPermission(LevelBasedPermissionSet.OWNER)
                .withSource(new CommandSource() {
                    @Override
                    public void sendSystemMessage(Component message) {
                        TextColor color = message.getStyle().getColor();
                        if (color != null && color.equals(TextColor.fromLegacyFormat(ChatFormatting.RED))
                            || message.getString().startsWith("You are not pointing to")
                        ) {
                            errors.add(message.getString());
                        }
                    }
                    
                    @Override
                    public boolean acceptsSuccess() {
                        return true;
                    }
                    
                    @Override
                    public boolean acceptsFailure() {
                        return true;
                    }
                    
                    @Override
                    public boolean shouldInformAdmins() {
                        return false;
                    }
                });
            server.getCommands().performPrefixedCommand(source, command);
            if (!errors.isEmpty()) {
                throw new AssertionError("The command \"%s\" failed: %s".formatted(command, errors));
            }
        });
    }
    
    public void onServer(Consumer<MinecraftServer> action) {
        server.runOnServer(action::accept);
    }
    
    /** Moves the player. The yaw 180 looks to negative z. */
    public void movePlayer(double x, double y, double z, float yaw, float pitch) {
        command("tp @a[name=!other_player] %s %s %s %s %s".formatted(x, y, z, yaw, pitch));
        connection.waitForClientboundPackets();
    }
    
    public void movePlayer(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
        command("execute in %s run tp @a[name=!other_player] %s %s %s %s %s".formatted(dimension.identifier(), x, y, z, yaw, pitch));
        // it should always come from the same place, and it should not push the player
        command("execute in %s run tp @a[name=other_player] %s %s %s".formatted(dimension.identifier(), x, y + 30, z));
        connection.waitForClientboundPackets();
    }
    
    /**
     * Waits until the chunks of all visible dimensions are loaded and compiled.
     * Fabric's waiting methods only know the current dimension and the chunk storage of vanilla.
     */
    /** Makes the player look at a point in its dimension. */
    public void lookAt(Vec3 target) {
        Vec3 offset = context.computeOnClient(client -> target.subtract(client.player.getEyePosition()));
        double yaw = Math.toDegrees(Math.atan2(-offset.x, offset.z));
        double pitch = -Math.toDegrees(Math.atan2(offset.y, offset.horizontalDistance()));
        context.getInput().lookAt((float) yaw, (float) pitch);
    }
    
    public void waitForRendering() {
        // the messages would cover the scene
        context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
        // the server updates the visible chunks every 13 ticks
        context.waitTicks(30);
        for (int i = 0; ; i++) {
            if (getPendingChunkNum() == 0 && context.computeOnClient(SceneHelper::isRenderingComplete)) {
                break;
            }
            if (i >= 60) {
                throw new AssertionError("Chunks are not loaded and rendered in time. Pending: " + getPendingChunkNum());
            }
            context.waitTicks(10);
        }
        context.waitTicks(10);
    }
    
    private long getPendingChunkNum() {
        return server.computeOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            return ImmPtlChunkTracking.getPlayerInfo(player).distanceToPendingChunks.stream()
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(record -> record.isValid && !record.isLoadedToPlayer)
                .count();
        });
    }
    
    private static boolean isRenderingComplete(Minecraft client) {
        return ClientWorldLoader.getClientWorlds().stream().allMatch(
            level -> ClientWorldLoader.getWorldRenderer(level.dimension()).hasRenderedAllSections()
        );
    }
    
    /**
     * Runs a scene if it's selected by the system property "immptl.test.scenes".
     * The scenes are far from each other. The argument is the x coordinate of the scene.
     */
    public void scene(String name, IntConsumer scene) {
        int x = 1000 * sceneCount;
        sceneCount++;
        if (SCENES.matcher(name).find()) {
            // shows what is being tested, because several clients can run at the same time
            context.runOnClient(client -> client.getWindow().setTitle(testName + " - " + name));
            scene.accept(x);
        }
    }
    
    /**
     * Walks forward for 40 ticks.
     * The wall behind the portal must always be in the center of the image.
     */
    public void walkThroughPortal(String name, double wallHue) {
        int startTime = context.computeOnClient(client -> client.player.tickCount);
        context.getInput().holdKey(options -> options.keyUp);
        // The number of ticks that a screenshot takes depends on the speed of the machine.
        for (int i = 0; context.computeOnClient(client -> client.player.tickCount) < startTime + 40; i++) {
            context.waitTick();
            checkHue(screenshot("walk_%s_%s".formatted(name, i)), 0.5, 0.45, wallHue, "the wall behind the portal");
        }
        context.getInput().releaseKey(options -> options.keyUp);
        context.waitTicks(10);
        checkHue(screenshot("walk_%s_end".formatted(name)), 0.5, 0.45, wallHue, "the wall behind the portal");
    }
    
    /** Creates a portal to a room in the Nether. The room has a blue wall and contains an armor stand. */
    public void makePortalToNetherRoom(int x) {
        command("execute in minecraft:the_nether run kill @e[type=armor_stand]");
        onServer(server -> {
            ServerLevel nether = server.getLevel(Level.NETHER);
            // keep the lava out
            fill(nether, new BlockPos(x - 5, 99, -13), new BlockPos(x + 5, 107, 5), Blocks.BARRIER);
            fill(nether, new BlockPos(x - 4, 100, -12), new BlockPos(x + 4, 106, 4), Blocks.AIR);
            fill(nether, new BlockPos(x - 4, 99, -12), new BlockPos(x + 4, 99, 4), Blocks.GLOWSTONE);
            fill(nether, new BlockPos(x - 4, 100, -12), new BlockPos(x + 4, 106, -12), Blocks.CONCRETE.blue());
            spawnPortal(
                server.overworld(), new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3,
                Level.NETHER, new Vec3(x + 0.5, 101.5, -4), p -> {}
            );
        });
        command("execute in minecraft:the_nether run summon armor_stand %s 100 -8".formatted(x - 1.0));
    }
    
    /**
     * Checks the position on both client and server.
     * @param tolerance for the x coordinate
     */
    private static String describeSurroundings(Player player) {
        return "entities: %s blocks: %s velocity: %s".formatted(
            player.level().getEntities(player, player.getBoundingBox().inflate(2)),
            player.level().getBlockStates(player.getBoundingBox().inflate(1))
                .map(state -> state.getBlock().getDescriptionId()).distinct().toList(),
            player.getDeltaMovement()
        );
    }
    
    public void expectPlayer(ResourceKey<Level> dimension, double x, double y, double tolerance) {
        Vec3 clientPos = context.computeOnClient(client -> {
            LocalPlayer player = client.player;
            if (player.level().dimension() != dimension || client.level != player.level()) {
                throw new AssertionError("The client player is in " + player.level().dimension());
            }
            return player.position();
        });
        Vec3 serverPos = server.computeOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            if (player.level().dimension() != dimension) {
                throw new AssertionError("The server player is in " + player.level().dimension());
            }
            return player.position();
        });
        if (clientPos.distanceTo(serverPos) > 0.5) {
            throw new AssertionError("The player position is not synchronized: %s %s".formatted(clientPos, serverPos));
        }
        if (Math.abs(clientPos.x - x) > tolerance || Math.abs(clientPos.y - y) > 0.1) {
            throw new AssertionError("The player is in the wrong place: %s. On client: %s On server: %s".formatted(
                clientPos,
                context.computeOnClient(client -> describeSurroundings(client.player)),
                server.computeOnServer(server -> describeSurroundings(server.getPlayerList().getPlayers().getFirst()))
            ));
        }
    }
    
    public BufferedImage screenshot(String name) {
        return takeScreenshot(context, name);
    }
    
    /**
     * Saves the last frame that was displayed to the player.
     * {@link ClientGameTestContext#takeScreenshot(String)} renders an additional frame,
     * without the things that the mod does before every frame, such as teleporting the player.
     */
    public static BufferedImage takeScreenshot(ClientGameTestContext context, String name) {
        Path path = FabricLoader.getInstance().getGameDir()
            .resolve("screenshots").resolve("%04d_%s.png".formatted(screenshotNumber++, name));
        CompletableFuture<Void> future = context.computeOnClient(client -> {
            CompletableFuture<Void> result = new CompletableFuture<>();
            Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                try (image) {
                    Files.createDirectories(path.getParent());
                    image.writeToFile(path);
                    result.complete(null);
                }
                catch (IOException e) {
                    result.completeExceptionally(e);
                }
            });
            return result;
        });
        while (!future.isDone()) {
            context.waitTick();
        }
        future.join();
        try {
            return ImageIO.read(path.toFile());
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
    
    /**
     * Checks the hue (in degrees) of a pixel. The hue barely depends on the light.
     * @param x between 0 (left) and 1 (right)
     * @param y between 0 (top) and 1 (bottom)
     */
    public static void checkHue(BufferedImage image, double x, double y, double hue, String description) {
        // shader packs change the colors by lighting and haze
        checkHue(image, x, y, hue, IrisInterface.invoker.isShaders() ? 60 : 12, description);
    }
    
    /** Compares with a color that was taken from another picture of the same scene. */
    public static void checkColor(BufferedImage image, double x, double y, Color expected, String description) {
        Color color = getColor(image, x, y);
        int difference = Math.max(
            Math.abs(color.getRed() - expected.getRed()),
            Math.max(Math.abs(color.getGreen() - expected.getGreen()), Math.abs(color.getBlue() - expected.getBlue()))
        );
        if (difference > 20) {
            throw new AssertionError(
                "Expected %s to be %s at (%s, %s) but found %s".formatted(description, expected, x, y, color)
            );
        }
    }
    
    /**
     * Checks whether something is visible in front of the sky.
     * It compares the upper left part of the image (without the crosshair, chat and hand) with its upper left corner.
     */
    public static boolean isOnlySkyVisible(BufferedImage image) {
        Color sky = getColor(image, 0.02, 0.02);
        for (double x = 0.02; x < 0.48; x += 0.01) {
            for (double y = 0.02; y < 0.65; y += 0.01) {
                Color color = getColor(image, x, y);
                int difference = Math.abs(color.getRed() - sky.getRed()) +
                    Math.abs(color.getGreen() - sky.getGreen()) + Math.abs(color.getBlue() - sky.getBlue());
                if (difference > 60) {
                    return false;
                }
            }
        }
        return true;
    }
    
    /** The fog can change the hue, so it may need a larger tolerance. */
    public static void checkHue(
        BufferedImage image, double x, double y, double hue, double tolerance, String description
    ) {
        Color color = getColor(image, x, y);
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        double difference = Math.abs(hsb[0] * 360 - hue);
        double minSaturation = IrisInterface.invoker.isShaders() ? 0.2 : 0.35;
        if (Math.min(difference, 360 - difference) > tolerance || hsb[1] < minSaturation || hsb[2] < 0.05) {
            throw new AssertionError("Expected %s at (%s, %s) but found %s".formatted(description, x, y, color));
        }
    }
    
    public static void checkWhite(BufferedImage image, double x, double y, String description) {
        Color color = getColor(image, x, y);
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        if (hsb[1] > 0.1 || hsb[2] < 0.5) {
            throw new AssertionError("Expected %s at (%s, %s) but found %s".formatted(description, x, y, color));
        }
    }
    
    /** Gets the average color of a small area, because of the texture of the blocks. */
    public static Color getColor(BufferedImage image, double x, double y) {
        int radius = image.getHeight() / 90;
        int centerX = Math.clamp((int) (x * image.getWidth()), radius, image.getWidth() - radius - 1);
        int centerY = Math.clamp((int) (y * image.getHeight()), radius, image.getHeight() - radius - 1);
        int number = (2 * radius + 1) * (2 * radius + 1);
        int[][] channels = new int[3][number];
        int index = 0;
        for (int pixelX = centerX - radius; pixelX <= centerX + radius; pixelX++) {
            for (int pixelY = centerY - radius; pixelY <= centerY + radius; pixelY++) {
                Color color = new Color(image.getRGB(pixelX, pixelY));
                channels[0][index] = color.getRed();
                channels[1][index] = color.getGreen();
                channels[2][index] = color.getBlue();
                index++;
            }
        }
        // the median ignores the particles that randomly float in front, for example in the forests of the Nether
        for (int[] channel : channels) {
            Arrays.sort(channel);
        }
        return new Color(channels[0][number / 2], channels[1][number / 2], channels[2][number / 2]);
    }
    
    @Override
    public void close() {
        if (singleplayer != null) {
            singleplayer.close();
        }
        else {
            ((TestDedicatedServerConnection) connection).close();
            dedicatedServer.close();
        }
    }
}
