package qouteall.imm_ptl.test.client;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.compat.GravityChangerInterface;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.function.Function;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/**
 * Goes through portals that change the gravity direction.
 * It does nothing when Gravity Changer is not installed. Use {@code -Penable_gravity_changer=true}
 */
public class GravityChangerTest implements FabricClientGameTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GravityChangerInterface.invoker.isGravityChangerPresent()) {
            LOGGER.info("Skipping the test because Gravity Changer is not installed");
            return;
        }
        
        try (SceneHelper helper = new SceneHelper(context)) {
            // The rotation axis is the walking direction. The player then stands on a wall.
            helper.scene("roll", x -> testGravityChange(
                context, helper, "roll", x, new Vec3(0, 0, 1), 90, new Vec3(x + 100.5, GROUND + 40.5, -4)
            ));
            helper.scene("upside_down", x -> testGravityChange(
                context, helper, "upside_down", x, new Vec3(0, 0, 1), 180, new Vec3(x + 100.5, GROUND + 40.5, -4)
            ));
            // The player then walks upwards or downwards.
            helper.scene("pitch_up", x -> testGravityChange(
                context, helper, "pitch_up", x, new Vec3(1, 0, 0), 90, new Vec3(x + 100.5, GROUND + 40, 0.5)
            ));
            helper.scene("pitch_down", x -> testGravityChange(
                context, helper, "pitch_down", x, new Vec3(1, 0, 0), -90, new Vec3(x + 100.5, GROUND + 40, 0.5)
            ));
            
            // The gravity is not changed by the portal and it's not the normal one.
            helper.scene("inverted_player", x -> {
                Vec3 from = new Vec3(x + 0.5, GROUND + 40.5, -4);
                Vec3 to = new Vec3(x + 100.5, GROUND + 40.5, -4);
                DQuaternion inverted = DQuaternion.rotationByDegrees(new Vec3(0, 0, 1), 180);
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    buildRoom(level, from, inverted, Blocks.CONCRETE.red());
                    buildRoom(level, to, inverted, Blocks.CONCRETE.blue());
                    spawnPortal(level, from, 3, 3, level.dimension(), to,
                        p -> PortalManipulation.completeBiWayPortal(p, Portal.ENTITY_TYPE));
                    GravityChangerInterface.invoker.setBaseGravityDirectionServer(
                        server.getPlayerList().getPlayers().getFirst(), Direction.UP
                    );
                });
                context.waitTicks(3);
                helper.movePlayer(x + 0.5, GROUND + 42, -1.0, 180, 0);
                helper.waitForRendering();
                helper.walkThroughPortal("inverted_player", 238);
                expectPlayer(context, helper, to, inverted, Direction.UP);
                resetGravity(helper);
            });
        }
    }
    
    private static void testGravityChange(
        ClientGameTestContext context, SceneHelper helper, String name,
        int x, Vec3 axis, double degrees, Vec3 destination
    ) {
        DQuaternion rotation = DQuaternion.rotationByDegrees(axis, degrees);
        Direction newGravity = Direction.getApproximateNearest(rotation.rotate(new Vec3(0, -1, 0)));
        
        helper.onServer(server -> {
            ServerLevel level = server.overworld();
            buildRoom(level, destination, rotation, Blocks.CONCRETE.blue());
            spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), destination, p -> {
                p.setRotationTransformationD(rotation);
                p.setTeleportChangesGravity(true);
                PortalManipulation.completeBiWayPortal(p, Portal.ENTITY_TYPE);
            });
        });
        helper.movePlayer(x + 0.5, GROUND, -1.0, 180, 0);
        helper.waitForRendering();
        helper.walkThroughPortal(name, 238);
        expectPlayer(context, helper, destination, rotation, newGravity);
        // the view must not be rolled
        checkHue(helper.screenshot(name + "_floor"), 0.1, 0.8, 92, "the floor of the room");
        
        // go back
        context.getInput().holdKeyFor(options -> options.keyDown, 50);
        context.waitTicks(15);
        checkHue(helper.screenshot(name + "_returned"), 0.5, 0.45, 238, "the wall of the room");
        expectPlayer(context, helper, new Vec3(x + 0.5, GROUND + 1.5, -4), DQuaternion.identity, Direction.DOWN);
        resetGravity(helper);
    }
    
    /** Builds a closed room with a green floor. The rotation is the one of the portal in the room. */
    private static void buildRoom(ServerLevel level, Vec3 portalPos, DQuaternion rotation, Block wall) {
        // these are relative to the center of the portal
        for (int right = -7; right <= 7; right++) {
            for (int up = -2; up <= 8; up++) {
                for (int back = -17; back <= 5; back++) {
                    Block block;
                    if (up == -2) {
                        block = Blocks.CONCRETE.lime();
                    }
                    else if (back == -17) {
                        block = wall;
                    }
                    else if (Math.abs(right) == 7 || up == 8 || back == 5) {
                        block = Blocks.GLOWSTONE;
                    }
                    else {
                        continue;
                    }
                    Vec3 pos = portalPos.add(rotation.rotate(new Vec3(right, up, back + 0.5)));
                    level.setBlockAndUpdate(BlockPos.containing(pos), block.defaultBlockState());
                }
            }
        }
    }
    
    private static void resetGravity(SceneHelper helper) {
        helper.onServer(server -> GravityChangerInterface.invoker.setBaseGravityDirectionServer(
            server.getPlayerList().getPlayers().getFirst(), Direction.DOWN
        ));
        helper.context.waitTicks(3);
    }
    
    /** Checks that the player stands on the floor on both sides. */
    private static void expectPlayer(
        ClientGameTestContext context, SceneHelper helper, Vec3 portalPos, DQuaternion rotation, Direction gravity
    ) {
        Function<Player, Vec3> check = player -> {
            Direction actualGravity = GravityChangerInterface.invoker.getGravityDirection(player);
            Vec3 relativePos = rotation.getConjugated().rotate(player.position().subtract(portalPos));
            if (actualGravity != gravity || !player.onGround()
                || Math.abs(relativePos.x) > 0.2 || Math.abs(relativePos.y + 1.5) > 0.01
            ) {
                throw new AssertionError("%s Expected gravity %s but found %s. On ground: %s Position: %s Relative: %s"
                    .formatted(player, gravity, actualGravity, player.onGround(), player.position(), relativePos));
            }
            return player.position();
        };
        Vec3 clientPos = context.computeOnClient(client -> check.apply(client.player));
        Vec3 serverPos = helper.server.computeOnServer(
            server -> check.apply(server.getPlayerList().getPlayers().getFirst())
        );
        if (clientPos.distanceTo(serverPos) > 0.5) {
            throw new AssertionError("The player position is not synchronized: %s %s".formatted(clientPos, serverPos));
        }
    }
}
