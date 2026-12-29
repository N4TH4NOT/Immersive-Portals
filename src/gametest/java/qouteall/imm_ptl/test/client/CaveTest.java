package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.test.mixin.MinecraftAccessor;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Two irregular caves that are connected by a portal that both sides can go through from both directions,
 * like the ones of the portal wand. The plane of the portal is between blocks or in the middle of blocks.
 */
public class CaveTest implements FabricClientGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger(CaveTest.class);
    
    private static final int DISTANCE = 32;
    private static final int WIDTH = 5;
    private static final int HEIGHT = 4;
    
    private SceneHelper helper;
    private ClientGameTestContext context;
    private final List<String> errors = new ArrayList<>();
    
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            this.helper = helper;
            this.context = context;
            helper.command("gamerule spawn_mobs false");
            helper.command("gamemode spectator @a");
            for (double plane : new double[]{0, 0.5}) {
                String suffix = plane == 0 ? "_between_blocks" : "_in_blocks";
                helper.scene("same_caves" + suffix, x -> testSameCaves(x, plane, suffix));
                helper.scene("different_blocks" + suffix, x -> testDifferentBlocks(x, plane, suffix));
                helper.scene("different_light" + suffix, x -> testDifferentLight(x, plane, suffix));
            }
        }
        if (!errors.isEmpty()) {
            throw new AssertionError(String.join("\n", errors));
        }
    }
    
    /** @param mouth the cave is open there */
    private static void buildCave(ServerLevel level, int centerX, int mouth) {
        fill(level, new BlockPos(centerX - 8, GROUND - 3, -24), new BlockPos(centerX + 8, GROUND + 9, mouth), Blocks.SMOOTH_STONE);
        Random random = new Random(5);
        // the shape should not depend on the position of the mouth
        for (int z = 20; z >= -20; z--) {
            for (int x = -4; x <= 4; x++) {
                for (int y = -1; y <= 5; y++) {
                    double distance = Math.hypot(x / 3.0, (y - 1.2) / 2.6) + random.nextDouble() * 0.35;
                    boolean isNearPortal = Math.abs(z) <= 1;
                    boolean isOpen = isNearPortal ?
                        distance < 1.15 && Math.abs(x) <= WIDTH / 2 && y >= 0 && y < HEIGHT : distance < 1.15;
                    if (isOpen && z <= mouth) {
                        level.setBlockAndUpdate(new BlockPos(centerX + x, GROUND + y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
    }
    
    private static void connect(ServerLevel level, int x, double plane) {
        Portal portal = spawnPortal(
            level, new Vec3(x + 0.5, GROUND + HEIGHT / 2.0, plane), WIDTH, HEIGHT,
            Level.OVERWORLD, new Vec3(x + DISTANCE + 0.5, GROUND + HEIGHT / 2.0, plane), p -> {}
        );
        PortalManipulation.completeBiWayBiFacedPortal(portal, p -> {}, p -> {}, Portal.ENTITY_TYPE);
    }
    
    private record Pose(Vec3 eyePos, float yaw, float pitch) {}
    
    private record Target(BlockPos pos, Direction face) {}
    
    /** The hit position is so close to the portal that both sides are right. */
    private static final Target AMBIGUOUS = new Target(BlockPos.ZERO, Direction.UP);
    
    private void testSameCaves(int x, double plane, String suffix) {
        helper.onServer(server -> {
            buildCave(server.overworld(), x, 5);
            buildCave(server.overworld(), x + DISTANCE, 5);
        });
        List<Pose> poses = new ArrayList<>();
        Random random = new Random(1);
        while (poses.size() < 20000) {
            double z = (random.nextDouble() - 0.5) * 6;
            if (Math.abs(z - plane) > 0.05) {
                poses.add(new Pose(
                    new Vec3(x + 0.5 + (random.nextDouble() - 0.5) * 4, GROUND + 0.3 + random.nextDouble() * 3.2, z),
                    random.nextFloat() * 360, (random.nextFloat() - 0.5F) * 160
                ));
            }
        }
        
        List<BufferedImage> expectedImages = takePictures(x, "without_portal" + suffix);
        List<Target> expected = findTargets(poses, x, plane, false);
        helper.onServer(server -> connect(server.overworld(), x, plane));
        context.waitTicks(20);
        List<BufferedImage> actualImages = takePictures(x, "same_caves" + suffix);
        List<Target> actual = findTargets(poses, x, plane, true);
        
        int errorCount = 0;
        for (int i = 0; i < poses.size(); i++) {
            if (expected.get(i) != AMBIGUOUS && !Objects.equals(expected.get(i), actual.get(i))) {
                errorCount++;
                if (errorCount <= 12) {
                    LOGGER.error("{}: expected {} but found {}", poses.get(i), expected.get(i), actual.get(i));
                }
            }
        }
        LOGGER.info("same_caves{}: {} of {} targets are wrong", suffix, errorCount, poses.size());
        if (errorCount > 0) {
            errors.add("same_caves%s: %s targets are wrong".formatted(suffix, errorCount));
        }
        for (int i = 0; i < expectedImages.size(); i++) {
            double difference = getDifference(expectedImages.get(i), actualImages.get(i));
            LOGGER.info("same_caves{}: picture {} differs in {} %", suffix, i, difference * 100);
            if (difference > 0.001) {
                errors.add("same_caves%s: picture %s differs in %.2f %%".formatted(suffix, i, difference * 100));
            }
        }
    }
    
    private List<BufferedImage> takePictures(int x, String name) {
        List<BufferedImage> result = new ArrayList<>();
        float[][] views = {{0, 0, 4, 180, 10}, {1.2F, 0, 2, 150, 25}, {-1, 0, -4, 0, 5}, {0, 0, 1.6F, 200, 40}};
        for (float[] view : views) {
            helper.movePlayer(x + 0.5 + view[0], GROUND + view[1], view[2], view[3], view[4]);
            context.waitTicks(5);
            helper.waitForRendering();
            result.add(helper.screenshot(name));
        }
        return result;
    }
    
    private static double getDifference(BufferedImage a, BufferedImage b) {
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                int p = a.getRGB(x, y);
                int q = b.getRGB(x, y);
                if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) > 8 ||
                    Math.abs((p >> 8 & 255) - (q >> 8 & 255)) > 8 || Math.abs((p & 255) - (q & 255)) > 8
                ) {
                    count++;
                }
            }
        }
        return (double) count / (a.getWidth() * a.getHeight());
    }
    
    /** Without portal it finds what should be found on the other side. */
    private List<Target> findTargets(List<Pose> poses, int x, double plane, boolean hasPortal) {
        return context.computeOnClient(client -> {
            List<Target> result = new ArrayList<>();
            Vec3 oldPos = client.player.position();
            float yaw = client.player.getYRot();
            float pitch = client.player.getXRot();
            for (Pose pose : poses) {
                client.player.snapTo(
                    pose.eyePos.x, pose.eyePos.y - client.player.getEyeHeight(), pose.eyePos.z, pose.yaw, pose.pitch
                );
                client.player.setYHeadRot(pose.yaw);
                client.player.yHeadRotO = pose.yaw;
                ((MinecraftAccessor) client).ip_test_pick(1);
                HitResult hit = BlockManipulationClient.isPointingToPortal() ?
                    BlockManipulationClient.remoteHitResult : client.hitResult;
                if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
                    result.add(null);
                    continue;
                }
                BlockPos pos = blockHit.getBlockPos();
                if (!hasPortal) {
                    boolean isOnOtherSide = (hit.getLocation().z > plane) != (pose.eyePos.z > plane);
                    if (Math.abs(hit.getLocation().z - plane) < 0.03) {
                        result.add(AMBIGUOUS);
                        continue;
                    }
                    pos = isOnOtherSide ? pos.offset(DISTANCE, 0, 0) : pos;
                }
                result.add(new Target(pos.immutable(), blockHit.getDirection()));
            }
            client.player.snapTo(oldPos.x, oldPos.y, oldPos.z, yaw, pitch);
            return result;
        });
    }
    
    /** One cave is much darker than the other one. */
    private void testDifferentLight(int x, double plane, String suffix) {
        helper.onServer(server -> {
            buildCave(server.overworld(), x, 3);
            buildCave(server.overworld(), x + DISTANCE, 14);
            connect(server.overworld(), x, plane);
        });
        takePictures(x, "different_light" + suffix);
        takePictures(x + DISTANCE, "different_light_other" + suffix);
        context.runOnClient(client -> {
            int z = (int) Math.floor(plane);
            int maxDifference = 0;
            int maxStep = 0;
            for (BlockPos pos : BlockPos.betweenClosed(
                new BlockPos(x - 2, GROUND, z), new BlockPos(x + 2, GROUND + HEIGHT - 1, z)
            )) {
                BlockPos otherPos = pos.offset(DISTANCE, 0, 0);
                int light = getLight(client.level, pos);
                int otherLight = getLight(client.level, otherPos);
                if (plane != z && light >= 0 && otherLight >= 0) {
                    // it's the same block
                    maxDifference = Math.max(maxDifference, Math.abs(light - otherLight));
                }
                int nextLight = getLight(client.level, otherPos.north());
                int otherNextLight = getLight(client.level, pos.north());
                if (light >= 0 && nextLight >= 0) {
                    maxStep = Math.max(maxStep, Math.abs(light - nextLight));
                }
                if (otherLight >= 0 && otherNextLight >= 0) {
                    maxStep = Math.max(maxStep, Math.abs(otherLight - otherNextLight));
                }
            }
            LOGGER.info("different_light{}: difference {}, step {}", suffix, maxDifference, maxStep);
            if (maxDifference > 0 || maxStep > 1) {
                errors.add("different_light%s: the light changes suddenly at the portal, difference %s, step %s"
                    .formatted(suffix, maxDifference, maxStep));
            }
        });
    }
    
    /** @return -1 if there is a block */
    private static int getLight(ClientLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir() ? level.getBrightness(LightLayer.SKY, pos) : -1;
    }
    
    private static final List<Block> COLORS = List.of(
        Blocks.WOOL.red(), Blocks.WOOL.yellow(), Blocks.WOOL.lime(), Blocks.WOOL.cyan(), Blocks.WOOL.blue(), Blocks.WOOL.magenta()
    );
    
    /** The player should point at the block that is visible, also if the blocks at both sides of the portal don't fit. */
    private void testDifferentBlocks(int x, double plane, String suffix) {
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            Random random = new Random(3);
            for (int centerX : new int[]{x, x + DISTANCE}) {
                buildCave(level, centerX, 5);
                for (BlockPos pos : BlockPos.betweenClosed(
                    new BlockPos(centerX - 6, GROUND - 3, -12), new BlockPos(centerX + 6, GROUND + 8, 5)
                )) {
                    boolean isOpening = Math.abs(pos.getX() - centerX) <= 2 && pos.getY() >= GROUND && pos.getY() < GROUND + 4;
                    boolean isSolid = isOpening && Math.abs(pos.getZ()) <= 4 ?
                        Math.abs(pos.getZ()) <= 1 && random.nextDouble() < 0.25 : !level.getBlockState(pos).isAir();
                    int color = Math.floorMod(
                        pos.getX() + pos.getY() * 2 + pos.getZ() * 3 + (centerX == x ? 0 : 1), COLORS.size()
                    );
                    level.setBlockAndUpdate(
                        pos.immutable(), (isSolid ? COLORS.get(color) : Blocks.AIR).defaultBlockState()
                    );
                }
            }
        });
        context.runOnClient(client -> client.options.fovEffectScale().set(0.0));
        helper.command("effect give @a minecraft:night_vision infinite 0 true");
        context.waitTicks(20);
        float[][] views = {
            {0, 0, 3.2F, 180, 0}, {1.3F, 0, 2.4F, 140, 25}, {-1.3F, 0.9F, 2.4F, 210, -5},
            {0, 0.6F, 2.3F, 180, 50}, {0.9F, 0, 2.7F, 170, -30},
            {0, 0, -2.6F, 0, 0}, {-1.3F, 0, -1.8F, -40, 25}, {1.3F, 0.9F, -1.8F, 30, -5},
            {0, 0.6F, -1.7F, 0, 50}, {0.9F, 0, -2.1F, 10, -30}
        };
        int withoutPortal = countWrongTargets(x, plane, suffix + "_without_portal", views);
        helper.onServer(server -> connect(server.overworld(), x, plane));
        context.waitTicks(20);
        int errorCount = countWrongTargets(x, plane, suffix, views);
        // of about 100000 pixels, some are exactly between two blocks
        int tolerance = 3;
        helper.command("effect clear @a");
        if (errorCount > tolerance || withoutPortal > 0) {
            errors.add("different_blocks%s: %s targets are wrong, %s without portal".formatted(suffix, errorCount, withoutPortal));
        }
    }
    
    private int countWrongTargets(int x, double plane, String suffix, float[][] views) {
        int errorCount = 0;
        int count = 0;
        // the views without portal only check the test itself
        int step = suffix.endsWith("_without_portal") ? 7 : 1;
        for (int i = 0; i < views.length * 2; i += step) {
            float[] view = views[i % views.length];
            int centerX = i < views.length ? x : x + DISTANCE;
            // don't move through the portal
            helper.movePlayer(centerX + 0.5 + view[0], GROUND + 40, view[2], view[3], view[4]);
            context.waitTicks(2);
            helper.movePlayer(centerX + 0.5 + view[0], GROUND + view[1], view[2], view[3], view[4]);
            context.waitTicks(3);
            helper.waitForRendering();
            BufferedImage image = helper.screenshot("different_blocks" + suffix);
            List<Integer> pixels = new ArrayList<>();
            List<Pose> poses = new ArrayList<>();
            double pixelSize = 2 * Math.tan(Math.toRadians(35)) / image.getHeight();
            for (int py = 6; py < image.getHeight() - 6; py += 12) {
                for (int px = 6; px < image.getWidth() - 6; px += 12) {
                    Vec3 direction = new Vec3(
                        (image.getWidth() / 2.0 - px - 0.5) * pixelSize, (image.getHeight() / 2.0 - py - 0.5) * pixelSize, 1
                    ).normalize().xRot((float) -Math.toRadians(view[4])).yRot((float) -Math.toRadians(view[3]));
                    pixels.add(py * image.getWidth() + px);
                    poses.add(new Pose(
                        new Vec3(centerX + 0.5 + view[0], GROUND + view[1] + 1.62, view[2]),
                        (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)),
                        (float) -Math.toDegrees(Math.asin(direction.y))
                    ));
                }
            }
            List<Target> targets = findTargets(poses, x, plane, true);
            List<Integer> targetColors = context.computeOnClient(client -> targets.stream().map(target ->
                target == null ? -1 : COLORS.indexOf(client.level.getBlockState(target.pos).getBlock())
            ).toList());
            BufferedImage marked = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            marked.createGraphics().drawImage(image, 0, 0, null);
            int viewErrors = 0;
            for (int k = 0; k < pixels.size(); k++) {
                Target target = targets.get(k);
                if (target == null) {
                    continue;
                }
                int px = pixels.get(k) % image.getWidth();
                int py = pixels.get(k) / image.getWidth();
                int color = getColorIndex(image.getRGB(px, py));
                // the borders of the blocks are not exact
                boolean isUniform = true;
                for (int[] offset : new int[][]{{-4, 0}, {4, 0}, {0, -4}, {0, 4}}) {
                    isUniform &= getColorIndex(image.getRGB(px + offset[0], py + offset[1])) == color;
                }
                if (!isUniform) {
                    continue;
                }
                count++;
                int expected = targetColors.get(k);
                if (expected != color) {
                    viewErrors++;
                    marked.createGraphics().fillRect(px - 3, py - 3, 6, 6);
                    if (viewErrors % 40 == 1) {
                        LOGGER.error("view {}: the color {} is visible but the target is {} with color {}, pixel {} {}",
                            i, color, target, expected, px, py);
                    }
                }
            }
            LOGGER.info("different_blocks{}: {} wrong targets in view {}", suffix, viewErrors, i);
            errorCount += viewErrors;
            if (viewErrors > 0) {
                try {
                    ImageIO.write(marked, "png", FabricLoader.getInstance().getGameDir()
                        .resolve("screenshots").resolve("marked%s_%s.png".formatted(suffix, i)).toFile());
                }
                catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        LOGGER.info("different_blocks{}: {} of {} targets are wrong", suffix, errorCount, count);
        return errorCount;
    }
    
    private static int getColorIndex(int rgb) {
        float[] hsb = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        if (hsb[1] < 0.25) {
            return -1;
        }
        double[] hues = {0.0, 0.13, 0.25, 0.51, 0.65, 0.86};
        int best = 0;
        double bestDistance = 1;
        for (int i = 0; i < hues.length; i++) {
            double distance = Math.abs(hsb[0] - hues[i]);
            distance = Math.min(distance, 1 - distance);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }
}
