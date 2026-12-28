package qouteall.imm_ptl.core.mixin.common.entity_sync;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.InterpolationTracker;
import qouteall.imm_ptl.core.ducks.IEInterpolationTracker;
import qouteall.imm_ptl.core.McHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.ducks.IEEntityTrackerEntry;
import qouteall.imm_ptl.core.network.PacketRedirection;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.EntityPortalTransformation;

import java.util.List;

@Mixin(value = ServerEntity.class, priority = 1200)
public abstract class MixinServerEntity implements IEEntityTrackerEntry {
    @Shadow
    @Final
    private Entity entity;
    
    @Shadow
    @Final
    private VecDeltaCodec positionCodec;
    
    @Shadow
    @Final
    private InterpolationTracker interpolationTracker;
    
    @Shadow
    @Final
    private static Logger LOGGER;
    
    @Shadow
    private int tickCount;
    
    @Shadow
    private int teleportDelay;
    
    @Shadow
    private boolean wasOnGround;
    
    @Shadow
    private byte lastSentYRot;
    
    @Shadow
    private byte lastSentXRot;
    
    @Shadow
    private byte lastSentYHeadRot;
    
    // make sure that the packet is being redirected
    @Inject(
        method = "Lnet/minecraft/server/level/ServerEntity;sendChanges()V",
        at = @At("HEAD")
    )
    private void onTick(CallbackInfo ci) {
        PacketRedirection.validateForceRedirecting();
    }
    
    @Redirect(
        method = "removePairing",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"
        )
    )
    private void onSendRemoveEntityPacket(
        ServerGamePacketListenerImpl networkHandler,
        Packet packet
    ) {
        if (IPGlobal.entityUntrackDebug) {
            LOGGER.info("Entity remove packet sent {} {}", entity.level().getGameTime(), entity);
        }
        PacketRedirection.sendRedirectedPacket(networkHandler, packet, entity.level().dimension());
    }
    
    @Redirect(
        method = "addPairing",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"
        )
    )
    private void onSendAddEntityPacket(
        ServerGamePacketListenerImpl networkHandler,
        Packet packet
    ) {
        if (IPGlobal.entityTrackDebug) {
            LOGGER.info("Entity add packet sent {} {}", entity.level().getGameTime(), entity);
        }
        PacketRedirection.sendRedirectedPacket(networkHandler, packet, entity.level().dimension());
    }
    
    /**
     * It encodes position into 1/4096 units. That precision is not enough for portals.
     * The portal position is synced in {@link Portal#reloadAndSyncToClient()}
     */
    @Inject(
        method = "sendChanges",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onSendChanges(CallbackInfo ci) {
        if (entity instanceof Portal) {
            ci.cancel();
        }
    }
    
    @Override
    public void ip_updateTrackedEntityPosition() {
        positionCodec.setBase(entity.trackingPosition());
    }
    
    /**
     * The movement that was not yet sent would be displayed on the other side of the portal
     */
    @Override
    public void ip_onCrossPortal(Portal portal) {
        if (interpolationTracker instanceof IEInterpolationTracker steps) {
            Vec3 eyeOffset = McHelper.getEyeOffset(entity);
            steps.ip_transformSteps(pos -> portal.transformPoint(pos.add(eyeOffset)).subtract(eyeOffset));
        }
    }
    
    @Override
    public SyncState ip_getSyncState() {
        IEInterpolationTracker steps = interpolationTracker instanceof IEInterpolationTracker t ? t : null;
        return new SyncState(
            tickCount, teleportDelay, wasOnGround, entity.needsSync, positionCodec.getBase(),
            Mth.unpackDegrees(lastSentYRot), Mth.unpackDegrees(lastSentXRot), Mth.unpackDegrees(lastSentYHeadRot),
            steps == null ? List.of() : List.copyOf(steps.ip_getSteps()),
            steps == null ? 0 : steps.ip_getTicksSinceLastStep()
        );
    }
    
    @Override
    public void ip_continueSync(SyncState state, Portal portal) {
        tickCount = state.tickCount();
        teleportDelay = state.teleportDelay();
        wasOnGround = state.wasOnGround();
        entity.needsSync = state.needsSync();
        if (EntityPortalTransformation.isSimulatedByClient(entity)) {
            // the position that was sent before is outdated
            entity.getEntityData().packDirty();
            return;
        }
        Vec3 eyeOffset = McHelper.getEyeOffset(entity);
        // the client continues from the position that it knows
        positionCodec.setBase(portal.transformPoint(state.sentPos().add(eyeOffset)).subtract(eyeOffset));
        lastSentYRot = Mth.packDegrees(
            state.sentYRot() + EntityPortalTransformation.getYawChange(entity, portal, state.sentYRot())
        );
        lastSentXRot = Mth.packDegrees(state.sentXRot());
        lastSentYHeadRot = Mth.packDegrees(
            state.sentYHeadRot() + EntityPortalTransformation.getYawChange(portal, state.sentYHeadRot())
        );
        if (interpolationTracker instanceof IEInterpolationTracker steps) {
            steps.ip_setSteps(state.unsentSteps(), state.ticksSinceLastStep());
        }
        // The position would be sent immediately because a new entity was created and its data was changed.
        // It's not necessary because a new tracker sends all data.
        entity.getEntityData().packDirty();
        ip_onCrossPortal(portal);
    }
}
