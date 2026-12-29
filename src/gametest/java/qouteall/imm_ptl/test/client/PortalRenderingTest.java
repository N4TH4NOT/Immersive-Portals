package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.portal.BreakableMirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalExtension;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.awt.Color;
import java.awt.image.BufferedImage;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;
import static qouteall.imm_ptl.test.client.SceneHelper.checkColor;
import static qouteall.imm_ptl.test.client.SceneHelper.checkHue;
import static qouteall.imm_ptl.test.client.SceneHelper.checkWhite;
import static qouteall.imm_ptl.test.TestPortals.fill;
import static qouteall.imm_ptl.test.client.SceneHelper.getColor;
import static qouteall.imm_ptl.test.TestPortals.spawnPortal;

/**
 * Checks the image of the worlds behind portals.
 */
public class PortalRenderingTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context)) {
            helper.scene("same_dimension", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 6, GROUND, -12), new BlockPos(x + 6, GROUND + 10, -12), Blocks.CONCRETE.blue());
                    fill(level, new BlockPos(x + 94, GROUND, -12), new BlockPos(x + 106, GROUND + 10, -12), Blocks.CONCRETE.red());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("same_dimension");
                checkHue(image, 0.5, 0.45, 0, "the red wall through the portal");
                checkHue(image, 0.32, 0.3, 238, "the blue wall beside the portal");
            });
            
            // The portals are exactly on the surface of a wall.
            helper.scene("on_wall", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 4, GROUND, -5), new BlockPos(x + 4, GROUND + 4, -5), Blocks.CONCRETE.red());
                    fill(level, new BlockPos(x + 92, GROUND, -8), new BlockPos(x + 108, GROUND + 10, -8), Blocks.CONCRETE.blue());
                    spawnPortal(level, new Vec3(x - 1.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 98.5, GROUND + 1.5, -4), p -> {});
                    spawnPortal(level, new Vec3(x + 2.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 102.5, GROUND + 1.5, -4),
                        p -> PortalExtension.get(p).flickersOnBlocks = true);
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("on_wall");
                double seamless = getRedRatio(image, 0.24, 0.42);
                double flickering = getRedRatio(image, 0.58, 0.76);
                if (seamless > 0 || flickering < 0.05) {
                    throw new AssertionError("Visible part of the wall: %s, with flickering: %s".formatted(seamless, flickering));
                }
            });
            helper.scene("nether", x -> {
                helper.onServer(server -> {
                    ServerLevel nether = server.getLevel(Level.NETHER);
                    fill(nether, new BlockPos(x - 8, 100, -16), new BlockPos(x + 8, 110, 4), Blocks.AIR);
                    fill(nether, new BlockPos(x - 8, 99, -16), new BlockPos(x + 8, 99, 4), Blocks.NETHER_BRICKS);
                    fill(nether, new BlockPos(x - 2, 100, -10), new BlockPos(x + 2, 100, -10), Blocks.GLOWSTONE);
                    spawnPortal(server.overworld(), new Vec3(x + 0.5, GROUND + 1.5, -3), 4, 3, Level.NETHER, new Vec3(x + 0.5, 101.5, -3), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("nether");
                checkHue(image, 0.5, 0.58, 32, "the glowstone in the Nether");
                checkHue(image, 0.1, 0.65, 87, "the grass beside the portal");
            });
            
            helper.scene("end", x -> {
                helper.onServer(server -> {
                    ServerLevel end = server.getLevel(Level.END);
                    fill(end, new BlockPos(x - 8, 99, -16), new BlockPos(x + 8, 99, 4), Blocks.END_STONE);
                    fill(end, new BlockPos(x - 2, 100, -10), new BlockPos(x + 2, 101, -10), Blocks.PURPUR_BLOCK);
                    spawnPortal(server.overworld(), new Vec3(x + 0.5, GROUND + 1.5, -3), 4, 3, Level.END, new Vec3(x + 0.5, 101.5, -3), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("end");
                checkHue(image, 0.45, 0.45, 267, "the purpur blocks in the End");
                checkHue(image, 0.1, 0.65, 87, "the grass beside the portal");
            });
            
            helper.scene("recursive", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 3, GROUND, -4), new BlockPos(x - 3, GROUND + 3, 4), Blocks.CONCRETE.yellow());
                    fill(level, new BlockPos(x + 3, GROUND, -4), new BlockPos(x + 3, GROUND + 3, 4), Blocks.CONCRETE.lime());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 0.5, GROUND + 1.5, 4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 1.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("recursive");
                checkHue(image, 0.2, 0.4, 42, "the yellow wall");
                checkHue(image, 0.41, 0.46, 42, "the yellow wall through the portal");
                checkHue(image, 0.59, 0.46, 92, "the lime wall through the portal");
            });
            
            helper.scene("mirror", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 3, GROUND, 4), new BlockPos(x, GROUND + 3, 4), Blocks.CONCRETE.yellow());
                    fill(level, new BlockPos(x + 1, GROUND, 4), new BlockPos(x + 3, GROUND + 3, 4), Blocks.CONCRETE.lime());
                    fill(level, new BlockPos(x - 2, GROUND, -5), new BlockPos(x + 2, GROUND + 3, -5), Blocks.GLASS);
                    BreakableMirror.createMirror(level, new BlockPos(x, GROUND + 1, -5), Direction.SOUTH);
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("mirror");
                checkHue(image, 0.487, 0.4, 42, "the yellow wall in the mirror");
                checkHue(image, 0.58, 0.42, 92, "the lime wall in the mirror");
            });
            
            helper.scene("scaled", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 96, GROUND, -10), new BlockPos(x + 104, GROUND, -8), Blocks.CONCRETE.orange());
                    spawnPortal(level, new Vec3(x - 1.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 3, -4), p -> p.setScaling(2));
                    spawnPortal(level, new Vec3(x + 2.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 0.75, -4), p -> p.setScaling(0.5));
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("scaled");
                checkHue(image, 0.08, 0.63, 87, "the grass beside the portals");
                checkHue(image, 0.33, 0.66, 26, "the platform through the enlarging portal");
                checkHue(image, 0.675, 0.54, 26, "the platform through the shrinking portal");
                checkHue(image, 0.5, 0.7, 87, "the grass between the portals");
            });
            
            helper.scene("rotated", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 97, GROUND, -10), new BlockPos(x + 104, GROUND + 1, -8), Blocks.CONCRETE.orange());
                    fill(level, new BlockPos(x + 97, GROUND + 2, -10), new BlockPos(x + 97, GROUND + 6, -8), Blocks.CONCRETE.purple());
                    spawnPortal(level, new Vec3(x - 1.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4),
                        p -> p.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(0, 0, 1), 90)));
                    spawnPortal(level, new Vec3(x + 2.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4),
                        p -> p.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), 45)));
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("rotated");
                checkHue(image, 0.2, 0.5, 87, "the ground rotated around the z axis");
                checkHue(image, 0.366, 0.52, 26, "the platform rotated around the z axis");
                checkHue(image, 0.64, 0.37, 273, "the pillar rotated around the y axis");
                checkHue(image, 0.69, 0.57, 26, "the platform rotated around the y axis");
            });
            
            helper.scene("round_and_fuse_view", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 94, GROUND, -12), new BlockPos(x + 106, GROUND + 10, -12), Blocks.CONCRETE.red());
                    spawnPortal(level, new Vec3(x - 1.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4),
                        p -> PortalManipulation.makePortalRound(p, 30));
                    fill(level, new BlockPos(x + 101, GROUND, -7), new BlockPos(x + 101, GROUND + 1, -7), Blocks.GOLD_BLOCK);
                    fill(level, new BlockPos(x + 2, GROUND, -7), new BlockPos(x + 2, GROUND + 4, -7), Blocks.DIAMOND_BLOCK);
                    spawnPortal(level, new Vec3(x + 2.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4),
                        p -> p.setFuseView(true));
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("round_and_fuse_view");
                checkHue(image, 0.32, 0.42, 0, "the red wall through the round portal");
                checkHue(image, 0.746, 0.42, 0, "the red wall through the fuse view portal");
                checkHue(image, 0.69, 0.56, 45, "the gold blocks through the fuse view portal");
                // The view inside the portal cannot be fused with the outer view when using shaders
                if (!IrisInterface.invoker.isShaders()) {
                    checkHue(image, 0.62, 0.5, 175, "the diamond blocks behind the fuse view portal");
                }
            });
            
            helper.scene("translucent", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 94, GROUND, -12), new BlockPos(x + 106, GROUND + 6, -12), Blocks.CONCRETE.white());
                    fill(level, new BlockPos(x + 99, GROUND, -8), new BlockPos(x + 100, GROUND + 3, -8), Blocks.STAINED_GLASS.red());
                    fill(level, new BlockPos(x + 101, GROUND - 1, -10), new BlockPos(x + 104, GROUND - 1, -5), Blocks.WATER);
                    fill(level, new BlockPos(x, GROUND, -3), new BlockPos(x + 1, GROUND + 1, -3), Blocks.STAINED_GLASS.lime());
                    fill(level, new BlockPos(x - 3, GROUND, -7), new BlockPos(x - 2, GROUND + 3, -7), Blocks.STAINED_GLASS.blue());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 4, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 1.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("translucent");
                checkHue(image, 0.33, 0.4, 222, "the blue glass beside the portal");
                checkWhite(image, 0.6, 0.36, "the white wall through the portal");
            });
            
            helper.scene("entities", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 94, GROUND, -12), new BlockPos(x + 106, GROUND + 6, -12), Blocks.CONCRETE.white());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 4, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                });
                helper.command("summon cow %s %s -7.0 {NoAI:1b}".formatted(x + 101.5, GROUND));
                helper.command("summon armor_stand %s %s -4.0 {Rotation:[90f,0f]}".formatted(x + 99.5, GROUND));
                helper.command("summon cow %s %s -3.7 {NoAI:1b,Rotation:[180f,0f]}".formatted(x + 1.5, GROUND));
                helper.command("setblock %s %s -7 chest".formatted(x + 100, GROUND));
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("entities");
                checkWhite(image, 0.4, 0.35, "the white wall through the portal");
                checkHue(image, 0.49, 0.62, 35, "the chest through the portal");
            });
            
            helper.scene("lamps", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 1, GROUND, 0), new BlockPos(x + 1, GROUND + 1, 0), Blocks.CONCRETE.yellow());
                    fill(level, new BlockPos(x - 1, GROUND, -2), new BlockPos(x - 1, GROUND, -2), Blocks.CONCRETE.red());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 5, 3, level.dimension(), new Vec3(x + 0.5, GROUND + 1.5, 4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 3.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("lamps");
                checkHue(image, 0.65, 0.5, 42, "the yellow blocks");
                checkHue(image, 0.54, 0.52, 42, "the yellow blocks through the portal");
                checkHue(image, 0.41, 0.65, 0, "the red block");
            });
            
            helper.scene("facing_mirrors", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 3, GROUND, 5), new BlockPos(x + 3, GROUND + 3, 5), Blocks.GLASS);
                    fill(level, new BlockPos(x - 3, GROUND, -5), new BlockPos(x + 3, GROUND + 3, -5), Blocks.GLASS);
                    fill(level, new BlockPos(x + 2, GROUND, 1), new BlockPos(x + 2, GROUND + 1, 1), Blocks.CONCRETE.red());
                    BreakableMirror.createMirror(level, new BlockPos(x, GROUND + 1, -5), Direction.SOUTH);
                    BreakableMirror.createMirror(level, new BlockPos(x, GROUND + 1, 5), Direction.NORTH);
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 170, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("facing_mirrors");
                checkHue(image, 0.66, 0.54, 0, "the red blocks in the mirror");
            });
            
            helper.scene("block_outline", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 98, GROUND, -6), new BlockPos(x + 102, GROUND + 2, -6), Blocks.CONCRETE.white());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -2), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("block_outline");
                checkWhite(image, 0.5, 0.3, "the white wall through the portal");
            });
            
            helper.scene("third_person", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 94, GROUND, 3), new BlockPos(x + 106, GROUND + 6, 3), Blocks.CONCRETE.red());
                    // a pair of portals: the player stands before it and the third-person camera is behind it
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 2, 1), 5, 4, level.dimension(), new Vec3(x + 100.5, GROUND + 2, 1), p -> {
                        p.setOrientation(new Vec3(-1, 0, 0), new Vec3(0, 1, 0));
                        PortalManipulation.completeBiWayPortal(p, Portal.ENTITY_TYPE);
                    });
                    fill(level, new BlockPos(x - 6, GROUND, -8), new BlockPos(x + 6, GROUND + 4, -8), Blocks.CONCRETE.blue());
                });
                helper.movePlayer(x + 0.5, GROUND, 0.0, 180, 0);
                context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("third_person");
                checkHue(image, 0.34, 0.37, 238, "the blue wall");
                context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
            });
            
            helper.scene("glowing_and_particles", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 4, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                    fill(level, new BlockPos(x + 99, GROUND, -7), new BlockPos(x + 99, GROUND, -7), Blocks.CAMPFIRE);
                    fill(level, new BlockPos(x + 101, GROUND, -6), new BlockPos(x + 101, GROUND, -6), Blocks.TORCH);
                });
                helper.command("summon pig %s %s -7.0 {NoAI:1b,Glowing:1b}".formatted(x + 101.5, GROUND));
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                context.waitTicks(40);
                BufferedImage image = helper.screenshot("glowing_and_particles");
                checkHue(image, 0.42, 0.663, 35, "the campfire through the portal");
                checkHue(image, 0.54, 0.63, 0, "the pig through the portal");
            });
            
            helper.scene("underwater", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x - 6, GROUND, -12), new BlockPos(x + 6, GROUND + 5, 4), Blocks.GLASS);
                    fill(level, new BlockPos(x - 5, GROUND, -11), new BlockPos(x + 5, GROUND + 5, 3), Blocks.WATER);
                    fill(level, new BlockPos(x - 4, GROUND, -9), new BlockPos(x - 4, GROUND + 3, -9), Blocks.CONCRETE.yellow());
                    fill(level, new BlockPos(x + 94, GROUND, -12), new BlockPos(x + 106, GROUND + 6, -12), Blocks.CONCRETE.red());
                });
                helper.command("gamemode spectator @a");
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                // Iris does not render the sky in the color of the water
                Color waterColor = getColor(helper.screenshot("underwater_without_portal"), 0.7, 0.4);
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                    spawnPortal(level, new Vec3(x + 200.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 0.5, GROUND + 1.5, -4), p -> {});
                });
                helper.command("gamemode spectator @a");
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("underwater_to_air");
                checkHue(image, 0.5, 0.45, 0, "the red wall outside the water");
                checkColor(image, 0.7, 0.4, waterColor, "the water beside the portal");
                helper.command("gamemode creative @a");
                helper.movePlayer(x + 200.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.screenshot("air_to_underwater");
            });
            
            helper.scene("sky_and_rain", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    // it looks up to the sky
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 4, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 50, -4),
                        p -> p.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(1, 0, 0), 60)));
                });
                helper.command("time set midnight");
                helper.movePlayer(x + 0.5, GROUND, 0.5, 180, 0);
                helper.waitForRendering();
                helper.screenshot("night_sky");
                helper.command("time set noon");
                helper.command("weather rain");
                context.waitTicks(120);
                helper.screenshot("rain");
                helper.command("weather clear");
                context.waitTicks(120);
            });
            
            helper.scene("touching", x -> {
                helper.onServer(server -> {
                    ServerLevel level = server.overworld();
                    fill(level, new BlockPos(x + 94, GROUND, -12), new BlockPos(x + 106, GROUND + 10, -12), Blocks.CONCRETE.red());
                    spawnPortal(level, new Vec3(x + 0.5, GROUND + 1.5, -4), 3, 3, level.dimension(), new Vec3(x + 100.5, GROUND + 1.5, -4), p -> {});
                });
                helper.movePlayer(x + 0.5, GROUND, -3.97, 180, 0);
                helper.waitForRendering();
                BufferedImage image = helper.screenshot("touching");
                checkHue(image, 0.5, 0.45, 0, "the red wall through the portal");
                checkHue(image, 0.2, 0.4, 0, "the red wall through the portal");
                helper.movePlayer(x + 0.5, GROUND, -3.97, 100, 0);
                context.waitTicks(5);
                BufferedImage sideImage = helper.screenshot("touching_side");
                checkHue(sideImage, 0.9, 0.45, 0, "the red wall through the portal");
                checkHue(sideImage, 0.3, 0.7, 87, "the grass");
            });
        }
    }
    
    /** How much of the area is red. The coordinates are between 0 and 1. */
    private static double getRedRatio(BufferedImage image, double fromX, double toX) {
        int number = 0;
        int red = 0;
        for (int x = (int) (fromX * image.getWidth()); x < toX * image.getWidth(); x++) {
            for (int y = (int) (0.42 * image.getHeight()); y < 0.58 * image.getHeight(); y++) {
                Color color = new Color(image.getRGB(x, y));
                number++;
                if (color.getRed() > color.getBlue()) {
                    red++;
                }
            }
        }
        return (double) red / number;
    }
}
