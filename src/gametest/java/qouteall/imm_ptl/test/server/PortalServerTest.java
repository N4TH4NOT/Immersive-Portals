package qouteall.imm_ptl.test.server;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.core.portal.nether_portal.BreakablePortalEntity;
import qouteall.imm_ptl.test.TestPortals;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.List;
import java.util.Objects;

/** Tests that don't need a client. */
public class PortalServerTest {
    private static ItemEntity spawnFlyingItem(GameTestHelper helper, Vec3 pos, Vec3 velocity) {
        ItemEntity item = helper.spawnItem(Items.DIAMOND, pos);
        item.setNoGravity(true);
        item.setDeltaMovement(velocity);
        return item;
    }
    
    private static void assertNear(GameTestHelper helper, Vec3 expected, Vec3 actual, double tolerance, String name) {
        helper.assertTrue(
            expected.distanceTo(actual) <= tolerance, "%s should be %s but it is %s".formatted(name, expected, actual)
        );
    }
    
    /** The portal turns the velocity from negative z to negative x. */
    @GameTest
    public void entityGoesThroughRotatedPortal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 destination = helper.absoluteVec(new Vec3(5, 5.5, 2));
        TestPortals.spawnPortal(
            level, helper.absoluteVec(new Vec3(2, 1.5, 4)), 2, 2, level.dimension(), destination,
            portal -> portal.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), 90))
        );
        ItemEntity item = spawnFlyingItem(helper, new Vec3(2, 1.5, 5.5), new Vec3(0, 0, -0.3));
        helper.succeedWhen(() -> {
            helper.assertTrue(item.getX() < destination.x, "The item should be behind the destination");
            // the item keeps its height relative to the portal
            assertNear(
                helper, destination, new Vec3(destination.x, item.getY(), item.getZ()), 0.3, "The position"
            );
            Vec3 direction = item.getDeltaMovement().normalize();
            assertNear(helper, new Vec3(-1, 0, 0), direction, 0.1, "The direction");
        });
    }
    
    /** Without crossing the portal area, the entity must not be teleported. */
    @GameTest
    public void entityMissesPortal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestPortals.spawnPortal(
            level, helper.absoluteVec(new Vec3(2, 1.5, 4)), 2, 2,
            level.dimension(), helper.absoluteVec(new Vec3(5, 5.5, 2)), portal -> {}
        );
        ItemEntity item = spawnFlyingItem(helper, new Vec3(4, 1.5, 6), new Vec3(0, 0, -0.3));
        double x = item.getX();
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(item.position().z < helper.absoluteVec(new Vec3(0, 0, 4)).z, "The item should have moved");
            helper.assertTrue(Math.abs(item.getX() - x) < 0.01, "The item should not be teleported");
            helper.succeed();
        });
    }
    
    @GameTest(maxTicks = 200)
    public void entityGoesToNether(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel nether = Objects.requireNonNull(level.getServer().getLevel(Level.NETHER));
        Vec3 origin = helper.absoluteVec(new Vec3(4, 2.5, 4));
        Vec3 destination = new Vec3(origin.x, 80, origin.z);
        BlockPos destinationBlock = BlockPos.containing(destination);
        ChunkPos chunkPos = ChunkPos.containing(destinationBlock);
        nether.setChunkForced(chunkPos.x(), chunkPos.z(), true);
        TestPortals.fill(nether, destinationBlock.offset(-3, -3, -6), destinationBlock.offset(3, 3, 3), Blocks.AIR);
        TestPortals.spawnPortal(level, origin, 3, 3, Level.NETHER, destination, portal -> {});
        ItemEntity item = spawnFlyingItem(helper, new Vec3(4, 2.5, 5.5), new Vec3(0, 0, -0.2));
        helper.succeedWhen(() -> {
            Entity inNether = nether.getEntity(item.getUUID());
            helper.assertTrue(inNether != null, "The item should be in the Nether");
            helper.assertTrue(level.getEntity(item.getUUID()) == null, "The item should not be in the old dimension");
            helper.assertTrue(inNether.position().distanceTo(destination) < 4, "The item is at " + inNether.position());
            inNether.discard();
            nether.setChunkForced(chunkPos.x(), chunkPos.z(), false);
        });
    }
    
    /** The data that are saved with the world must restore the same portal. */
    @GameTest
    public void portalDataAreSaved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Portal portal = TestPortals.createPortal(
            level, helper.absoluteVec(new Vec3(4, 4, 4)), 3, 2, Level.END, new Vec3(1.5, 70.25, -3)
        );
        DQuaternion rotation = DQuaternion.rotationByDegrees(new Vec3(1, 2, 3).normalize(), 40);
        portal.setRotationTransformationD(rotation);
        portal.setScaling(2.5);
        portal.setTeleportChangesGravity(true);
        portal.setFuseView(true);
        portal.portalTag = "test";
        
        CompoundTag tag = portal.writePortalDataToNbt();
        Portal copy = Objects.requireNonNull(Portal.ENTITY_TYPE.create(level, EntitySpawnReason.LOAD));
        copy.setPos(portal.position());
        copy.readPortalDataFromNbt(tag);
        
        helper.assertTrue(copy.isPortalValid(), "The portal should be valid");
        CompoundTag newTag = copy.writePortalDataToNbt();
        for (String key : List.of("rotationA", "rotationB", "rotationC", "rotationD")) {
            // the rotation is normalized when reading
            helper.assertTrue(
                Math.abs(tag.getDoubleOr(key, 0) - newTag.getDoubleOr(key, 0)) < 1e-6, "The rotation should be the same"
            );
            tag.remove(key);
            newTag.remove(key);
        }
        helper.assertValueEqual(tag, newTag, "the portal data");
        helper.assertValueEqual(Level.END, copy.getDestDim(), "the destination dimension");
        assertNear(helper, portal.getDestPos(), copy.getDestPos(), 1e-6, "The destination");
        Vec3 point = portal.getOriginPos().add(0.5, 0.25, 0.75);
        assertNear(helper, portal.transformPoint(point), copy.transformPoint(point), 1e-6, "The transformed point");
        helper.succeed();
    }
    
    @GameTest
    public void biWayPortalIsConsistent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Portal portal = TestPortals.spawnPortal(
            level, helper.absoluteVec(new Vec3(2, 2, 2)), 2, 2,
            level.dimension(), helper.absoluteVec(new Vec3(5, 5, 5)),
            p -> p.setRotationTransformationD(DQuaternion.rotationByDegrees(new Vec3(1, 0, 0), 90))
        );
        Portal reverse = PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE);
        Vec3 point = portal.getOriginPos().add(0.5, 0.25, 0.75);
        assertNear(helper, point, reverse.transformPoint(portal.transformPoint(point)), 1e-6, "The point");
        helper.succeed();
    }
    
    /**
     * Lights a frame, then breaks it.
     * The ticks of the test server are very short, but the other threads that generate chunks are not faster.
     */
    @GameTest(maxTicks = 100000)
    public void netherPortalIsGeneratedAndBroken(GameTestHelper helper) {
        for (int x = 2; x <= 5; x++) {
            for (int y = 1; y <= 5; y++) {
                boolean isFrame = x == 2 || x == 5 || y == 1 || y == 5;
                helper.setBlock(x, y, 4, isFrame ? Blocks.OBSIDIAN : Blocks.AIR);
            }
        }
        helper.setBlock(3, 2, 4, Blocks.FIRE);
        
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertValueEqual(2, getBreakablePortals(helper).size(), "the number of portals"))
            .thenExecute(() -> {
                for (BreakablePortalEntity portal : getBreakablePortals(helper)) {
                    helper.assertValueEqual(Level.NETHER, portal.getDestDim(), "the destination dimension");
                    helper.assertValueEqual(2.0, portal.getWidth(), "the width");
                    helper.assertValueEqual(3.0, portal.getHeight(), "the height");
                }
                helper.destroyBlock(new BlockPos(2, 3, 4));
            })
            .thenWaitUntil(() -> {
                helper.assertValueEqual(0, getBreakablePortals(helper).size(), "the number of portals");
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 3, 4));
            })
            .thenSucceed();
    }
    
    private static List<BreakablePortalEntity> getBreakablePortals(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(
            BreakablePortalEntity.class, helper.getBounds().inflate(1), portal -> !portal.isRemoved()
        );
    }
}
