package qouteall.imm_ptl.test.client;

import net.minecraft.world.entity.decoration.ArmorStand;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.test.mixin.MinecraftAccessor;
import qouteall.q_misc_util.my_util.DQuaternion;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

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
            // it slowly follows the light
            context.runOnClient(client -> client.options.vignette().set(false));
            // otherwise the portals show less terrain after something slowed down the game, such as reloading
            context.runOnClient(client -> IPGlobal.enableClientPerformanceAdjustment = false);
            for (double plane : new double[]{0, 0.5}) {
                String suffix = plane == 0 ? "_between_blocks" : "_in_blocks";
                helper.scene("same_caves" + suffix, x -> testSameCaves(x, plane, suffix));
                helper.scene("different_blocks" + suffix, x -> testDifferentBlocks(x, plane, suffix, false));
                if (plane == 0) {
                    helper.scene("frame", x -> testFrame(x, false));
                    helper.scene("one_way_frame", x -> testFrame(x, true));
                    helper.scene("rotated_tunnel", x -> testRotatedTunnel(x, false));
                    helper.scene("one_way_rotated_tunnel", x -> testRotatedTunnel(x, true));
                    if (FabricLoader.getInstance().isModLoaded("lambdynlights")) {
                        helper.scene("one_way_dynamic_light", this::testDynamicLight);
                    }
                }
                helper.scene("touching_block" + suffix, x -> testTouchingBlock(x, plane, suffix, false));
                helper.scene("one_way_touching_block" + suffix, x -> testTouchingBlock(x, plane, "_one_way" + suffix, true));
                helper.scene("one_way_different_blocks" + suffix, x -> testDifferentBlocks(x, plane, "_one_way" + suffix, true));
                helper.scene("different_light" + suffix, x -> testDifferentLight(x, plane, suffix));
                helper.scene("one_way" + suffix, x -> testOneWay(x, plane, suffix));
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
    
    private static void connectOneWay(ServerLevel level, int x, double plane) {
        spawnPortal(
            level, new Vec3(x + 0.5, GROUND + HEIGHT / 2.0, plane), WIDTH, HEIGHT,
            Level.OVERWORLD, new Vec3(x + DISTANCE + 0.5, GROUND + HEIGHT / 2.0, plane), p -> {}
        );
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
        return takePictures(x, name, new float[][]{
            {0, 0, 4, 180, 10}, {1.2F, 0, 2, 150, 25}, {-1, 0, -4, 0, 5}, {0, 0, 1.6F, 200, 40}
        });
    }
    
    private List<BufferedImage> takePictures(int x, String name, float[][] views) {
        List<BufferedImage> result = new ArrayList<>();
        for (float[] view : views) {
            helper.movePlayer(x + 0.5 + view[0], GROUND + view[1], view[2], view[3], view[4]);
            context.waitTicks(5);
            helper.waitForRendering();
            context.runOnClient(client -> client.gui.toastManager().clear());
            context.waitTick();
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
    
    /** The portal is in a wall. The shadow at the bottom of the wall should look the same as with a real hole. */
    private void testFrame(int x, boolean isOneWay) {
        String suffix = isOneWay ? "_one_way" : "";
        int reference = x + REFERENCE_DISTANCE;
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            for (int centerX : new int[]{x, x + DISTANCE, reference}) {
                fill(level, new BlockPos(centerX - 6, GROUND - 1, -8), new BlockPos(centerX + 6, GROUND - 1, 8), Blocks.CONCRETE.white());
                int z = centerX == x + DISTANCE ? 0 : -1;
                fill(level, new BlockPos(centerX - 3, GROUND, z), new BlockPos(centerX + 3, GROUND + 4, z), Blocks.CONCRETE.red());
            }
            fill(level, new BlockPos(reference - 1, GROUND, -1), new BlockPos(reference + 1, GROUND + 2, -1), Blocks.AIR);
            Portal portal = spawnPortal(
                level, new Vec3(x + 0.5, GROUND + 1.5, 0), 3, 3,
                Level.OVERWORLD, new Vec3(x + DISTANCE + 0.5, GROUND + 1.5, 0), p -> {}
            );
            if (!isOneWay) {
                PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE);
            }
        });
        context.waitTicks(30);
        // above that there is the portal, and the real hole has a depth
        double top = 0.6;
        float[][] views = {{0, 0, 4, 180, 15}};
        BufferedImage expected = takePictures(reference, "frame_expected" + suffix, views).getFirst();
        BufferedImage actual = takePictures(x, "frame" + suffix, views).getFirst();
        int y = (int) (expected.getHeight() * top);
        double difference = getDifference(
            expected.getSubimage(0, y, expected.getWidth(), expected.getHeight() - y),
            actual.getSubimage(0, y, actual.getWidth(), actual.getHeight() - y)
        );
        LOGGER.info("frame{}: the floor differs in {} %", suffix, difference * 100);
        if (difference > 0.0005) {
            errors.add("frame%s: the shadow in front of the portal differs in %.2f %%".formatted(suffix, difference * 100));
        }
    }
    
    /**
     * The daylight gets darker from the entrance to the end of a tunnel. The part behind the portal has another direction.
     * The portal is not exactly between two blocks, as if it was placed by hand.
     * If the portal only works in one direction then the daylight doesn't go through, but the direction still doesn't matter.
     */
    private void testRotatedTunnel(int x, boolean isOneWay) {
        String suffix = isOneWay ? "_one_way" : "";
        int reference = x + REFERENCE_DISTANCE;
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            buildTunnel(level, pos -> pos.offset(x, GROUND, 0), 0, 8, true);
            buildTunnel(level, pos -> new BlockPos(x + DISTANCE - 1 - pos.getZ(), GROUND + pos.getY(), pos.getX()), -12, 0, false);
            Portal portal = spawnPortal(
                level, new Vec3(x, GROUND + 2.5, 0.001), 4, 5,
                Level.OVERWORLD, new Vec3(x + DISTANCE + 0.001, GROUND + 2.5, 0),
                p -> p.setRotation(DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), -90))
            );
            if (isOneWay) {
                buildTunnel(level, pos -> pos.offset(reference, GROUND, 0), 0, 8, true);
                buildTunnel(level, pos -> pos.offset(reference + DISTANCE, GROUND, 0), -12, 0, false);
                spawnPortal(
                    level, new Vec3(reference, GROUND + 2.5, 0), 4, 5,
                    Level.OVERWORLD, new Vec3(reference + DISTANCE, GROUND + 2.5, 0), p -> {}
                );
            }
            else {
                buildTunnel(level, pos -> pos.offset(reference, GROUND, 0), -12, 8, true);
                PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE);
            }
        });
        context.waitTicks(30);
        float[][] views = {{-0.5F, 0, 5, 180, 10}, {0.5F, 0, 2, 150, 25}, {-1.5F, 0.5F, 1, 220, -20}};
        List<BufferedImage> expected = takePictures(reference, "rotated_tunnel_expected" + suffix, views);
        List<BufferedImage> actual = takePictures(x, "rotated_tunnel" + suffix, views);
        for (int i = 0; i < views.length; i++) {
            double difference = getDifference(expected.get(i), actual.get(i));
            LOGGER.info("rotated_tunnel{}: picture {} differs in {} %", suffix, i, difference * 100);
            // the squares are divided into two triangles, in the other diagonal if they are rotated
            if (difference > (isOneWay ? 0.005 : 0.001)) {
                errors.add("rotated_tunnel%s: picture %s differs in %.2f %%".formatted(suffix, i, difference * 100));
            }
        }
    }
    
    /** @param isOpen whether the daylight comes in at the end with the larger z coordinate */
    private static void buildTunnel(
        ServerLevel level, UnaryOperator<BlockPos> transformation, int minZ, int maxZ, boolean isOpen
    ) {
        for (BlockPos pos : BlockPos.betweenClosed(-4, -2, minZ - 1, 3, 6, maxZ)) {
            boolean isInside = pos.getX() >= -2 && pos.getX() <= 1 && pos.getY() >= 0 && pos.getY() <= 4 &&
                pos.getZ() >= minZ && (isOpen || pos.getZ() < maxZ);
            level.setBlockAndUpdate(
                transformation.apply(pos.immutable()),
                (isInside ? Blocks.AIR : Blocks.CONCRETE.white()).defaultBlockState()
            );
        }
    }
    
    /** Through a one-way portal, light only comes to the side of the player. */
    private void testDynamicLight(int x) {
        helper.command("time set midnight");
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            for (int centerX : new int[]{x, x + DISTANCE}) {
                fill(level, new BlockPos(centerX - 6, GROUND - 1, -8), new BlockPos(centerX + 6, GROUND - 1, 8), Blocks.CONCRETE.white());
            }
            connectOneWay(level, x, 0);
        });
        context.waitTicks(30);
        // the camera is at z = 4, and the item is on the other side of the portal
        float[][] nearViews = {{0, 0, 4, 180, 60}};
        float[][] farViews = {{0, 0, -4, 0, 60}};
        BufferedImage nearDark = takePictures(x, "dynamic_light_near", nearViews).getFirst();
        dropTorch(new Vec3(x + DISTANCE + 0.5, GROUND, -1));
        double near = getDifference(nearDark, takePictures(x, "dynamic_light_near", nearViews).getFirst());
        helper.command("kill @e[type=item]");
        context.waitTicks(10);
        BufferedImage farDark = takePictures(x + DISTANCE, "dynamic_light_far", farViews).getFirst();
        dropTorch(new Vec3(x + 0.5, GROUND, 1));
        double far = getDifference(farDark, takePictures(x + DISTANCE, "dynamic_light_far", farViews).getFirst());
        helper.command("kill @e[type=item]");
        LOGGER.info("dynamic light: {} % changed near the player, {} % at the destination", near * 100, far * 100);
        if (near < 0.2 || far > 0) {
            errors.add("The dynamic light goes in the wrong direction: %s near the player, %s at the destination".formatted(near, far));
        }
        
        // Those who look through the portal see the light of a torch on their side everywhere,
        // as if it was one room. The light also goes through a second portal.
        int reference = x + REFERENCE_DISTANCE;
        int last = x + REFERENCE_DISTANCE + DISTANCE;
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            for (int centerX : new int[]{reference, last}) {
                fill(level, new BlockPos(centerX - 6, GROUND - 1, -8), new BlockPos(centerX + 6, GROUND - 1, 8), Blocks.CONCRETE.white());
            }
            for (int centerX : new int[]{x + DISTANCE, reference, last}) {
                fill(level, new BlockPos(centerX - 4, GROUND, -7), new BlockPos(centerX + 4, GROUND + 5, -7), Blocks.CONCRETE.yellow());
                fill(level, new BlockPos(centerX - 1, GROUND, -5), new BlockPos(centerX - 1, GROUND, -5), Blocks.OAK_SLAB);
            }
            for (int centerX : new int[]{x + DISTANCE, reference}) {
                ArmorStand statue = new ArmorStand(level, centerX + 1.5, GROUND, -1.5);
                statue.setYRot(30);
                level.addFreshEntity(statue);
            }
        });
        for (int portalCount = 1; portalCount <= 2; portalCount++) {
            if (portalCount == 2) {
                helper.onServer(server -> spawnPortal(
                    server.overworld(), new Vec3(x + DISTANCE + 0.5, GROUND + HEIGHT / 2.0, -3), WIDTH, HEIGHT,
                    Level.OVERWORLD, new Vec3(last + 0.5, GROUND + HEIGHT / 2.0, -3), p -> {}
                ));
                context.waitTicks(30);
            }
            float[][] views = {{0, 0, 3, 180, 25}, {-1, 0, 2, 200, 40}};
            dropTorch(new Vec3(x + 0.5, GROUND, 1));
            List<BufferedImage> actual = takePictures(x, "dynamic_light_through_%s_portals".formatted(portalCount), views);
            helper.command("kill @e[type=item]");
            dropTorch(new Vec3(reference + 0.5, GROUND, 1));
            List<BufferedImage> expected = takePictures(reference, "dynamic_light_expected", views);
            helper.command("kill @e[type=item]");
            for (int i = 0; i < views.length; i++) {
                double difference = getDifference(expected.get(i), actual.get(i));
                LOGGER.info("dynamic light through {} portals, view {}: {} % different", portalCount, i, difference * 100);
                // the item is not always at the same height
                if (difference > 0.004) {
                    errors.add("The light of the torch looks different through %s portals: %s".formatted(portalCount, difference));
                }
            }
        }
        helper.command("kill @e[type=armor_stand]");
        helper.command("time set noon");
    }
    
    private void dropTorch(Vec3 pos) {
        helper.onServer(server -> {
            ItemEntity item = new ItemEntity(server.overworld(), pos.x, pos.y, pos.z, new ItemStack(Items.TORCH), 0, 0, 0);
            item.setNeverPickUp();
            server.overworld().addFreshEntity(item);
        });
        context.waitTicks(20);
    }
    
    /** The player uses the side of a block that touches the portal from the other side. */
    private void testTouchingBlock(int x, double plane, String suffix, boolean isOneWay) {
        int touchingZ = plane == 0 ? -1 : 0;
        BlockPos touching = new BlockPos(x + DISTANCE, GROUND + 1, touchingZ);
        BlockPos inFront = new BlockPos(x, GROUND + 1, 0);
        int reference = x + REFERENCE_DISTANCE;
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            for (int centerX : new int[]{x, x + DISTANCE, reference}) {
                buildCave(level, centerX, 5);
                fill(level, new BlockPos(centerX - 2, GROUND, -4), new BlockPos(centerX + 2, GROUND + 3, 4), Blocks.AIR);
                fill(level, new BlockPos(centerX - 2, GROUND - 1, -4), new BlockPos(centerX + 2, GROUND - 1, 4), Blocks.SMOOTH_STONE);
            }
            level.setBlockAndUpdate(touching, Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(reference, GROUND + 1, touchingZ), Blocks.SMOOTH_STONE.defaultBlockState());
            if (isOneWay) {
                connectOneWay(level, x, plane);
            }
            else {
                connect(level, x, plane);
            }
        });
        helper.command("gamemode creative @a");
        helper.command("item replace entity @p weapon.mainhand with minecraft:air");
        context.waitTicks(10);
        context.runOnClient(client -> {
            // makes it easy to recognize if the outline is missing
            client.options.highContrastBlockOutline().set(true);
            client.level.destroyBlockProgress(-1, touching, 5);
            client.level.destroyBlockProgress(-2, new BlockPos(reference, GROUND + 1, touchingZ), 5);
        });
        float[][] views = {{0.3F, 0, 3.6F, 178, 8}, {1.2F, 0, 3, 155, 8}};
        List<BufferedImage> expected = takePictures(reference, "outline_expected" + suffix, views);
        List<BufferedImage> actual = takePictures(x, "outline" + suffix, views);
        for (int i = 0; i < views.length; i++) {
            int expectedPixels = countOutlinePixels(expected.get(i));
            int actualPixels = countOutlinePixels(actual.get(i));
            LOGGER.info("touching_block{}: {} pixels of the outline, {} without portal", suffix, actualPixels, expectedPixels);
            // only a half of the block is visible if the portal cuts through it
            if (expectedPixels == 0 || actualPixels < expectedPixels * (plane == 0 ? 0.9 : 0.65)) {
                errors.add("touching_block%s: the outline is not completely visible in picture %s".formatted(suffix, i));
            }
        }
        if (plane == 0) {
            // otherwise the front of the block is not in the same place
            for (int i = 0; i < views.length; i++) {
                double difference = getDifference(expected.get(i), actual.get(i));
                LOGGER.info("touching_block{}: picture {} differs in {} %", suffix, i, difference * 100);
                if (difference > 0.002) {
                    errors.add("touching_block%s: the outline differs in %.2f %%".formatted(suffix, difference * 100));
                }
            }
        }
        
        helper.movePlayer(x + 0.8, GROUND, 3.6, 178, 8);
        helper.command("item replace entity @p weapon.mainhand with minecraft:gold_block");
        context.waitTicks(5);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(10);
        helper.screenshot("placed" + suffix);
        expectBlocks("placed" + suffix, inFront, Blocks.GOLD_BLOCK, touching.south(), Blocks.AIR);
        
        // the block itself can still be used
        helper.onServer(server -> {
            server.overworld().setBlockAndUpdate(inFront, Blocks.AIR.defaultBlockState());
            server.overworld().setBlockAndUpdate(touching, Blocks.BARREL.defaultBlockState());
        });
        context.waitTicks(5);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(10);
        boolean isOpen = context.computeOnClient(client -> {
            boolean result = client.gui.screen() instanceof ContainerScreen;
            client.player.closeContainer();
            return result;
        });
        if (!isOpen) {
            errors.add("touching_block%s: the barrel did not open".formatted(suffix));
        }
        expectBlocks("barrel" + suffix, inFront, Blocks.AIR, touching, Blocks.BARREL);
        helper.command("item replace entity @p weapon.mainhand with minecraft:air");
        helper.command("gamemode spectator @a");
    }
    
    /** The outline with high contrast is cyan. */
    private static int countOutlinePixels(BufferedImage image) {
        int count = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                if ((rgb & 255) > 180 && (rgb >> 8 & 255) > 200 && (rgb >> 16 & 255) < 130) {
                    count++;
                }
            }
        }
        return count;
    }
    
    private void expectBlocks(String name, BlockPos pos, Block block, BlockPos otherPos, Block otherBlock) {
        String onServer = helper.server.computeOnServer(server -> describe(server.overworld(), pos, otherPos));
        String onClient = context.computeOnClient(client -> describe(client.level, pos, otherPos));
        String expected = block + ", " + otherBlock;
        LOGGER.info("{}: {} on server, {} on client", name, onServer, onClient);
        if (!expected.equals(onServer) || !expected.equals(onClient)) {
            errors.add("%s: expected %s but found %s on server and %s on client"
                .formatted(name, expected, onServer, onClient));
        }
    }
    
    private static String describe(Level level, BlockPos pos, BlockPos otherPos) {
        return level.getBlockState(pos).getBlock() + ", " + level.getBlockState(otherPos).getBlock();
    }
    
    private static final int REFERENCE_DISTANCE = 64;
    
    /**
     * A dark cave with one portal that only leads out to a bright place.
     * It should look the same as a cave that really opens to that place.
     */
    private void testOneWay(int x, double plane, String suffix) {
        int reference = x + REFERENCE_DISTANCE;
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            for (int centerX : new int[]{x, x + DISTANCE, reference}) {
                buildCave(level, centerX, 12);
                // the back of the cave is closed
                fill(level, new BlockPos(centerX - 8, GROUND - 3, 9), new BlockPos(centerX + 8, GROUND + 9, 12), Blocks.SMOOTH_STONE);
                fill(level, new BlockPos(centerX - 8, GROUND, -24), new BlockPos(centerX + 8, GROUND + 9, -4), Blocks.AIR);
                // something that touches the portal
                int z = plane == 0 ? -1 : 0;
                fill(level, new BlockPos(centerX - 1, GROUND, z), new BlockPos(centerX - 1, GROUND + 1, z), Blocks.SMOOTH_STONE);
            }
            // the places that are not visible
            fill(level, new BlockPos(x - 8, GROUND - 3, -24), new BlockPos(x + 8, GROUND + 9, -1), Blocks.SMOOTH_STONE);
            fill(level, new BlockPos(x + DISTANCE - 8, GROUND - 3, 1), new BlockPos(x + DISTANCE + 8, GROUND + 9, 12), Blocks.SMOOTH_STONE);
            if (plane == 0) {
                fill(level, new BlockPos(x + DISTANCE - 8, GROUND - 3, 0), new BlockPos(x + DISTANCE + 8, GROUND + 9, 0), Blocks.SMOOTH_STONE);
            }
        });
        float[][] outsideViews = {{0, 0, -5, 0, 10}, {1.5F, 0, -2.5F, 30, 30}, {0, 0, -1.2F, 180, 40}, {0, 0, -1.5F, 90, 40}};
        List<BufferedImage> outside = takePictures(x + DISTANCE, "one_way_outside_expected" + suffix, outsideViews);
        helper.onServer(server -> connectOneWay(server.overworld(), x, plane));
        context.waitTicks(30);
        List<BufferedImage> outsideWithPortal = takePictures(x + DISTANCE, "one_way_outside" + suffix, outsideViews);
        for (int i = 0; i < outsideViews.length; i++) {
            double difference = getDifference(outside.get(i), outsideWithPortal.get(i));
            LOGGER.info("one_way{}: picture {} from outside differs in {} %", suffix, i, difference * 100);
            if (difference > 0.0002) {
                errors.add("one_way%s: the portal is recognizable from outside, picture %s differs in %.2f %%"
                    .formatted(suffix, i, difference * 100));
            }
        }
        float[][] views = {{0, 0, 4, 180, 10}, {1.2F, 0, 2, 150, 25}, {-0.5F, 0, 3, 180, 25}, {0, 0, 1.6F, 200, 40}, {0, 0, 7, 180, 0}};
        List<BufferedImage> expected = takePictures(reference, "one_way_expected" + suffix, views);
        List<BufferedImage> actual = takePictures(x, "one_way" + suffix, views);
        if (plane == 0) {
            // the textures are in other places of the atlas after reloading
            CompletableFuture<Void> reloading = context.computeOnClient(Minecraft::reloadResourcePacks);
            context.waitFor(client -> reloading.isDone() && client.gui.overlay() == null, 1200);
            BufferedImage reloaded = takePictures(x, "one_way_reloaded" + suffix, new float[][]{views[0]}).getFirst();
            double difference = getDifference(expected.getFirst(), reloaded);
            LOGGER.info("one_way{}: after reloading it differs in {} %", suffix, difference * 100);
            if (difference > 0.002) {
                errors.add("one_way%s: after reloading it differs in %.2f %%".formatted(suffix, difference * 100));
            }
        }
        for (int i = 0; i < views.length; i++) {
            double difference = getDifference(expected.get(i), actual.get(i));
            LOGGER.info("one_way{}: picture {} differs in {} %", suffix, i, difference * 100);
            if (difference > 0.002) {
                errors.add("one_way%s: picture %s differs in %.2f %%".formatted(suffix, i, difference * 100));
            }
        }
        context.runOnClient(client -> {
            for (int y = 0; y < HEIGHT; y++) {
                StringBuilder line = new StringBuilder();
                for (int z = 6; z >= -5; z--) {
                    int sideX = z >= 0 ? x : x + DISTANCE;
                    line.append(" %s/%s".formatted(
                        getLight(client.level, new BlockPos(reference + 1, GROUND + y, z)),
                        getLight(client.level, new BlockPos(sideX + 1, GROUND + y, z))));
                }
                LOGGER.info("one_way{}: light at height {} (expected/actual):{}", suffix, y, line);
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
    private void testDifferentBlocks(int x, double plane, String suffix, boolean isOneWay) {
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
        helper.onServer(server -> {
            if (isOneWay) {
                connectOneWay(server.overworld(), x, plane);
            }
            else {
                connect(server.overworld(), x, plane);
            }
        });
        context.waitTicks(30);
        // the first half of the views is in front of the portal that leads to the other cave
        int errorCount = countWrongTargets(x, plane, suffix, isOneWay ? Arrays.copyOf(views, 5) : views);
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
        for (int i = 0; i < (suffix.startsWith("_one_way") ? views.length : views.length * 2); i += step) {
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
