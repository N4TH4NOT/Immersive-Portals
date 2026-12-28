package qouteall.imm_ptl.core.render;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.state.level.SectionUpdateRenderState;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;

/**
 * {@link IEWorldRenderer#ip_compileDeferredSections()}
 *
 * @param cameraBlockPos The camera position of the view that requested the update. Null if it's not visible yet.
 */
@Environment(EnvType.CLIENT)
public record DeferredSectionUpdate(SectionUpdateRenderState update, @Nullable BlockPos cameraBlockPos) {}
