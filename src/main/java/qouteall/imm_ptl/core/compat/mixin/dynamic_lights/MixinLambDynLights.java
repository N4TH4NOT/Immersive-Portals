package qouteall.imm_ptl.core.compat.mixin.dynamic_lights;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.lambdaurora.lambdynlights.DynamicLightsConfig;
import dev.lambdaurora.lambdynlights.engine.DynamicLightingEngine;
import dev.lambdaurora.lambdynlights.engine.scheduler.ChunkRebuildScheduler;
import dev.lambdaurora.lambdynlights.engine.scheduler.SimpleChunkRebuildScheduler;
import dev.lambdaurora.lambdynlights.engine.source.DynamicLightSource;
import dev.lambdaurora.lambdynlights.engine.source.EntityDynamicLightSource;
import dev.lambdaurora.lambdynlights.engine.source.EntityDynamicLightSourceBehavior;
import dev.lambdaurora.lambdynlights.util.DynamicLightDebugRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.compat.dynamic_lights_compatibility.PortalDynamicLights;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;

/** {@link PortalDynamicLights} */
@Pseudo
@Mixin(targets = "dev.lambdaurora.lambdynlights.LambDynLights", remap = false)
public abstract class MixinLambDynLights implements PortalDynamicLights.Owner {
    @Shadow
    @Final
    public DynamicLightsConfig config;
    @Shadow
    @Final
    private DynamicLightDebugRenderer.SectionRebuild sectionRebuildDebugRenderer;
    @Shadow
    @Final
    private ReentrantReadWriteLock lightSourcesLock;
    @Shadow
    private int tick;
    @Shadow
    private boolean disableTicking;
    @Shadow
    boolean shouldForceRefresh;
    
    @Unique
    private boolean ip_isUpdating = false;
    
    @Shadow
    public abstract void onEndLevelTick();
    
    @Shadow
    public abstract int getLightmapWithDynamicLight(double dynamicLightLevel, int lightmap);
    
    @Override
    public DynamicLightsConfig ip_getConfig() {
        return config;
    }
    
    /** The other one only rebuilds what is in the view of the player, but not what is seen through portals. */
    @Override
    public ChunkRebuildScheduler ip_createScheduler() {
        return new SimpleChunkRebuildScheduler(sectionRebuildDebugRenderer);
    }
    
    @Override
    public void ip_updateLevel(boolean isRefreshing) {
        ip_isUpdating = true;
        shouldForceRefresh = isRefreshing;
        try {
            onEndLevelTick();
        }
        finally {
            ip_isUpdating = false;
        }
    }
    
    @Override
    public boolean ip_takeRefreshRequest() {
        return shouldForceRefresh;
    }
    
    // some light sources are only updated in some ticks
    @Inject(method = "onStartLevelTick", at = @At("RETURN"))
    private void onStartedLevelTick(CallbackInfo ci) {
        if (ClientWorldLoader.isClientRemoteTicking) {
            tick--;
        }
    }
    
    @WrapMethod(method = "onEndLevelTick")
    private void wrapEndLevelTick(Operation<Void> original) {
        if (ip_isUpdating) {
            original.call();
        }
        else {
            PortalDynamicLights.requestUpdate(this);
        }
    }
    
    @ModifyExpressionValue(
        method = {
            "addLightSource", "containsLightSource", "getLightSourcesCount", "removeLightSource",
            "removeLightSources", "onChangeWorld", "onEndLevelTick"
        },
        at = @At(
            value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Ldev/lambdaurora/lambdynlights/LambDynLights;dynamicLightSources:Ljava/util/Set;"
        )
    )
    private Set<DynamicLightSource> modifySources(Set<DynamicLightSource> original) {
        PortalDynamicLights.LevelLights lights = PortalDynamicLights.getSelected();
        return lights == null ? original : lights.sources;
    }
    
    @ModifyExpressionValue(
        method = {"addLightSource", "onEndLevelTick"},
        at = @At(
            value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Ldev/lambdaurora/lambdynlights/LambDynLights;toAdd:Ljava/util/Set;"
        )
    )
    private Set<DynamicLightSource> modifyAddedSources(Set<DynamicLightSource> original) {
        PortalDynamicLights.LevelLights lights = PortalDynamicLights.getSelected();
        return lights == null ? original : lights.toAdd;
    }
    
