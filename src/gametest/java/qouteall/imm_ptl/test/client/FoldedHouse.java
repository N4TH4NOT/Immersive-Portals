package qouteall.imm_ptl.test.client;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalManipulation;
import qouteall.imm_ptl.test.TestPortals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Builds the structure of {@code examples/folded_house}: a small house, and its large room under the ground.
 * Use {@code -Dimmptl.test.writeFoldedHouse=<file>} for writing it again.
 */
class FoldedHouse {
    static final BlockPos SIZE = new BlockPos(17, 15, 18);
    static final int FLOOR = 9;
    
    static void write(ServerLevel level, BlockPos corner, Path file) {
        build(level, corner);
        StructureTemplate template = StructureTemplate.createFromWorld(
            level, corner, SIZE, "Immersive Portals", true, List.of(Blocks.STRUCTURE_VOID)
        );
        try {
            StructureTemplateManager.save(file, template, false);
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
    
    private static void build(ServerLevel level, BlockPos corner) {
        // the terrain is kept there
        fill(level, corner, 0, 0, 0, 16, 14, 17, Blocks.STRUCTURE_VOID);
        
        // the room
        fill(level, corner, 0, 0, 0, 16, 7, 17, Blocks.STONE_BRICKS);
        fill(level, corner, 1, 0, 1, 15, 0, 15, Blocks.SPRUCE_PLANKS);
        fill(level, corner, 1, 1, 1, 15, 6, 15, Blocks.AIR);
        for (int x = 2; x <= 14; x += 4) {
            for (int z = 2; z <= 14; z += 4) {
                fill(level, corner, x, 7, z, x, 7, z, Blocks.GLOWSTONE);
            }
        }
        // There are some empty blocks behind the portal, so nothing covers it.
        fill(level, corner, 7, 0, 16, 9, 0, 16, Blocks.SPRUCE_PLANKS);
        fill(level, corner, 7, 1, 16, 9, 3, 16, Blocks.AIR);
        
        // the house
        fill(level, corner, 5, FLOOR, 5, 11, FLOOR, 11, Blocks.SPRUCE_PLANKS);
        fill(level, corner, 5, FLOOR + 1, 5, 11, FLOOR + 4, 11, Blocks.OAK_PLANKS);
        fill(level, corner, 6, FLOOR + 1, 6, 10, FLOOR + 4, 10, Blocks.AIR);
        fill(level, corner, 5, FLOOR + 5, 5, 11, FLOOR + 5, 11, Blocks.DARK_OAK_PLANKS);
        fill(level, corner, 7, FLOOR + 1, 11, 9, FLOOR + 3, 11, Blocks.AIR);
        
        Vec3 origin = Vec3.atLowerCornerOf(corner);
        TestPortals.spawnPortal(
            level, origin.add(8.5, FLOOR + 2.5, 11), 3, 3,
            level.dimension(), origin.add(8.5, 2.5, 16),
            portal -> PortalManipulation.completeBiWayPortal(portal, Portal.ENTITY_TYPE)
        );
    }
    
    private static void fill(
        ServerLevel level, BlockPos corner, int x1, int y1, int z1, int x2, int y2, int z2, Block block
    ) {
        TestPortals.fill(level, corner.offset(x1, y1, z1), corner.offset(x2, y2, z2), block);
    }
}
