package qouteall.imm_ptl.test.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.portal.TeleportTransition;
import qouteall.imm_ptl.core.ClientWorldLoader;
import net.minecraft.client.Options;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;
import qouteall.q_misc_util.my_util.DQuaternion;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.test.mixin.ClientAvatarStateAccessor;
import qouteall.imm_ptl.core.ducks.IEChunkMap;
import qouteall.imm_ptl.test.mixin.ServerEntityAccessor;
import qouteall.imm_ptl.test.mixin.ServerGamePacketListenerAccessor;
import qouteall.imm_ptl.test.mixin.TrackedEntityAccessor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static qouteall.imm_ptl.test.TestPortals.spawnPortal;
import static qouteall.imm_ptl.test.client.SceneHelper.GROUND;

/**
 * Does the same movements in a normal corridor and in a corridor that is divided by a portal.
 * The player should not be able to notice any difference, so all pictures and values must be the same.
 */
public class SeamlessnessTest implements FabricClientGameTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    private static final int PORTAL_Z = -4;
    private static final int START_Z = 9;
    private static final int END_Z = -24;
    /** The distance between the two parts of the corridor that is divided by the portal */
    private static final int PART_DISTANCE = 100;
    
    private record Frame(Map<String, Double> values, int[] pixels, int width) {}
    
    private record Recording(List<Frame> frames) {}
    
    /** What happens in every tick. */
    private interface Action {
        void run(int tick, Corridor corridor);
    }
    
    /** The entity whose movement is compared. */
    private interface Subject {
        Entity get(Minecraft client);
    }
    
    /** How the part of the corridor behind the portal is placed. */
    private enum Kind {
        STRAIGHT("", 0, Level.OVERWORLD),
        TURNING_RIGHT("_turning", 1, Level.OVERWORLD),
        TURNING_LEFT("_turning", -1, Level.OVERWORLD),
        OTHER_DIMENSION("_dimension", 0, ResourceKey.create(
            Registries.DIMENSION, Identifier.fromNamespaceAndPath("immersive_portals_test", "overworld_copy")
        )),
        /**
         * There are only full blocks behind the portal.
         * The pictures are not compared because these blocks make the visible blocks next to them a bit darker.
         */
        IN_WALL("_in_wall", 0, Level.OVERWORLD);
        
        final String suffix;
        final int quarterTurns;
        final ResourceKey<Level> dimension;
        
        Kind(String suffix, int quarterTurns, ResourceKey<Level> dimension) {
            this.suffix = suffix;
            this.quarterTurns = quarterTurns;
            this.dimension = dimension;
        }
    }
    
    /**
     * A corridor along the z axis. The scenes use coordinates that are relative to it.
     * If it has a portal then the part behind the portal is far away and may have another direction.
     *
     * @param kind null if there is no portal
     */
    private record Corridor(int x, @Nullable Kind kind) {
        int quarterTurns() {
            return kind == null ? 0 : kind.quarterTurns;
        }
        
        ResourceKey<Level> dimension(boolean isInSecondPart) {
            return isInSecondPart ? kind.dimension : Level.OVERWORLD;
        }
        
        Vec3 partOrigin() {
            boolean turned = quarterTurns() % 2 != 0;
            // keep the blocks aligned
            return new Vec3(x + PART_DISTANCE + (turned ? 0 : 0.5), GROUND, PORTAL_Z + (turned ? 0.5 : 0));
        }
        
        boolean isInSecondPart(Vec3 pos) {
            return kind != null && pos.x > x + PART_DISTANCE / 2;
        }
        
        static Vec3 turn(Vec3 vec, int quarterTurns) {
            return switch (Math.floorMod(quarterTurns, 4)) {
                case 1 -> new Vec3(-vec.z, vec.y, vec.x);
                case 2 -> new Vec3(-vec.x, vec.y, -vec.z);
                case 3 -> new Vec3(vec.z, vec.y, -vec.x);
                default -> vec;
            };
        }
        
        Vec3 toWorld(Vec3 pos, boolean isInSecondPart) {
            return isInSecondPart ?
                turn(pos.subtract(0.5, GROUND, PORTAL_Z), quarterTurns()).add(partOrigin()) : pos.add(x, 0, 0);
        }
        
        Vec3 fromWorld(Vec3 pos) {
            return isInSecondPart(pos) ?
                turn(pos.subtract(partOrigin()), -quarterTurns()).add(0.5, GROUND, PORTAL_Z) : pos.subtract(x, 0, 0);
        }
        
        float yawOffset(Vec3 pos) {
            return isInSecondPart(pos) ? quarterTurns() * 90 : 0;
        }
        
        void fill(ServerLevel level, boolean isInSecondPart, BlockPos from, BlockPos to, Block block) {
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                level.setBlockAndUpdate(
                    BlockPos.containing(toWorld(Vec3.atCenterOf(pos), isInSecondPart)), block.defaultBlockState()
                );
            }
        }
        
        void build(MinecraftServer server) {
            ServerLevel level = server.overworld();
            if (kind == null) {
                buildPart(level, false, START_Z, END_Z);
                return;
            }
            buildPart(level, false, START_Z, PORTAL_Z);
            buildWrongPart(level, false, PORTAL_Z - 1, END_Z);
            ServerLevel secondLevel = server.getLevel(kind.dimension);
            buildPart(secondLevel, true, PORTAL_Z - 1, END_Z);
            buildWrongPart(secondLevel, true, START_Z, PORTAL_Z);
            spawnPortal(
                level, new Vec3(x + 0.5, GROUND + 1.5, PORTAL_Z), 3, 3,
                kind.dimension, partOrigin().add(0, 1.5, 0),
                portal -> {
                    if (quarterTurns() != 0) {
                        portal.setRotation(DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), -90 * quarterTurns()));
                    }
                    PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE);
                }
            );
        }
        
        /** It has a pattern that depends on z. It's completely closed, so the sky is not visible. */
        private void buildPart(ServerLevel level, boolean second, int fromZ, int toZ) {
            Block[] floors = {Blocks.CONCRETE.lime(), Blocks.CONCRETE.white(), Blocks.CONCRETE.blue()};
            Block[] walls = {
                Blocks.CONCRETE.yellow(), Blocks.CONCRETE.cyan(), Blocks.CONCRETE.lightGray(), Blocks.CONCRETE.black()
            };
            for (int z = fromZ; z >= toZ; z--) {
                fill(level, second, new BlockPos(-2, GROUND, z), new BlockPos(2, GROUND + 3, z), walls[Math.floorMod(z, 4)]);
                fill(level, second, new BlockPos(-2, GROUND - 1, z), new BlockPos(2, GROUND - 1, z), floors[Math.floorMod(z, 3)]);
                fill(level, second, new BlockPos(-1, GROUND, z), new BlockPos(1, GROUND + 2, z), Blocks.AIR);
                fill(level, second, new BlockPos(0, GROUND + 2, z), new BlockPos(0, GROUND + 2, z), Blocks.LIGHT);
            }
            closeEnds(level, second);
        }
        
        /** The part of the corridor that nobody should see. It has the same light. */
        private void buildWrongPart(ServerLevel level, boolean second, int fromZ, int toZ) {
            fill(level, second, new BlockPos(-2, GROUND - 1, toZ), new BlockPos(2, GROUND + 3, fromZ), Blocks.CONCRETE.red());
            if (kind == Kind.IN_WALL) {
                return;
            }
            fill(level, second, new BlockPos(-1, GROUND, toZ), new BlockPos(1, GROUND + 2, fromZ), Blocks.AIR);
            fill(level, second, new BlockPos(0, GROUND + 2, toZ), new BlockPos(0, GROUND + 2, fromZ), Blocks.LIGHT);
            closeEnds(level, second);
        }
        
        private void closeEnds(ServerLevel level, boolean second) {
            for (int z : new int[]{START_Z, END_Z}) {
                fill(level, second, new BlockPos(-1, GROUND, z), new BlockPos(1, GROUND + 2, z), Blocks.CONCRETE.purple());
            }
        }
    }
    
    /**
     * @param viewer the start position of the player. The player is in the second part of the corridor if z is lower than the portal
     */
    private record Scene(
        String name, CameraType camera, Vec3 viewer, float yaw, float pitch, int ticks, Subject subject, Action action
    ) {}
    
    private SceneHelper helper;
    private ServerPlayer otherPlayer;
    private final List<String> errors = new ArrayList<>();
    
    @Override
    public void runTest(ClientGameTestContext context) {
        FrameTime.isLightingFlat = true;
        try (SceneHelper helper = new SceneHelper(context)) {
            this.helper = helper;
            helper.command("gamerule spawn_mobs false");
            for (CameraType camera : CameraType.values()) {
                String name = camera.name().toLowerCase();
                compare(ownMovement(name + "_walk", camera, 180, 0, 45, 34, options -> options.keyUp), Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL);
                compare(ownMovement(
                    name + "_look_aside", camera, 235, 20, 40, 34, options -> options.keyUp, options -> options.keyLeft
                ), Kind.STRAIGHT, Kind.TURNING_LEFT, Kind.OTHER_DIMENSION);
            }
            compare(ownMovement(
                "sprint_jump", CameraType.FIRST_PERSON, 180, 10, 40, 30,
                options -> options.keySprint, options -> options.keyUp, options -> options.keyJump
            ), Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL);
            
            compare(otherPlayer("other_player_leaves", new Vec3(1.2, GROUND, 3.5), 170), Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL);
            compare(otherPlayer("other_player_arrives", new Vec3(1.2, GROUND, -11.5), 10), Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL);
            compare(mob("mob_leaves", new Vec3(1.2, GROUND, 3.5), 170), Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL);
            compare(mob("mob_arrives", new Vec3(1.2, GROUND, -11.5), 10), Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL);
            Kind[] kinds = {Kind.STRAIGHT, Kind.TURNING_RIGHT, Kind.OTHER_DIMENSION, Kind.IN_WALL};
            compare(ownMovement("return_trip", CameraType.FIRST_PERSON, -0.5, 60, (tick, input) -> {
                if (tick == 0) input.holdKey(options -> options.keyUp);
                if (tick == 22) {
                    input.releaseKey(options -> options.keyUp);
                    input.holdKey(options -> options.keyDown);
                }
                if (tick == 45) input.releaseKey(options -> options.keyDown);
            }), kinds);
            compare(ownMovement("sneak", CameraType.THIRD_PERSON_BACK, -2.5, 45, (tick, input) -> {
                if (tick == 0) {
                    input.holdKey(options -> options.keyShift);
                    input.holdKey(options -> options.keyUp);
                }
                if (tick == 40) {
                    input.releaseKey(options -> options.keyShift);
                    input.releaseKey(options -> options.keyUp);
                }
            }), kinds);
            // stops next to the plane of the portal and turns around
            compare(ownMovement("turn_around", CameraType.FIRST_PERSON, -3.3, 45, (tick, input) -> {
                if (tick == 0) input.holdKey(options -> options.keyUp);
                if (tick == 3) input.releaseKey(options -> options.keyUp);
                if (tick > 8) {
                    helper.context.runOnClient(client -> client.player.turn(60, 0));
                }
            }), kinds);
            compare(boat("boat_first_person", CameraType.FIRST_PERSON), kinds);
            compare(boat("boat_third_person", CameraType.THIRD_PERSON_BACK), kinds);
            compare(thrown("item", level -> new ItemEntity(level, 0, 0, 0, new ItemStack(Items.DIAMOND)), new Vec3(0, 0.25, -0.35)), kinds);
            compare(thrown("arrow", level -> EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND), new Vec3(0, 0.15, -0.9)), kinds);
            if (!errors.isEmpty()) {
                throw new AssertionError("The portal is noticeable:\n" + String.join("\n", errors));
            }
        }
        finally {
            FrameTime.isLightingFlat = false;
        }
    }
    
    @SafeVarargs
    private Scene ownMovement(
        String name, CameraType camera, float yaw, float pitch, int ticks, int releaseTick,
        Function<Options, KeyMapping>... keys
    ) {
        return new Scene(
            name, camera, new Vec3(0.5, GROUND, -0.5), yaw, pitch, ticks, client -> client.player,
            (tick, corridor) -> {
                for (Function<Options, KeyMapping> key : keys) {
                    if (tick == 0) helper.context.getInput().holdKey(key);
                    if (tick == releaseTick) helper.context.getInput().releaseKey(key);
                }
            }
        );
    }
    
    private interface InputAction {
        void run(int tick, TestInput input);
    }
    
    private Scene ownMovement(String name, CameraType camera, double z, int ticks, InputAction action) {
        return new Scene(
            name, camera, new Vec3(0.5, GROUND, z), 180, 10, ticks, client -> client.player,
            (tick, corridor) -> {
                if (tick >= 0) action.run(tick, helper.context.getInput());
            }
        );
    }
    
    /** The player drives a boat through the portal. */
    private Scene boat(String name, CameraType camera) {
        return new Scene(
            name, camera, new Vec3(0.5, GROUND, 1.5), 180, 10, 75, client -> client.player,
            (tick, corridor) -> {
                if (tick < 0) {
                    helper.onServer(server -> {
                        removeMob(server);
                        Entity boat = EntityTypes.OAK_BOAT.create(server.overworld(), EntitySpawnReason.COMMAND);
                        boat.setUUID(MOB_ID);
                        boat.snapTo(corridor.toWorld(new Vec3(0.5, GROUND, 1.5), false), 180, 0);
                        server.overworld().addFreshEntity(boat);
                        server.getPlayerList().getPlayers().stream()
                            .filter(player -> player != otherPlayer).findFirst().orElseThrow()
                            .startRiding(boat, true, true);
                    });
                }
                if (tick == 0) helper.context.getInput().holdKey(options -> options.keyUp);
                if (tick == 65) helper.context.getInput().releaseKey(options -> options.keyUp);
            }
        );
    }
    
    /** The player stands still and looks at something that flies through the portal. */
    private Scene thrown(String name, Function<ServerLevel, Entity> type, Vec3 velocity) {
        return new Scene(
            name, CameraType.FIRST_PERSON, new Vec3(1.2, GROUND, 3.5), 170, 10, 45,
            client -> findClientEntity(MOB_ID),
            (tick, corridor) -> helper.onServer(server -> {
                if (tick < 0) {
                    removeMob(server);
                    Entity entity = type.apply(server.overworld());
                    entity.setUUID(MOB_ID);
                    entity.setNoGravity(true);
                    // items have a random velocity at first
                    entity.setDeltaMovement(Vec3.ZERO);
                    entity.snapTo(corridor.toWorld(new Vec3(0.3, GROUND + 1, 0), false), 0, 0);
                    server.overworld().addFreshEntity(entity);
                }
                if (tick == 0) {
                    Entity entity = findServerEntity(server, MOB_ID);
                    alignPackets(entity);
                    entity.setNoGravity(false);
                    entity.setDeltaMovement(velocity);
                    entity.needsSync = true;
                }
            })
        );
    }
    
    private void removeMob(MinecraftServer server) {
        Entity mob = findServerEntity(server, MOB_ID);
        if (mob != null) {
            mob.discard();
        }
        if (otherPlayer != null) {
            // don't touch the mob
            otherPlayer.setPos(0, GROUND + 100, 0);
        }
    }
    
    /** The player stands still and looks at another player that goes through the portal. */
    private Scene otherPlayer(String name, Vec3 viewer, float yaw) {
        return new Scene(
            name, CameraType.FIRST_PERSON, viewer, yaw, 10, 55,
            client -> findClientEntity(OTHER_PLAYER_ID),
            (tick, corridor) -> helper.onServer(server -> moveOtherPlayer(server, tick, corridor))
        );
    }
    
    private static @Nullable Entity findClientEntity(UUID id) {
        for (ClientLevel level : ClientWorldLoader.getClientWorlds()) {
            for (Entity entity : level.entitiesForRendering()) {
                if (entity.getUUID().equals(id)) {
                    return entity;
                }
            }
        }
        return null;
    }
    
    private static @Nullable Entity findServerEntity(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }
    
    private static final UUID OTHER_PLAYER_ID = new UUID(1, 2);
    
    private void moveOtherPlayer(MinecraftServer server, int tick, Corridor corridor) {
        if (otherPlayer == null) {
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(OTHER_PLAYER_ID, "other_player"), false
            );
            otherPlayer = new ServerPlayer(
                server, server.overworld(), cookie.gameProfile(), cookie.clientInformation()
            );
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, otherPlayer, cookie);
        }
        
        if (tick < 0) {
            if (otherPlayer.level() != server.overworld()) {
                otherPlayer.teleport(new TeleportTransition(
                    server.overworld(), Vec3.ZERO, Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING
                ));
                ((ServerGamePacketListenerAccessor) otherPlayer.connection).ip_setAwaitingPositionFromClient(null);
            }
            otherPlayer.setPos(corridor.toWorld(new Vec3(0.3, GROUND, 0), false));
            otherPlayer.setDeltaMovement(Vec3.ZERO);
            // it has no client that confirms the position
            ((ServerGamePacketListenerAccessor) otherPlayer.connection).ip_setAwaitingPositionFromClient(null);
            otherPlayer.setXRot(0);
            otherPlayer.setYRot(180);
            otherPlayer.setYHeadRot(180);
            otherPlayer.setOnGround(true);
            return;
        }
        if (tick == 0) {
            alignPackets(otherPlayer);
        }
        double z = -0.2158 * Math.min(tick, 35);
        double lastZ = -0.2158 * Math.min(tick - 1, 35);
        boolean crosses = lastZ >= PORTAL_Z && z < PORTAL_Z;
        boolean isBehind = corridor.kind != null && lastZ < PORTAL_Z;
        Vec3 pos = corridor.toWorld(new Vec3(0.3, GROUND, z), isBehind);
        // it's what the packets of the client do
        otherPlayer.setPos(pos);
        float yaw = 180 + corridor.yawOffset(pos) + tick;
        otherPlayer.setYRot(yaw);
        otherPlayer.setYHeadRot(yaw);
        if (crosses && corridor.kind != null) {
            Portal portal = server.overworld().getEntitiesOfClass(
                Portal.class, otherPlayer.getBoundingBox().inflate(1), p -> p.getOriginPos().x < corridor.x + 2
            ).getFirst();
            ServerTeleportationManager.of(server).onPlayerTeleportedInClient(
                otherPlayer, Level.OVERWORLD, otherPlayer.getEyePosition(), portal.getUUID()
            );
        }
    }
    
    /** The player stands still and looks at a mob that goes through the portal. */
    private Scene mob(String name, Vec3 viewer, float yaw) {
        return new Scene(
            name, CameraType.FIRST_PERSON, viewer, yaw, 10, 70,
            client -> findClientEntity(MOB_ID),
            (tick, corridor) -> helper.onServer(server -> moveMob(server, tick, corridor))
        );
    }
    
    /** The position of most entities is not sent in every tick. */
    private static void alignPackets(Entity entity) {
        ChunkMap.TrackedEntity trackedEntity = ((IEChunkMap) ((ServerLevel) entity.level()).getChunkSource().chunkMap)
            .ip_getEntityTrackerMap().get(entity.getId());
        ((ServerEntityAccessor) ((TrackedEntityAccessor) trackedEntity).ip_getServerEntity()).ip_setTickCount(0);
    }
    
    private static final UUID MOB_ID = new UUID(3, 4);
    
    private void moveMob(MinecraftServer server, int tick, Corridor corridor) {
        if (tick < 0) {
            removeMob(server);
            Pig pig = EntityTypes.PIG.create(server.overworld(), EntitySpawnReason.COMMAND);
            pig.setUUID(MOB_ID);
            pig.removeAllGoals(goal -> true);
            pig.setSilent(true);
            pig.setPersistenceRequired();
            pig.snapTo(corridor.toWorld(new Vec3(0.3, GROUND, 0), false), 180, 0);
            pig.setYHeadRot(180);
            pig.setYBodyRot(180);
            server.overworld().addFreshEntity(pig);
            return;
        }
        Entity mob = findServerEntity(server, MOB_ID);
        if (tick == 0) {
            alignPackets(mob);
        }
        // it's a new object after going to another dimension
        ((Mob) mob).removeFreeWill();
        // jumping and walking
        double speed = tick < 45 ? -0.17 : 0;
        Vec3 horizontal = Corridor.turn(
            new Vec3(0, 0, speed), corridor.isInSecondPart(mob.position()) ? corridor.quarterTurns() : 0
        );
        double vertical = tick == 12 && mob.onGround() ? 0.42 : mob.getDeltaMovement().y;
        mob.setDeltaMovement(horizontal.x, vertical, horizontal.z);
    }
    
    private void compare(Scene scene, Kind... kinds) {
        for (Kind kind : kinds) {
            String name = scene.name + kind.suffix;
            helper.scene(name, x -> {
                Corridor normal = new Corridor(x, null);
                Corridor divided = new Corridor(x + 50, kind);
                helper.onServer(server -> {
                    normal.build(server);
                    divided.build(server);
                });
                Recording expected = record(scene, normal);
                Recording actual = record(scene, divided);
                if (Boolean.getBoolean("immptl.test.trace")) {
                    trace(expected, actual);
                }
                int errorNumber = errors.size();
                // the rotation of an item is random
                boolean comparesPictures = kind != Kind.IN_WALL && !scene.name.equals("item");
                compare(name, expected, actual, comparesPictures, errors);
                errors.subList(errorNumber, errors.size()).forEach(LOGGER::error);
            });
        }
    }
    
    private Recording record(Scene scene, Corridor corridor) {
        ClientGameTestContext context = helper.context;
        boolean isInSecondPart = corridor.kind != null && scene.viewer.z < PORTAL_Z;
        Vec3 viewer = corridor.toWorld(scene.viewer, isInSecondPart);
        float yaw = scene.yaw + corridor.yawOffset(viewer);
        helper.movePlayer(corridor.dimension(isInSecondPart), viewer.x, viewer.y, viewer.z, yaw, scene.pitch);
        context.runOnClient(client -> client.options.setCameraType(scene.camera));
        helper.waitForRendering();
        // the entity would be unloaded if the chunk was not loaded yet
        scene.action.run(-1, corridor);
        context.waitTicks(30);
        context.runOnClient(client -> {
            resetAnimations(client.player);
            resetAnimations(scene.subject.get(client));
            // it changes slowly, depending on the light at the player
            client.gui.hud.vignetteBrightness = 1;
            client.gui.hud.getChat().clearMessages(false);
        });
        FrameTime.partialTick = 0F;
        context.waitTicks(2);
        
        AtomicInteger footsteps = new AtomicInteger();
        SoundEventListener listener = (sound, soundEvent, range, isEngineLoaded) -> {
            if (sound.getIdentifier().getPath().contains("step") &&
                CrossPortalSound.getApparentPosition(sound).distanceTo(sound.isRelative() ?
                    Vec3.ZERO : Minecraft.getInstance().player.getEyePosition()) < 20
            ) {
                footsteps.incrementAndGet();
            }
        };
        context.runOnClient(client -> client.getSoundManager().addListener(listener));
        
        List<Map<String, Double>> values = new ArrayList<>();
        List<CompletableFuture<int[]>> pictures = new ArrayList<>();
        int[] width = new int[1];
        for (int tick = 0; tick < scene.ticks; tick++) {
            scene.action.run(tick, corridor);
            // the portal is crossed at different times between the ticks
            FrameTime.partialTick = tick * 0.37F % 1;
            context.waitTick();
            context.runOnClient(client -> {
                Map<String, Double> newValues = getValues(client, scene.subject.get(client), corridor);
                newValues.put("footsteps", (double) footsteps.get());
                values.add(newValues);
                CompletableFuture<int[]> picture = new CompletableFuture<>();
                Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
                    try (image) {
                        width[0] = image.getWidth();
                        picture.complete(image.getPixels());
                    }
                });
                pictures.add(picture);
            });
        }
        FrameTime.partialTick = null;
        context.runOnClient(client -> client.getSoundManager().removeListener(listener));
        while (!pictures.stream().allMatch(CompletableFuture::isDone)) {
            context.waitTick();
        }
        context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
        
        List<Frame> frames = new ArrayList<>();
        for (int i = 0; i < scene.ticks; i++) {
            frames.add(new Frame(values.get(i), pictures.get(i).join(), width[0]));
        }
        return new Recording(frames);
    }
    
    private static void trace(Recording expected, Recording actual) {
        for (int i = 0; i < expected.frames.size(); i++) {
            StringBuilder line = new StringBuilder("tick " + i);
            for (String key : List.of("posX", "posY", "posZ", "displayedPosZ", "velocityZ", "yaw", "bodyYaw", "walkSpeed", "age", "footsteps", "footstepSpeed")) {
                line.append(" %s %.3f/%.3f".formatted(
                    key, expected.frames.get(i).values.getOrDefault(key, Double.NaN),
                    actual.frames.get(i).values.getOrDefault(key, Double.NaN)
                ));
            }
            LOGGER.info(line.toString());
        }
    }
    
    private static void resetAnimations(Entity entity) {
        // the arms move slightly according to the age
        entity.tickCount = 1000;
        if (entity instanceof LivingEntity livingEntity) {
            float yaw = entity.getYRot();
            livingEntity.yBodyRot = livingEntity.yBodyRotO = yaw;
            livingEntity.yHeadRot = livingEntity.yHeadRotO = yaw;
            livingEntity.walkAnimation.stop();
        }
        if (entity instanceof LocalPlayer player) {
            // the phase of the view bobbing
            ClientAvatarStateAccessor avatarState = (ClientAvatarStateAccessor) player.avatarState();
            avatarState.ip_setWalkDist(0);
            avatarState.ip_setWalkDistO(0);
        }
    }
    
    private static Map<String, Double> getValues(Minecraft client, @Nullable Entity entity, Corridor corridor) {
        Map<String, Double> values = new LinkedHashMap<>();
        if (entity == null) {
            values.put("exists", 0.0);
            return values;
        }
        values.put("exists", 1.0);
        float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        values.put("partialTick", (double) partialTick);
        float yawOffset = corridor.yawOffset(entity.position()) * (entity instanceof AbstractArrow ? -1 : 1);
        int turns = corridor.isInSecondPart(entity.position()) ? corridor.quarterTurns() : 0;
        putPosition(values, "pos", corridor.fromWorld(entity.position()));
        // the entity can be on the wrong side of the portal, if it's displayed on the other side
        Vec3 lastTickPos = new Vec3(entity.xo, entity.yo, entity.zo);
        putPosition(values, "lastTickPos", corridor.fromWorld(lastTickPos));
        putPosition(values, "displayedPos", corridor.fromWorld(entity.getPosition(partialTick)));
        if (entity instanceof LocalPlayer) {
            // the client doesn't use the velocity of the others
            putPosition(values, "velocity", Corridor.turn(entity.getDeltaMovement(), -turns));
        }
        values.put("yaw", (double) entity.getYRot() - yawOffset);
        values.put("yawO", (double) entity.yRotO - yawOffset);
        values.put("pitch", (double) entity.getXRot());
        values.put("age", (double) entity.tickCount);
        values.put("onGround", entity.onGround() ? 1.0 : 0.0);
        values.put("sprinting", entity.isSprinting() ? 1.0 : 0.0);
        values.put("fallDistance", entity.fallDistance);
        if (entity instanceof LivingEntity livingEntity) {
            values.put("bodyYaw", (double) livingEntity.yBodyRot - yawOffset);
            values.put("bodyYawO", (double) livingEntity.yBodyRotO - yawOffset);
            values.put("headYaw", (double) livingEntity.yHeadRot - yawOffset);
            values.put("headYawO", (double) livingEntity.yHeadRotO - yawOffset);
            values.put("walkPosition", (double) livingEntity.walkAnimation.position());
            values.put("walkSpeed", (double) livingEntity.walkAnimation.speed());
        }
        putSoundPosition(values, "entitySound", client, corridor, CrossPortalSound.getApparentPosition(entity));
        boolean isSoundInSecondPart = corridor.kind != null;
        putSoundPosition(
            values, "farSound", client, corridor,
            CrossPortalSound.getApparentPosition(
                ClientWorldLoader.getWorld(corridor.dimension(isSoundInSecondPart)),
                corridor.toWorld(new Vec3(1.2, GROUND, -7), isSoundInSecondPart)
            )
        );
        if (SoundMods.IS_PRESENCE_FOOTSTEPS_LOADED && entity instanceof LivingEntity) {
            values.put("footstepSpeed", SoundMods.getFootstepSpeed(entity));
        }
        if (entity instanceof LocalPlayer player) {
            values.put("handYaw", (double) player.yBob - yawOffset);
            values.put("handPitch", (double) player.xBob);
            Camera camera = client.gameRenderer.mainCamera();
            // the camera may be behind the portal, then it's still in the coordinate of the player
            boolean isInSecondPart = corridor.isInSecondPart(entity.position());
            putPosition(values, "camera", isInSecondPart ?
                corridor.fromWorld(camera.position()) : camera.position().subtract(corridor.x, 0, 0));
            values.put("cameraYaw", (double) camera.yRot() - yawOffset);
            values.put("cameraPitch", (double) camera.xRot());
        }
        return values;
    }
    
    /** The position relative to the player */
    private static void putSoundPosition(
        Map<String, Double> values, String name, Minecraft client, Corridor corridor, @Nullable Vec3 result
    ) {
        if (result == null) {
            values.put(name + "X", Double.NaN);
            return;
        }
        int turns = corridor.isInSecondPart(client.player.position()) ? corridor.quarterTurns() : 0;
        putPosition(values, name, Corridor.turn(result.subtract(client.player.getEyePosition()), -turns));
    }
    
    private static void putPosition(Map<String, Double> values, String name, Vec3 vec) {
        values.put(name + "X", vec.x);
        values.put(name + "Y", vec.y);
        values.put(name + "Z", vec.z);
    }
    
    private static void compare(
        String name, Recording expected, Recording actual, boolean comparesPictures, List<String> errors
    ) {
        Map<String, String> valueErrors = new LinkedHashMap<>();
        double worst = 0;
        int worstFrame = 0;
        StringBuilder pictureErrors = new StringBuilder();
        for (int i = 0; i < expected.frames.size(); i++) {
            Frame expectedFrame = expected.frames.get(i);
            Frame actualFrame = actual.frames.get(i);
            for (String key : expectedFrame.values.keySet()) {
                if (i < 14 && !expectedFrame.values.containsKey("cameraX")) {
                    // the start of the interpolation of other entities depends on the time
                    continue;
                }
                double expectedValue = expectedFrame.values.get(key);
                double actualValue = actualFrame.values.getOrDefault(key, Double.NaN);
                boolean isYaw = key.toLowerCase().contains("yaw");
                double difference = isYaw ?
                    Math.abs(Mth.wrapDegrees(expectedValue - actualValue)) : Math.abs(expectedValue - actualValue);
                // most packets round the angles to a multiple of 1.4 degrees
                // the distance until the first footstep is not always the same
                double tolerance = key.equals("footsteps") ? 1 : isYaw ? 0.5 : key.equals("pitch") ? 1.5 :
                    name.startsWith("item") ? 0.005 : 0.0005;
                if (!(difference <= tolerance)) {
                    valueErrors.putIfAbsent(key, "%s at tick %s z=%.3f: expected %.4f but found %.4f".formatted(
                        key, i, actualFrame.values.getOrDefault("posZ", Double.NaN), expectedValue, actualValue
                    ));
                }
            }
            double difference = comparesPictures ? getDifference(expectedFrame, actualFrame) : 0;
            // a part of the block outline can be missing next to the portal
            boolean looksAlongPortal = name.contains("look_aside") || name.startsWith("turn_around");
            if (difference > (looksAlongPortal ? 0.001 : 0.0005)) {
                pictureErrors.append(" %s(z=%.2f):%.2f%%".formatted(i, actualFrame.values.getOrDefault("posZ", Double.NaN), difference * 100));
            }
            if (difference > worst) {
                worst = difference;
                worstFrame = i;
            }
        }
        valueErrors.values().forEach(error -> errors.add(name + ": " + error));
        if (!pictureErrors.isEmpty()) {
            errors.add(name + ": different pixels:" + pictureErrors);
            save(name + "_expected", expected.frames.get(worstFrame));
            save(name + "_actual", actual.frames.get(worstFrame));
        }
    }
    
    /** The ratio of pixels that look different. */
    private static double getDifference(Frame expected, Frame actual) {
        int number = 0;
        for (int i = 0; i < expected.pixels.length; i++) {
            int a = expected.pixels[i];
            int b = actual.pixels[i];
            int difference = Math.max(
                Math.abs((a >> 16 & 255) - (b >> 16 & 255)),
                Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255)))
            );
            if (difference > 12) {
                number++;
            }
        }
        return (double) number / expected.pixels.length;
    }
    
    private static void save(String name, Frame frame) {
        Path path = FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve("seamless_" + name + ".png");
        int height = frame.pixels.length / frame.width;
        try (NativeImage image = new NativeImage(frame.width, height, false)) {
            for (int i = 0; i < frame.pixels.length; i++) {
                image.setPixel(i % frame.width, i / frame.width, frame.pixels[i]);
            }
            Files.createDirectories(path.getParent());
            image.writeToFile(path);
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