    @ModifyExpressionValue(
        method = {"removeLightSource", "removeLightSources", "onChangeWorld", "onEndLevelTick"},
        at = @At(
            value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Ldev/lambdaurora/lambdynlights/LambDynLights;toClear:Ljava/util/List;"
        )
    )
    private List<DynamicLightSource> modifyRemovedSources(List<DynamicLightSource> original) {
        PortalDynamicLights.LevelLights lights = PortalDynamicLights.getSelected();
        return lights == null ? original : lights.toClear;
    }
    
    @ModifyExpressionValue(
        method = "onEndLevelTick",
        at = @At(
            value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Ldev/lambdaurora/lambdynlights/LambDynLights;chunkRebuildScheduler:Ldev/lambdaurora/lambdynlights/engine/scheduler/ChunkRebuildScheduler;"
        )
    )
    private ChunkRebuildScheduler modifyScheduler(ChunkRebuildScheduler original) {
        PortalDynamicLights.LevelLights lights = PortalDynamicLights.getSelected();
        return lights == null ? original : lights.scheduler;
    }
    
    @WrapOperation(
        method = "onEndLevelTick",
        at = @At(
            value = "INVOKE",
            target = "Ldev/lambdaurora/lambdynlights/engine/DynamicLightingEngine;computeSpatialLookup(Ljava/util/Collection;)V"
        )
    )
    private void wrapComputeSpatialLookup(
        DynamicLightingEngine engine, Collection<? extends DynamicLightSource> sources, Operation<Void> original
    ) {
        PortalDynamicLights.LevelLights lights = PortalDynamicLights.getSelected();
        if (lights == null) {
            original.call(engine, sources);
        }
        else {
            original.call(lights.engine, PortalDynamicLights.getSourcesForLookup(lights));
        }
    }
    
    @WrapMethod(method = "addLightSource")
    private void wrapAddLightSource(DynamicLightSource source, Operation<Void> original) {
        PortalDynamicLights.withLevelOf(this, source, () -> original.call(source));
    }
    
    @WrapMethod(method = "containsLightSource")
    private boolean wrapContainsLightSource(DynamicLightSource source, Operation<Boolean> original) {
        return PortalDynamicLights.withLevelOf(this, source, () -> original.call(source));
    }
    
    // it may have been added in another level
    @WrapMethod(method = "removeLightSource")
    private void wrapRemoveLightSource(EntityDynamicLightSourceBehavior source, Operation<Void> original) {
        PortalDynamicLights.onRemoving(source);
        PortalDynamicLights.forEachLevel(() -> original.call(source));
    }
    
    @WrapMethod(method = "removeLightSources")
    private boolean wrapRemoveLightSources(Predicate<DynamicLightSource> filter, Operation<Boolean> original) {
        boolean[] result = {false};
        PortalDynamicLights.forEachLevel(() -> result[0] |= original.call(filter));
        return result[0];
    }
    
    @WrapMethod(method = "onChangeWorld")
    private void wrapChangeWorld(ClientLevel level, Operation<Void> original) {
        PortalDynamicLights.forEachLevel(() -> original.call(level));
        PortalDynamicLights.clear();
        original.call(level);
    }
    
    @WrapMethod(method = "shouldTick(Ldev/lambdaurora/lambdynlights/engine/source/EntityDynamicLightSource;)Z")
    private boolean wrapShouldTick(EntityDynamicLightSource source, Operation<Boolean> original) {
        return original.call(source) || !disableTicking && PortalDynamicLights.isNearThroughPortal(source);
    }
    
    @WrapMethod(
        method = "getLightmapWithDynamicLight(Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/core/BlockPos;I)I"
    )
    private int wrapGetLightmap(BlockAndLightGetter view, BlockPos pos, int lightmap, Operation<Integer> original) {
        boolean isInOtherThread = !(view instanceof ClientLevel);
        if (isInOtherThread) {
            lightSourcesLock.readLock().lock();
        }
        double light;
        try {
            light = PortalDynamicLights.getLightLevel(view, pos);
        }
        finally {
            if (isInOtherThread) {
                lightSourcesLock.readLock().unlock();
            }
        }
        return getLightmapWithDynamicLight(light, lightmap);
    }
    
    // it's for the entities of the level that's being rendered
    @WrapMethod(method = "getDynamicLightLevel")
    private double wrapGetDynamicLightLevel(BlockPos pos, Operation<Double> original) {
        return PortalDynamicLights.getLightLevel(Minecraft.getInstance().level, pos);
    }
}
