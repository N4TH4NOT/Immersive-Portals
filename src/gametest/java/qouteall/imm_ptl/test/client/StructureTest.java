package qouteall.imm_ptl.test.client;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;

import java.nio.file.Path;
import java.util.List;

import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Visits houses that were generated together with the terrain. They are larger on the inside.
 * The structure is in {@code examples/folded_house}.
 */
public class StructureTest implements FabricClientGameTest {
    private static final ResourceKey<Level> DIMENSION = ResourceKey.create(
        Registries.DIMENSION, Identifier.fromNamespaceAndPath("immersive_portals_test", "folded_houses")
    );
    private static final int SURFACE = -40;
    
    /** @param normal the direction from the door to the outside */
    private record House(Vec3 door, Vec3 normal, Vec3 room) {}
    
    @Override
    public void runTest(ClientGameTestContext context) {
        try (SceneHelper helper = new SceneHelper(context, false, true)) {
            String file = System.getProperty("immptl.test.writeFoldedHouse");
            if (file != null) {
                helper.onServer(server -> FoldedHouse.write(server.overworld(), new BlockPos(5, GROUND, 5), Path.of(file)));
                return;
            }
            
            for (int i = 0; i < 2; i++) {
                int searchX = i * 3000;
                helper.scene("folded_house_" + i, x -> visitHouse(context, helper, "folded_house_" + searchX, searchX));
            }
        }
    }
    
    private static void visitHouse(ClientGameTestContext context, SceneHelper helper, String name, int searchX) {
        BlockPos pos = helper.server.computeOnServer(server -> {
            ServerLevel level = server.getLevel(DIMENSION);
            Holder<Structure> structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(
                ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath("folded_house", "folded_house"))
            );
            return level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(structure), new BlockPos(searchX, 0, 0), 20, false
            ).getFirst();
        });
        helper.movePlayer(DIMENSION, pos.getX(), SURFACE + 10, pos.getZ(), 0, 0);
        helper.waitForRendering();
        
        House house = helper.server.computeOnServer(server -> {
            ServerLevel level = server.getLevel(DIMENSION);
            List<Portal> portals = level.getEntitiesOfClass(
                Portal.class, new AABB(pos).inflate(40), portal -> portal.getOriginPos().y > SURFACE
            );
            if (portals.size() != 1) {
                throw new AssertionError("Expected one portal at the surface but found " + portals);
            }
            Portal portal = portals.getFirst();
            return new House(portal.getOriginPos(), portal.getNormal(), portal.getDestPos());
        });
        if (Math.abs(house.door.y - (SURFACE + 1.5)) > 0.001 || house.door.distanceTo(new Vec3(
            house.room.x, house.door.y, house.room.z)) > 5.001 || Math.abs(house.door.y - house.room.y - 9) > 0.001
        ) {
            throw new AssertionError("The portal does not belong to the house: " + house);
        }
        
        float yaw = (float) Math.toDegrees(Math.atan2(house.normal.x, -house.normal.z));
        Vec3 start = house.door.add(house.normal.scale(5));
        helper.movePlayer(DIMENSION, start.x, SURFACE, start.z, yaw, 0);
        helper.waitForRendering();
        helper.screenshot(name + "_outside");
        
        // The room is longer than the house.
        context.getInput().holdKeyFor(options -> options.keyUp, 100);
        context.waitTicks(10);
        expectPosition(context, house.room.subtract(house.normal.scale(14.7)), name + "_room");
        context.getInput().lookAt(yaw + 180, 0);
        context.waitTicks(5);
        helper.screenshot(name + "_inside");
        
        context.getInput().holdKeyFor(options -> options.keyUp, 100);
        context.waitTicks(10);
        context.runOnClient(client -> {
            Vec3 position = client.player.position();
            if (position.y != SURFACE || position.subtract(house.door).dot(house.normal) < 3) {
                throw new AssertionError("The player did not leave the house: " + position);
            }
        });
    }
    
    private static void expectPosition(ClientGameTestContext context, Vec3 expected, String name) {
        context.runOnClient(client -> {
            Vec3 position = client.player.position();
            if (position.distanceTo(new Vec3(expected.x, expected.y - 1.5, expected.z)) > 0.1) {
                throw new AssertionError("%s: the player should be at %s but it's at %s".formatted(name, expected, position));
            }
        });
    }
}
