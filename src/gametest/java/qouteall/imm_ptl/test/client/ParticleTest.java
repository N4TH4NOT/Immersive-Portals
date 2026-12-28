package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.FlameParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;

import java.util.Map;
import java.util.function.Predicate;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * The particles of Minecraft and of other mods near a portal. They should be on both sides
 * and never in the places behind the portal, which are filled with blocks.
 * {@link SmoothnessTest} compares their picture.
 */
public class ParticleTest implements FabricClientGameTest {
    private static final double HALF_WIDTH = 1.5;
    
    private SceneHelper helper;
    
    /** @param other in front of the place that is seen through the portal, which means at negative z */
    private record Count(int near, int other, int hidden) {}
    
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            this.helper = helper;
            helper.command("gamerule spawn_mobs false");
            helper.scene("lingering_potion", x -> {
                setUp(x, Level.OVERWORLD);
                helper.onServer(server -> {
                    AreaEffectCloud cloud = new AreaEffectCloud(server.overworld(), x + 0.5, GROUND, 0.4);
                    cloud.setRadius(1.4F);
                    cloud.setDuration(200);
                    cloud.setWaitTime(0);
                    server.overworld().addFreshEntity(cloud);
                });
                context.waitTicks(40);
                helper.screenshot("lingering_potion");
                expectOnBothSides("the potion", count(x, Level.OVERWORLD, particle -> true));
            });
            helper.scene("destroyed_block", x -> {
                setUp(x, Level.NETHER);
                // it touches the portal
                BlockPos pos = new BlockPos(destinationX(x, Level.NETHER), GROUND_IN_NETHER + 1, -1);
                helper.onServer(server -> server.getLevel(Level.NETHER).setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                context.waitTicks(20);
                helper.onServer(server -> server.getLevel(Level.NETHER).destroyBlock(pos, false));
                helper.connection.waitForClientboundPackets();
                context.waitTicks(4);
                helper.screenshot("destroyed_block");
                expectOnBothSides("the block", count(x, Level.NETHER, particle -> particle instanceof TerrainParticle));
            });
            for (ResourceKey<Level> dimension : new ResourceKey[]{Level.OVERWORLD, Level.NETHER}) {
                helper.scene("seen_through_portal_" + dimension.identifier().getPath(), x -> {
                    setUp(x, dimension);
                    int destinationX = destinationX(x, dimension);
                    int ground = dimension == Level.NETHER ? GROUND_IN_NETHER : GROUND;
                    helper.onServer(server -> server.getLevel(dimension).sendParticles(
                        ParticleTypes.NOTE, destinationX + 0.5, ground + 1.5, -3, 10, 0.5, 0.5, 0.5, 0
                    ));
                    helper.connection.waitForClientboundPackets();
                    context.waitTicks(2);
                    if (count(x, dimension, particle -> true).other == 0) {
                        throw new AssertionError("The server doesn't send the particles to the other side");
                    }
                    
                    context.runOnClient(client -> client.particleEngine.clearParticles());
                    helper.onServer(server -> fill(
                        server.getLevel(dimension), new BlockPos(destinationX - 1, ground, -4),
                        new BlockPos(destinationX + 1, ground, -2), Blocks.TORCH
                    ));
                    context.waitTicks(100);
                    helper.screenshot("torches");
                    if (count(x, dimension, particle -> particle instanceof FlameParticle).other == 0) {
                        throw new AssertionError("The torches on the other side have no flame");
                    }
                });
            }
            if (FabricLoader.getInstance().isModLoaded("footprintparticle")) {
                helper.scene("footprints", x -> {
                    setUp(x, Level.OVERWORLD);
                    context.getInput().holdKey(options -> options.keyUp);
                    context.waitTicks(36);
                    context.getInput().releaseKey(options -> options.keyUp);
                    context.runOnClient(client -> client.player.setYRot(0));
                    context.waitTicks(5);
                    helper.screenshot("footprints");
                    expectOnBothSides("the player", count(
                        x, Level.OVERWORLD, particle -> particle.getClass().getName().contains("footprintparticle")
                    ));
                });
            }
        }
    }
    
    private static final int GROUND_IN_NETHER = 100;
    
    private static int destinationX(int x, ResourceKey<Level> dimension) {
        return dimension == Level.NETHER ? x : x + 100;
    }
    
    /** The player looks at a portal. There are blocks directly behind both sides of it. */
    private void setUp(int x, ResourceKey<Level> dimension) {
        int destinationX = destinationX(x, dimension);
        int ground = dimension == Level.NETHER ? GROUND_IN_NETHER : GROUND;
        helper.onServer(server -> {
            ServerLevel origin = server.overworld();
            ServerLevel destination = server.getLevel(dimension);
            fill(origin, new BlockPos(x - 4, GROUND - 1, -1), new BlockPos(x + 4, GROUND - 1, 7), Blocks.SNOW_BLOCK);
            fill(origin, new BlockPos(x - 2, GROUND, -1), new BlockPos(x + 2, GROUND + 3, -1), Blocks.CONCRETE.red());
            fill(destination, new BlockPos(destinationX - 4, ground - 1, -8), new BlockPos(destinationX + 4, ground + 4, 0), Blocks.AIR);
            fill(destination, new BlockPos(destinationX - 4, ground - 1, -8), new BlockPos(destinationX + 4, ground - 1, 0), Blocks.SNOW_BLOCK);
            fill(destination, new BlockPos(destinationX - 2, ground, 0), new BlockPos(destinationX + 2, ground + 3, 0), Blocks.CONCRETE.red());
            spawnPortal(
                origin, new Vec3(x + 0.5, GROUND + 1.5, 0), HALF_WIDTH * 2, 3,
                dimension, new Vec3(destinationX + 0.5, ground + 1.5, 0),
                portal -> PortalManipulation.completeBiWayBiFacedPortal(portal, p -> {}, p -> {}, Portal.ENTITY_TYPE)
            );
        });
        helper.movePlayer(x + 0.5, GROUND, 4, 180, 15);
        helper.waitForRendering();
        helper.context.runOnClient(client -> client.particleEngine.clearParticles());
    }
    
    private static void expectOnBothSides(String source, Count count) {
        if (count.near == 0 || count.other == 0 || count.hidden > 0) {
            throw new AssertionError("The particles of %s are in the wrong places: %s".formatted(source, count));
        }
    }
    
    private Count count(int x, ResourceKey<Level> dimension, Predicate<Particle> filter) {
        int destinationX = destinationX(x, dimension);
        return helper.context.computeOnClient(client -> {
            int near = 0;
            int other = 0;
            int hidden = 0;
            for (ParticleGroup<?> group : getGroups(client).values()) {
                for (Particle particle : group.particles) {
                    if (!filter.test(particle)) {
                        continue;
                    }
                    IEPortalParticle ie = (IEPortalParticle) particle;
                    Vec3 pos = ie.ip_getPos();
                    ResourceKey<Level> level = ie.ip_getLevel().dimension();
                    if (level == Level.OVERWORLD && Math.abs(pos.x - x - 0.5) < HALF_WIDTH) {
                        if (pos.z >= 0) near++;
                        else hidden++;
                    }
                    if (level == dimension && Math.abs(pos.x - destinationX - 0.5) < HALF_WIDTH) {
                        if (pos.z <= 0) other++;
                        else hidden++;
                    }
                }
            }
            return new Count(near, other, hidden);
        });
    }
    
    @SuppressWarnings("unchecked")
    private static Map<?, ParticleGroup<?>> getGroups(Minecraft client) {
        try {
            var field = ParticleEngine.class.getDeclaredField("particles");
            field.setAccessible(true);
            return (Map<?, ParticleGroup<?>>) field.get(client.particleEngine);
        }
        catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
