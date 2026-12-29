package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.core.render.PortalOcclusion;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.lighting.ViewShading;
import qouteall.q_misc_util.my_util.DQuaternion;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * A labyrinth where every dead end is a portal to another dead end.
 * The portals that are hidden by walls should not be rendered. This must not change the picture.
 */
public class LabyrinthTest implements FabricClientGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("LabyrinthTest");
    
    /** The number of cells in both directions */
    private static final int SIZE = Integer.getInteger("immptl.test.labyrinthSize", 13);
    /** Three blocks of space and a wall */
    private static final int CELL = 4;
    private static final int HEIGHT = 3;
    private static final int POSITION_NUM = Integer.getInteger("immptl.test.labyrinthPositions", 16);
    private static final int FRAMES_PER_TICK = 4;
    private static final int MEASURED_TICKS = 5;
    private static final int WALKED_TICKS = 50;
    private static final int DESTINATION_OFFSET = 500;
    /** The light of blocks always flickers a little. */
    private static final int MAX_COLOR_DIFFERENCE = 16;
    /** In percent */
    private static final double MAX_DIFFERENCE = 0.02;
    
    private record Cell(int x, int z) {
        private Cell offset(Direction direction) {
            return new Cell(x + direction.getStepX(), z + direction.getStepZ());
        }
        
        private boolean isInside() {
            return x >= 0 && x < SIZE && z >= 0 && z < SIZE;
        }
        
        private Vec3 center() {
            return new Vec3(x * CELL + 2.5, GROUND + HEIGHT / 2.0, z * CELL + 2.5);
        }
    }
    
    /** The times are in milliseconds. */
    private record Measurement(double frameTime, double renderedPortals, List<int[]> frames) {}
    
    /** The width of the captured pictures */
    private static volatile int width;
    
    private final Random random = new Random(1);
    @SuppressWarnings("unchecked")
    private final Set<Direction>[][] openings = new Set[SIZE][SIZE];
    private final List<Cell> deadEnds = new ArrayList<>();
    private boolean isBuilt = false;
    
    @Override
    public void runTest(ClientGameTestContext context) {
        generate();
        try (SceneHelper helper = new SceneHelper(context)) {
            context.runOnClient(client -> {
                client.options.renderDistance().set(8);
                client.options.broadcastOptions();
                client.options.enableVsync().set(false);
                client.options.framerateLimit().set(260);
                // Otherwise the frame rate is limited because nothing is pressed.
                client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            });
            helper.command("gamerule spawn_mobs false");
            helper.scene("labyrinth_positions", x -> {
                buildOnce(helper);
                comparePositions(helper);
            });
            helper.scene("labyrinth_walk", x -> {
                buildOnce(helper);
                compareWalk(helper);
            });
            helper.scene("labyrinth_corner", x -> compareAppearing(helper, x, "corner", tick -> new Vec3(tick, 0, 0)));
            helper.scene("labyrinth_turn", x -> compareAppearing(helper, x, "turn", tick -> Vec3.ZERO));
            helper.scene("labyrinth_window", x -> checkWindow(helper, x));
        }
        finally {
            IPCGlobal.usePortalOcclusionCulling = true;
        }
    }
    
    /** The algorithm of Prim makes many dead ends. */
    private void generate() {
        for (Set<Direction>[] row : openings) {
            Arrays.setAll(row, i -> EnumSet.noneOf(Direction.class));
        }
        List<Cell> border = new ArrayList<>(List.of(new Cell(SIZE / 2, SIZE / 2)));
        Set<Cell> connected = new HashSet<>(border);
        while (!border.isEmpty()) {
            Cell cell = border.get(random.nextInt(border.size()));
            List<Direction> directions = Direction.Plane.HORIZONTAL.stream()
                .filter(direction -> cell.offset(direction).isInside() && !connected.contains(cell.offset(direction)))
                .toList();
            if (directions.isEmpty()) {
                border.remove(cell);
                continue;
            }
            Direction direction = directions.get(random.nextInt(directions.size()));
            Cell next = cell.offset(direction);
            openings[cell.x][cell.z].add(direction);
            openings[next.x][next.z].add(direction.getOpposite());
            connected.add(next);
            border.add(next);
        }
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                if (openings[x][z].size() == 1) {
                    deadEnds.add(new Cell(x, z));
                }
            }
        }
        Collections.shuffle(deadEnds, random);
        if (deadEnds.size() % 2 == 1) {
            deadEnds.removeLast();
        }
        LOGGER.info("The labyrinth has {} portals", deadEnds.size());
    }
    
    private void buildOnce(SceneHelper helper) {
        if (!isBuilt) {
            helper.onServer(server -> build(server.overworld()));
            isBuilt = true;
        }
    }
    
    private void build(ServerLevel level) {
        int length = SIZE * CELL;
        fill(level, new BlockPos(0, GROUND - 1, 0), new BlockPos(length, GROUND - 1, length), Blocks.POLISHED_ANDESITE);
        fill(level, new BlockPos(0, GROUND + HEIGHT, 0), new BlockPos(length, GROUND + HEIGHT, length), Blocks.STONE_BRICKS);
        DyeColor[] colors = DyeColor.values();
        for (int x = 0; x <= length; x++) {
            for (int z = 0; z <= length; z++) {
                boolean isWall = x % CELL == 0 || z % CELL == 0;
                // every wall has another color
                Block block = !isWall ? Blocks.AIR :
                    Blocks.CONCRETE.pick(colors[Math.floorMod(x / CELL * 7 + z / CELL * 3 + (x % CELL == 0 ? 5 : 0), 16)]);
                fill(level, new BlockPos(x, GROUND, z), new BlockPos(x, GROUND + HEIGHT - 1, z), block);
            }
        }
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                BlockPos center = BlockPos.containing(new Cell(x, z).center());
                level.setBlockAndUpdate(center.atY(GROUND + HEIGHT), Blocks.SEA_LANTERN.defaultBlockState());
                for (Direction direction : openings[x][z]) {
                    BlockPos middle = center.relative(direction, 2);
                    BlockPos side = new BlockPos(direction.getStepZ(), 0, direction.getStepX());
                    fill(level, middle.offset(side).atY(GROUND), middle.subtract(side).atY(GROUND + HEIGHT - 1), Blocks.AIR);
                }
            }
        }
        for (int i = 0; i < deadEnds.size(); i += 2) {
            connect(level, deadEnds.get(i), deadEnds.get(i + 1));
        }
    }
    
    /** The portals are on the walls at the ends. */
    private void connect(ServerLevel level, Cell a, Cell b) {
        Vec3 directionA = getOpening(a).getUnitVec3();
        Vec3 directionB = getOpening(b).getUnitVec3();
        spawnPortal(
            level, a.center().subtract(directionA.scale(1.5)), 3, HEIGHT,
            Level.OVERWORLD, b.center().subtract(directionB.scale(1.5)),
            portal -> {
                portal.setAxisW(new Vec3(0, 1, 0).cross(directionA));
                portal.setRotation(DQuaternion.rotationByDegrees(
                    new Vec3(0, 1, 0), getAngle(directionB) - getAngle(directionA.reverse())
                ));
                PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE);
            }
        );
    }
    
    private static double getAngle(Vec3 direction) {
        return Math.toDegrees(Math.atan2(-direction.z, direction.x));
    }
    
    private Direction getOpening(Cell cell) {
        return openings[cell.x][cell.z].iterator().next();
    }
    
    private void comparePositions(SceneHelper helper) {
        ClientGameTestContext context = helper.context;
        double[] sums = new double[4];
        double maxDifference = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < POSITION_NUM; i++) {
            Vec3 pos = new Cell(random.nextInt(SIZE), random.nextInt(SIZE)).center()
                .add(random.nextDouble(2.2) - 1.1, 0, random.nextDouble(2.2) - 1.1);
            helper.movePlayer(pos.x, GROUND, pos.z, random.nextInt(360) - 180, random.nextInt(40) - 20);
            helper.waitForRendering();
            
            Measurement expected = measure(helper, false, MEASURED_TICKS);
            Measurement actual = measure(helper, true, MEASURED_TICKS);
            double difference = getDifference(expected.frames.getLast(), actual.frames.getLast());
            maxDifference = Math.max(maxDifference, difference);
            if (difference > MAX_DIFFERENCE) {
                errors.add("position %s: %s %%".formatted(i, difference));
                save("labyrinth_%s_expected".formatted(i), expected.frames.getLast());
                save("labyrinth_%s_actual".formatted(i), actual.frames.getLast());
            }
            LOGGER.info(
                "position {}: {} portals in {} ms -> {} portals in {} ms, difference {} %", i,
                format(expected.renderedPortals), format(expected.frameTime),
                format(actual.renderedPortals), format(actual.frameTime), difference
            );
            double[] values = {
                expected.renderedPortals, expected.frameTime, actual.renderedPortals, actual.frameTime
            };
            for (int j = 0; j < values.length; j++) {
                sums[j] += values[j] / POSITION_NUM;
            }
        }
        helper.screenshot("labyrinth");
        logLoading(helper);
        LOGGER.info(
            "average: {} portals in {} ms -> {} portals in {} ms, difference at most {} %",
            format(sums[0]), format(sums[1]), format(sums[2]), format(sums[3]), maxDifference
        );
        if (!errors.isEmpty()) {
            throw new AssertionError("Something visible was not rendered: " + errors);
        }
        if (sums[2] > sums[0] / 2) {
            throw new AssertionError("Too many hidden portals are rendered: " + sums[2]);
        }
    }
    
    private static void logLoading(SceneHelper helper) {
        helper.onServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            int chunkNum = 0;
            for (ServerLevel level : server.getAllLevels()) {
                chunkNum += level.getChunkSource().getLoadedChunksCount();
            }
            LOGGER.info(
                "{} chunks are loaded, {} chunks are sent to the player, a tick of the server takes {} ms",
                chunkNum, ImmPtlChunkTracking.getPlayerInfo(player).loadedChunks,
                format(server.getAverageTickTimeNanos() / 1.0E6)
            );
        });
    }
    
    /** Walks through some portals, with view bobbing. */
    private void compareWalk(SceneHelper helper) {
        ClientGameTestContext context = helper.context;
        double maxDifference = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Cell cell = deadEnds.get(i * 2);
            Vec3 direction = getOpening(cell).getUnitVec3();
            Vec3 start = cell.center().add(direction.scale(1.2));
            // not straight ahead, so that the player looks around the corners
            float yaw = (float) Math.toDegrees(Math.atan2(direction.x, -direction.z)) + 10;
            List<Measurement> measurements = new ArrayList<>();
            for (boolean isCulling : new boolean[]{false, true}) {
                helper.movePlayer(start.x, GROUND, start.z, yaw, 0);
                helper.waitForRendering();
                context.runOnClient(client -> {
                    SeamlessnessTest.resetAnimations(client.player);
                    // the walls keep the shading of the last rotated portal for some time
                    ViewShading.reset();
                });
                context.getInput().holdKey(options -> options.keyUp);
                measurements.add(measure(helper, isCulling, WALKED_TICKS));
                context.getInput().releaseKey(options -> options.keyUp);
                context.waitTicks(5);
            }
            List<int[]> expected = measurements.getFirst().frames;
            List<int[]> actual = measurements.getLast().frames;
            int differentFrames = 0;
            for (int j = 0; j < Math.min(expected.size(), actual.size()); j++) {
                double difference = getDifference(expected.get(j), actual.get(j));
                maxDifference = Math.max(maxDifference, difference);
                if (difference > MAX_DIFFERENCE) {
                    differentFrames++;
                    if (differentFrames == 1) {
                        errors.add("walk %s frame %s: %s %%".formatted(i, j, difference));
                        save("labyrinth_walk_%s_expected".formatted(i), expected.get(j));
                        save("labyrinth_walk_%s_actual".formatted(i), actual.get(j));
                    }
                }
            }
            LOGGER.info(
                "walk {}: {} portals in {} ms -> {} portals in {} ms, {} of {} frames are different", i,
                format(measurements.getFirst().renderedPortals), format(measurements.getFirst().frameTime),
                format(measurements.getLast().renderedPortals), format(measurements.getLast().frameTime),
                differentFrames, expected.size()
            );
        }
        if (!errors.isEmpty()) {
            throw new AssertionError("Something visible was not rendered while walking: " + errors);
        }
    }
    
    /**
     * The player comes around the corner of a white wall, or the player turns around.
     * The world in the portal must be there immediately, although nobody has ever looked at it.
     *
     * @param movement returns the offset of the player
     */
    private static void compareAppearing(SceneHelper helper, int x, String name, IntFunction<Vec3> movement) {
        ClientGameTestContext context = helper.context;
        boolean isTurning = name.equals("turn");
        Vec3 start = new Vec3(x, GROUND, 14);
        helper.movePlayer(start.x, start.y, start.z, 180, 0);
        helper.waitForRendering();
        buildHiddenPortal(helper, x, !isTurning, () -> {
            helper.movePlayer(start.x, start.y, start.z, isTurning ? 0 : 180, 0);
            helper.waitForRendering();
        });
        
        List<List<int[]>> passes = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            List<CompletableFuture<int[]>> frames = new ArrayList<>();
            FrameTime.framesPerTick = FRAMES_PER_TICK;
            FrameTime.frameOffset = 0;
            FrameTime.frameListener = frame -> frames.add(capture());
            for (int tick = 0; tick <= 24; tick++) {
                Vec3 pos = start.add(movement.apply(tick));
                float yaw = isTurning && tick >= 4 ? 180 : isTurning ? 0 : 180;
                context.runOnClient(client -> {
                    client.player.setDeltaMovement(Vec3.ZERO);
                    client.player.setPos(pos);
                    client.player.setYRot(yaw);
                });
                context.waitTick();
            }
            FrameTime.frameListener = null;
            FrameTime.framesPerTick = 0;
            FrameTime.partialTick = null;
            while (!context.computeOnClient(client -> frames.stream().allMatch(CompletableFuture::isDone))) {
                context.waitTick();
            }
            passes.add(frames.stream().map(CompletableFuture::join).toList());
            helper.movePlayer(start.x, start.y, start.z, isTurning ? 0 : 180, 0);
            context.waitTicks(20);
        }
        
        int differentFrames = 0;
        double maxDifference = 0;
        for (int i = 0; i < Math.min(passes.get(0).size(), passes.get(1).size()); i++) {
            double difference = getDifference(passes.get(0).get(i), passes.get(1).get(i));
            maxDifference = Math.max(maxDifference, difference);
            if (difference > getMaxDifference()) {
                differentFrames++;
                if (differentFrames == 1) {
                    save("labyrinth_%s_expected".formatted(name), passes.get(1).get(i));
                    save("labyrinth_%s_actual".formatted(name), passes.get(0).get(i));
                }
            }
        }
        LOGGER.info(
            "{}: {} of {} frames are different the first time, at most {} %",
            name, differentFrames, passes.getFirst().size(), format(maxDifference)
        );
        if (differentFrames > 0) {
            throw new AssertionError("%s: the world in the portal appears %s frames later".formatted(name, differentFrames));
        }
    }
    
    /** The portal is on a red wall and leads to a blue wall. */
    private static void buildHiddenPortal(SceneHelper helper, int x, boolean hasCover, Runnable beforeSpawning) {
        // the sections of the walls are only built when the player looks at them
        helper.onServer(server -> buildWalls(server.overworld(), x, false));
        helper.waitForRendering();
        waitForMilliseconds(helper, 500);
        if (hasCover) {
            helper.onServer(server -> buildWalls(server.overworld(), x, true));
            helper.waitForRendering();
        }
        // new blocks don't hide the portal immediately
        waitForMilliseconds(helper, 1500);
        beforeSpawning.run();
        helper.onServer(server -> spawnPortal(
            server.overworld(), new Vec3(x, GROUND + 2.5, 0), 6, 5,
            Level.OVERWORLD, new Vec3(x + DESTINATION_OFFSET, GROUND + 2.5, 0), portal -> {}
        ));
        helper.waitForRendering();
        waitForMilliseconds(helper, 500);
    }
    
    /** The ticks of a test are shorter than normal. */
    private static void waitForMilliseconds(SceneHelper helper, int duration) {
        long endTime = System.nanoTime() + duration * 1_000_000L;
        while (System.nanoTime() < endTime) {
            helper.context.waitTick();
        }
    }
    
    private static void buildWalls(ServerLevel level, int x, boolean hasCover) {
        fill(level, new BlockPos(x - 24, GROUND, -1), new BlockPos(x + 24, GROUND + 12, -1), Blocks.CONCRETE.red());
        if (hasCover) {
            fill(level, new BlockPos(x - 24, GROUND, 8), new BlockPos(x + 6, GROUND + 12, 8), Blocks.CONCRETE.white());
        }
        int destinationX = x + DESTINATION_OFFSET;
        fill(
            level, new BlockPos(destinationX - 24, GROUND, -5), new BlockPos(destinationX + 24, GROUND + 12, -5),
            Blocks.CONCRETE.blue()
        );
        for (int i = -24; i <= 24; i += 3) {
            fill(
                level, new BlockPos(destinationX + i, GROUND, -4), new BlockPos(destinationX + i, GROUND + 12, -4),
                Blocks.CONCRETE.yellow()
            );
        }
    }
    
    /** Only a small part of the portal is visible, through a hole. The rest is not rendered. */
    private static void checkWindow(SceneHelper helper, int x) {
        ClientGameTestContext context = helper.context;
        helper.movePlayer(x + 0.5, GROUND, 14, 180, 0);
        helper.waitForRendering();
        buildHiddenPortal(helper, x, true, () -> {});
        helper.onServer(server ->
            server.overworld().setBlockAndUpdate(new BlockPos(x, GROUND + 1, 8), Blocks.AIR.defaultBlockState())
        );
        helper.waitForRendering();
        for (double offset : new double[]{0, 0.4, 1.5, 3}) {
            helper.movePlayer(x + 0.5 + offset, GROUND, 14 - offset, 180, 0);
            context.waitTicks(10);
            Measurement expected = measure(helper, false, MEASURED_TICKS);
            Measurement actual = measure(helper, true, MEASURED_TICKS);
            double difference = getDifference(expected.frames.getLast(), actual.frames.getLast());
            double visiblePart = context.computeOnClient(client -> {
                Portal portal = CHelper.getClientNearbyPortals(20).findFirst().orElseThrow();
                PortalOcclusion.VisibleArea area = PortalOcclusion.getVisibleArea(portal);
                return area == null ? 1 : (area.maxW() - area.minW()) * (area.maxH() - area.minH()) /
                    (portal.getWidth() * portal.getHeight());
            });
            LOGGER.info("window {}: {} of the portal is rendered, difference {} %", offset, format(visiblePart), difference);
            if (difference > getMaxDifference()) {
                save("labyrinth_window_expected", expected.frames.getLast());
                save("labyrinth_window_actual", actual.frames.getLast());
                throw new AssertionError("Something visible was not rendered: %s %%".formatted(difference));
            }
            if (visiblePart > 0.45) {
                throw new AssertionError("Too much of the portal is rendered: " + visiblePart);
            }
        }
    }
    
    private static Measurement measure(SceneHelper helper, boolean isCulling, int ticks) {
        ClientGameTestContext context = helper.context;
        IPCGlobal.usePortalOcclusionCulling = isCulling;
        FrameTime.framesPerTick = FRAMES_PER_TICK;
        FrameTime.frameOffset = 0;
        context.waitTicks(2);
        List<CompletableFuture<int[]>> frames = new ArrayList<>();
        long[] lastTime = {0};
        long[] time = {0};
        int[] counts = {0, 0, 0};
        boolean isWalking = ticks == WALKED_TICKS;
        FrameTime.frameListener = frame -> {
            long now = System.nanoTime();
            if (frame != 0) {
                // the time of a tick is not included
                time[0] += now - lastTime[0];
                counts[0]++;
            }
            counts[1] += RenderStates.portalsRenderedThisFrame;
            counts[2]++;
            if (isWalking || counts[2] == ticks * FRAMES_PER_TICK) {
                frames.add(capture());
            }
            lastTime[0] = System.nanoTime();
        };
        for (int i = 0; counts[2] < ticks * FRAMES_PER_TICK; i++) {
            context.waitTick();
        }
        FrameTime.frameListener = null;
        FrameTime.framesPerTick = 0;
        FrameTime.partialTick = null;
        while (!context.computeOnClient(client -> frames.stream().allMatch(CompletableFuture::isDone))) {
            context.waitTick();
        }
        return new Measurement(
            time[0] / 1.0E6 / counts[0], (double) counts[1] / counts[2],
            frames.stream().map(CompletableFuture::join).toList()
        );
    }
    
    private static CompletableFuture<int[]> capture() {
        CompletableFuture<int[]> result = new CompletableFuture<>();
        Screenshot.takeScreenshot(Minecraft.getInstance().gameRenderer.mainRenderTarget(), 2, image -> {
            try (image) {
                width = image.getWidth();
                result.complete(image.getPixels());
            }
        });
        return result;
    }
    
    /** The pictures of shader packs are not always the same. */
    private static double getMaxDifference() {
        return IrisInterface.invoker.isShaders() ? 0.5 : MAX_DIFFERENCE;
    }
    
    /** @return the percentage of different pixels */
    private static double getDifference(int[] a, int[] b) {
        int count = 0;
        for (int i = 0; i < a.length; i++) {
            for (int shift = 0; shift < 24; shift += 8) {
                if (Math.abs((a[i] >> shift & 255) - (b[i] >> shift & 255)) > MAX_COLOR_DIFFERENCE) {
                    count++;
                    break;
                }
            }
        }
        return count * 100.0 / a.length;
    }
    
    private static void save(String name, int[] pixels) {
        BufferedImage image = new BufferedImage(width, pixels.length / width, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, image.getHeight(), pixels, 0, width);
        try {
            Path directory = Files.createDirectories(FabricLoader.getInstance().getGameDir().resolve("screenshots"));
            ImageIO.write(image, "png", directory.resolve(name + ".png").toFile());
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
    
    private static String format(double number) {
        return String.format(Locale.ROOT, "%.2f", number);
    }
}
