package qouteall.imm_ptl.core.render;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

import java.util.List;

/**
 * The debug text in F3 screen
 */
@Environment(EnvType.CLIENT)
public class ImmPtlDebugScreenEntry implements DebugScreenEntry {
    public static final ResourceKey<DebugScreenEntry> KEY = ResourceKey.create(
        ClientRegistries.DEBUG_SCREEN_ENTRY,
        McHelper.newIdentifier("immersive_portals:debug_info")
    );
    
    private static final DebugGroup GROUP = DebugGroup.Builder
        .titled("Immersive Portals")
        .withPreferredColumn(DebugColumn.Side.RIGHT)
        .build();
    
    public static void init() {
        Registry.register(
            BuiltInClientRegistries.DEBUG_SCREEN_ENTRY, KEY, new ImmPtlDebugScreenEntry()
        );
    }
    
    @Override
    public void display(
        DebugScreenDisplayer displayer, @Nullable Level serverOrClientLevel,
        @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk
    ) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        
        List<String> debugText = RenderStates.collectDebugText();
        
        if (IPGlobal.moveDebugTextToTop) {
            debugText.forEach(displayer::addPriorityLine);
        }
        else {
            displayer.addToGroup(GROUP, debugText);
        }
    }
    
    @Override
    public boolean isAllowed(boolean reducedDebugInfo) {
        return true;
    }
}
