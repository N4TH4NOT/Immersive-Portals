package qouteall.imm_ptl.test.client;

import com.mojang.blaze3d.audio.Channel;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import qouteall.imm_ptl.core.ducks.IEChannel;
import qouteall.imm_ptl.core.mixin.client.sound.IESoundManager;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;
import qouteall.imm_ptl.test.mixin.SoundEngineAccessor;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Listens to sounds in a room that is larger than the wall it's in.
 */
public class CrossPortalSoundTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("sound", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    // the portal is on a thick wall
                    fill(level, new BlockPos(x - 6, GROUND, -14), new BlockPos(x + 6, GROUND + 5, -5), Blocks.STONE);
                    // the room
                    fill(level, new BlockPos(x + 94, GROUND, -20), new BlockPos(x + 106, GROUND + 6, -4), Blocks.STONE);
                    fill(level, new BlockPos(x + 95, GROUND, -19), new BlockPos(x + 105, GROUND + 5, -5), Blocks.AIR);
                    fill(level, new BlockPos(x + 99, GROUND, -4), new BlockPos(x + 101, GROUND + 2, -4), Blocks.AIR);
                    // a pillar
                    fill(level, new BlockPos(x + 102, GROUND, -9), new BlockPos(x + 104, GROUND + 5, -9), Blocks.STONE);
                    spawnPortal(
                        level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3,
                        level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4),
                        portal -> PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE)
                    );
                });
                helper.movePlayer(x + 0.5, GROUND, -1, 180, 0);
                helper.waitForRendering();
                
                Vec3 visible = new Vec3(x + 100.5, GROUND + 1, -12.5);
                expectPosition(context, visible, visible.subtract(100, 0, 0), 0.001);
                if (SoundMods.IS_SOUND_PHYSICS_LOADED) {
                    expectOcclusion(context, visible.subtract(100, 0, 0), false);
                    // the pillar is in the way
                    expectOcclusion(context, new Vec3(x + 3.2, GROUND + 1, -12.5), true);
                    // the wall next to the portal
                    expectOcclusion(context, new Vec3(x - 5, GROUND + 1, -8), true);
                }
                
                // The sound goes around the edge of the portal. It gets nearer to its position without portals.
                Vec3 hidden = new Vec3(x + 95.5, GROUND + 1, -6);
                context.runOnClient(client -> {
                    Vec3 result = CrossPortalSound.getApparentPosition(client.level, hidden);
                    Vec3 offset = result.subtract(client.player.getEyePosition());
                    if (result.x < x - 5 || result.x > x + 0.5 || offset.length() < 6 || offset.length() > 8) {
                        throw new AssertionError("Wrong position of the hidden sound: " + offset);
                    }
                });
                
                // a long sound
                helper.onServer(server -> server.overworld().playSound(
                    null, visible.x, visible.y, visible.z, SoundEvents.MUSIC_DISC_CAT.value(), SoundSource.RECORDS, 1, 1
                ));
                context.waitTicks(20);
                if (!context.computeOnClient(client -> getMusic(client) != null)) {
                    throw new AssertionError("The sound behind the portal is not being played");
                }
                expectChannelPosition(context, visible.subtract(100, 0, 0));
                context.getInput().holdKeyFor(options -> options.keyUp, 30);
                context.waitTicks(5);
                context.runOnClient(client -> {
                    if (client.player.getX() < x + 50) {
                        throw new AssertionError(
                            "The player did not go through the portal. Position: " + client.player.position()
                        );
                    }
                });
                expectChannelPosition(context, visible);
                helper.command("stopsound @a");
            });
        }
    }
    
    private static void expectPosition(
        ClientGameTestContext context, Vec3 soundPos, Vec3 expected, double tolerance
    ) {
        context.runOnClient(client -> {
            Vec3 result = CrossPortalSound.getApparentPosition(client.level, soundPos);
            if (result == null || result.distanceTo(expected) > tolerance) {
                throw new AssertionError("Expected the sound at %s but it's at %s".formatted(expected, result));
            }
        });
    }
    
    private static void expectOcclusion(ClientGameTestContext context, Vec3 apparentPos, boolean isOccluded) {
        context.runOnClient(client -> {
            double occlusion = SoundMods.getOcclusion(apparentPos, client.player.getEyePosition());
            if (occlusion > 0 != isOccluded) {
                throw new AssertionError("Wrong occlusion of the sound at %s: %s".formatted(apparentPos, occlusion));
            }
        });
    }
    
    private static ChannelAccess.ChannelHandle getMusic(Minecraft client) {
        Map<SoundInstance, ChannelAccess.ChannelHandle> channels =
            ((SoundEngineAccessor) ((IESoundManager) client.getSoundManager()).ip_getSoundEngine())
                .ip_getInstanceToChannel();
        return channels.entrySet().stream()
            .filter(entry -> entry.getKey().getSource() == SoundSource.RECORDS)
            .map(Map.Entry::getValue).findFirst().orElse(null);
    }
    
    /** Checks the position that OpenAL uses. */
    private static void expectChannelPosition(ClientGameTestContext context, Vec3 expected) {
        CompletableFuture<Vec3> future = new CompletableFuture<>();
        context.runOnClient(client -> {
            ChannelAccess.ChannelHandle music = getMusic(client);
            if (music == null) {
                throw new AssertionError("The sound is not being played anymore");
            }
            music.execute(channel -> future.complete(getPosition(channel)));
        });
        context.waitFor(client -> future.isDone());
        // Sound Physics Remastered may move the sound a bit
        double tolerance = SoundMods.IS_SOUND_PHYSICS_LOADED ? 3 : 0.01;
        if (future.join().distanceTo(expected) > tolerance) {
            throw new AssertionError("Expected the channel at %s but it's at %s".formatted(expected, future.join()));
        }
    }
    
    private static Vec3 getPosition(Channel channel) {
        float[] x = new float[1];
        float[] y = new float[1];
        float[] z = new float[1];
        AL10.alGetSource3f(((IEChannel) channel).ip_getSource(), AL10.AL_POSITION, x, y, z);
        return new Vec3(x[0], y[0], z[0]);
    }
}
