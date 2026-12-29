package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * A portal should appear like a part of the terrain. A part of a portal appears in the same frame as the blocks
 * of the same section, and then the terrain behind the portal is already there.
 * The portal is in a hole of a red wall. It leads to a blue wall. The wall behind the hole is lime.
 */
public class PortalArrivalTest implements FabricClientGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("PortalArrivalTest");
    
    private static final int RENDER_DISTANCE = 7;
    private static final int FRAMES_PER_TICK = 3;
    /** The height of the center of the portal above the ground */
    private static final int HEIGHT = 12;
    private static final int DESTINATION_OFFSET = 500;
    /** The horizontal distances of the visible points from the center of the portal */
    private static final double PORTAL_POINT = 3;
    private static final double WALL_POINT = 11;
    
    /** The portal and the wall are in four sections. */
    private static final int PART_NUM = 4;
    /** A mesh can be uploaded between drawing the terrain and drawing the portal. */
    private static final int TOLERATED_FRAMES = 1;
    
    private record Frame(Color[] portal, Color[] wall) {}
    
    private interface Movement {
        /** @return the distance to the portal in that tick */
        double getDistance(int tick);
    }
    
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            context.runOnClient(client -> {
                client.options.renderDistance().set(RENDER_DISTANCE);
                // otherwise the server doesn't know it
                client.options.broadcastOptions();
            });
            for (boolean hasPortal : new boolean[]{true, false}) {
                String suffix = hasPortal ? "" : "_reference";
                helper.scene("near" + suffix, x -> run(helper, "near" + suffix, x, hasPortal, 0, 80, tick -> 40));
                helper.scene("fade" + suffix, x -> run(helper, "fade" + suffix, x, hasPortal, 0.75, 100, tick -> 40));
                helper.scene("far" + suffix, x -> run(
                    helper, "far" + suffix, x, hasPortal, 0.75, 160, tick -> (RENDER_DISTANCE + 2) * 16 - tick * 0.5
                ));
            }
        }
    }
    
    private static void run(
        SceneHelper helper, String name, int sceneX, boolean hasPortal, double fadeTime, int ticks, Movement movement
    ) {
        ClientGameTestContext context = helper.context;
        // the parts of the portal should be in the same sections as the parts of the wall
        int x = sceneX - sceneX % 16;
        context.runOnClient(client -> client.options.chunkSectionFadeInTime().set(fadeTime));
        helper.movePlayer(x, GROUND, 40, 180, 0);
        helper.waitForRendering();
        helper.onServer(server -> build(server.overworld(), x, hasPortal));
        helper.waitForRendering();
        helper.screenshot("arrival_" + name);
        
        helper.movePlayer(x, GROUND + HEIGHT, 3000, 180, 0);
        // the server unloads the chunks after some time
        context.waitTicks(120);
        helper.waitForRendering();
        
        List<CompletableFuture<Frame>> frames = new ArrayList<>();
        FrameTime.framesPerTick = FRAMES_PER_TICK;
        FrameTime.frameListener = frame -> frames.add(capture());
        double eyeHeight = context.computeOnClient(client -> (double) client.player.getEyeHeight());
        helper.command("tp @a %s %s %s 180 0".formatted(x, GROUND + HEIGHT - eyeHeight, movement.getDistance(0)));
        context.waitFor(client -> Math.abs(client.player.getZ() - movement.getDistance(0)) < 1);
        for (int tick = 0; tick < ticks; tick++) {
            double distance = movement.getDistance(tick);
            context.runOnClient(client -> {
                client.player.getAbilities().flying = true;
                client.player.setDeltaMovement(Vec3.ZERO);
                client.player.setPos(x, GROUND + HEIGHT - eyeHeight, distance);
            });
            context.waitTick();
        }
        FrameTime.frameListener = null;
        FrameTime.framesPerTick = 0;
        FrameTime.partialTick = null;
        helper.screenshot("arrival_%s_end".formatted(name));
        while (!context.computeOnClient(client -> frames.stream().allMatch(CompletableFuture::isDone))) {
            context.waitTick();
        }
        
        check(name, frames.stream().map(CompletableFuture::join).toList());
    }
    
    private static void check(String name, List<Frame> frames) {
        List<String> errors = new ArrayList<>();
        Frame last = frames.getLast();
        for (int part = 0; part < PART_NUM; part++) {
            Color sky = frames.get(1).portal[part];
            Color portalColor = last.portal[part];
            Color wallColor = last.wall[part];
            if (portalColor.getBlue() < portalColor.getRed() + 40 || wallColor.getRed() < wallColor.getBlue() + 40) {
                throw new AssertionError("%s: part %s is not visible: %s %s"
                    .formatted(name, part, describe(portalColor), describe(wallColor)));
            }
            int differentFrames = 0;
            int firstFrame = -1;
            double maxDifference = 0;
            for (int i = 1; i < frames.size(); i++) {
                Color portal = frames.get(i).portal[part];
                Color wall = frames.get(i).wall[part];
                double portalProgress = getProgress(portal, sky, portalColor);
                double wallProgress = getProgress(wall, sky, wallColor);
                if (firstFrame == -1 && Math.max(portalProgress, wallProgress) > 0.1) {
                    firstFrame = i;
                }
                double difference = Math.abs(portalProgress - wallProgress);
                Color expected = mix(sky, portalColor, portalProgress);
                if (difference > 0.15 || getDifference(portal, expected) > 25) {
                    differentFrames++;
                    if (differentFrames <= 5) {
                        errors.add("part %s frame %s: portal %s wall %s".formatted(part, i, describe(portal), describe(wall)));
                    }
                }
                else {
                    maxDifference = Math.max(maxDifference, difference);
                }
            }
            LOGGER.info(
                "{} part {}: appears in frame {}, {} frames are different, the other ones at most {} %",
                name, part, firstFrame, differentFrames, Math.round(maxDifference * 100)
            );
            if (differentFrames <= TOLERATED_FRAMES) {
                errors.removeIf(error -> true);
            }
        }
        if (!errors.isEmpty()) {
            throw new AssertionError(name + ": the portal does not appear together with the terrain: " + errors);
        }
    }
    
    /** @return 0 if the terrain is not visible and 1 if it's completely visible */
    private static double getProgress(Color color, Color sky, Color finalColor) {
        double[] difference = getOffset(sky, finalColor);
        double[] current = getOffset(sky, color);
        double product = 0;
        double lengthSquared = 0;
        for (int i = 0; i < 3; i++) {
            product += difference[i] * current[i];
            lengthSquared += difference[i] * difference[i];
        }
        return Math.clamp(product / lengthSquared, 0, 1);
    }
    
    private static double[] getOffset(Color from, Color to) {
        return new double[]{
            to.getRed() - from.getRed(), to.getGreen() - from.getGreen(), to.getBlue() - from.getBlue()
        };
    }
    
    private static Color mix(Color a, Color b, double progress) {
        double[] offset = getOffset(a, b);
        return new Color(
            (int) (a.getRed() + offset[0] * progress), (int) (a.getGreen() + offset[1] * progress),
            (int) (a.getBlue() + offset[2] * progress)
        );
    }
    
    private static String describe(Color color) {
        return "(%s %s %s)".formatted(color.getRed(), color.getGreen(), color.getBlue());
    }
    
    private static int getDifference(Color a, Color b) {
        return Math.max(Math.abs(a.getRed() - b.getRed()), Math.max(
            Math.abs(a.getGreen() - b.getGreen()), Math.abs(a.getBlue() - b.getBlue())
        ));
    }
    
    private static void build(ServerLevel level, int x, boolean hasPortal) {
        int bottom = GROUND + HEIGHT - 12;
        int top = GROUND + HEIGHT + 11;
        fill(level, new BlockPos(x - 16, bottom, -1), new BlockPos(x + 15, top, -1), Blocks.CONCRETE.red());
        fill(level, new BlockPos(x - 8, bottom + 6, -1), new BlockPos(x + 7, top - 6, -1), Blocks.AIR);
        fill(
            level, new BlockPos(x - 16, bottom, -4), new BlockPos(x + 15, top, -4),
            hasPortal ? Blocks.CONCRETE.lime() : Blocks.CONCRETE.blue()
        );
        if (hasPortal) {
            int destinationX = x + DESTINATION_OFFSET;
            fill(
                level, new BlockPos(destinationX - 16, bottom, -4), new BlockPos(destinationX + 15, top, -4),
                Blocks.CONCRETE.blue()
            );
            spawnPortal(
                level, new Vec3(x, GROUND + HEIGHT, 0), 16, 12,
                Level.OVERWORLD, new Vec3(destinationX, GROUND + HEIGHT, 0), portal -> {}
            );
        }
    }
    
    private static CompletableFuture<Frame> capture() {
        CompletableFuture<Frame> result = new CompletableFuture<>();
        Minecraft client = Minecraft.getInstance();
        double distance = client.player.getZ();
        double fov = Math.toRadians(client.options.fov().get());
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                double scale = image.getHeight() / 2.0 / Math.tan(fov / 2) / distance;
                Color[] portal = new Color[PART_NUM];
                Color[] wall = new Color[PART_NUM];
                for (int part = 0; part < PART_NUM; part++) {
                    int sideX = part % 2 * 2 - 1;
                    int y = image.getHeight() / 2 + (int) ((part / 2 * 2 - 1) * PORTAL_POINT * scale);
                    portal[part] = new Color(
                        image.getPixel(image.getWidth() / 2 + (int) (sideX * PORTAL_POINT * scale), y)
                    );
                    wall[part] = new Color(
                        image.getPixel(image.getWidth() / 2 + (int) (sideX * WALL_POINT * scale), y)
                    );
                }
                result.complete(new Frame(portal, wall));
            }
        });
        return result;
    }
}
