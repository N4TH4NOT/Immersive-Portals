package qouteall.imm_ptl.core.portal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.animation.UnilateralPortalState;
import qouteall.q_misc_util.Helper;
import qouteall.q_misc_util.my_util.DQuaternion;

/**
 * Portals can be saved in structures.
 * When a structure is placed somewhere else, or with being rotated or mirrored,
 * its portals should still connect the same parts of the structure.
 * <p>
 * If the destination is inside the structure, it's moved together with the structure.
 * Otherwise it stays at the same place in the world.
 * {@link PortalExtension#structureDestination} can override this.
 */
public class PortalStructurePlacement {
    public static final String RELATIVE = "relative";
    public static final String ABSOLUTE = "absolute";
    
    /**
     * @param portal            its position is already transformed, the other things are not
     * @param nbt               the saved entity. It contains the original position in the world
     * @param positionInside    the position in the structure before being rotated and mirrored
     * @param structureSize     the size before being rotated and mirrored
     */
    public static void onPlaced(
        Portal portal, CompoundTag nbt, Vec3 positionInside, Vec3 structureSize,
        ResourceKey<Level> dimension, Mirror mirror, Rotation rotation
    ) {
        Vec3 originalPos = nbt.read("Pos", Vec3.CODEC).orElse(null);
        if (originalPos == null) {
            return;
        }
        ResourceKey<Level> originalDimension = nbt.contains("dimensionFrom") ?
            // it's not saved by older versions
            Helper.getWorldId(nbt, "dimensionFrom") : dimension;
        
        Vec3 newPos = portal.getOriginPos();
        Vec3 destinationOffset = portal.getDestPos().subtract(originalPos);
        boolean isSameDimension = portal.getDestDim() == originalDimension;
        boolean isInside = isSameDimension && new AABB(Vec3.ZERO, structureSize).inflate(0.01)
            .contains(positionInside.add(destinationOffset));
        
        String option = PortalExtension.get(portal).structureDestination;
        boolean isRelative = option == null ? isInside : option.equals(RELATIVE);
        
        boolean isMirrored = mirror != Mirror.NONE;
        // A mirrored portal would face to the other direction. Flipping it makes it correct again.
        Vec3 axisW = transform(portal.getAxisW(), mirror, rotation).scale(isMirrored ? -1 : 1);
        Vec3 axisH = transform(portal.getAxisH(), mirror, rotation);
        portal.setAxisW(axisW);
        portal.setAxisH(axisH);
        if (isMirrored) {
            portal.setPortalShape(portal.getPortalShape().getFlipped());
        }
        
        if (isRelative) {
            portal.setDestination(newPos.add(transform(destinationOffset, mirror, rotation)));
            if (isSameDimension) {
                portal.setDestDim(dimension);
            }
            // both sides are rotated
            portal.setRotation(transform(portal.getRotation(), mirror, rotation));
        }
        else if (!isMirrored && rotation != Rotation.NONE) {
            // only this side is rotated
            DQuaternion thisSideRotation = getQuaternion(rotation);
            DQuaternion oldRotation = portal.getRotation();
            portal.setRotation(
                (oldRotation == null ? DQuaternion.identity : oldRotation)
                    .hamiltonProduct(thisSideRotation.getConjugated())
            );
        }
        
        UnilateralPortalState thisSide = portal.animation.thisSideReferenceState;
        if (thisSide != null) {
            portal.animation.thisSideReferenceState = transform(
                thisSide, originalPos, newPos, dimension, mirror, rotation
            );
        }
        UnilateralPortalState otherSide = portal.animation.otherSideReferenceState;
        if (otherSide != null && isRelative) {
            portal.animation.otherSideReferenceState = transform(
                otherSide, originalPos, newPos, portal.getDestDim(), mirror, rotation
            );
        }
        
        // The connected portals get new ids. Without this it may connect to the portals that were saved.
        PortalExtension extension = PortalExtension.get(portal);
        extension.flippedPortalId = null;
        extension.reversePortalId = null;
        extension.parallelPortalId = null;
    }
    
    /** It does the same as the transformation of positions in structures. */
    private static Vec3 transform(Vec3 vec, Mirror mirror, Rotation rotation) {
        Vec3 mirrored = switch (mirror) {
            case NONE -> vec;
            case LEFT_RIGHT -> new Vec3(vec.x, vec.y, -vec.z);
            case FRONT_BACK -> new Vec3(-vec.x, vec.y, vec.z);
        };
        return switch (rotation) {
            case NONE -> mirrored;
            case CLOCKWISE_90 -> new Vec3(-mirrored.z, mirrored.y, mirrored.x);
            case CLOCKWISE_180 -> new Vec3(-mirrored.x, mirrored.y, -mirrored.z);
            case COUNTERCLOCKWISE_90 -> new Vec3(mirrored.z, mirrored.y, -mirrored.x);
        };
    }
    
    private static @Nullable DQuaternion transform(
        @Nullable DQuaternion quaternion, Mirror mirror, Rotation rotation
    ) {
        if (quaternion == null) {
            return null;
        }
        // the turning direction is reversed in a mirror
        Vec3 axis = transform(new Vec3(quaternion.x, quaternion.y, quaternion.z), mirror, rotation)
            .scale(mirror == Mirror.NONE ? 1 : -1);
        return new DQuaternion(axis.x, axis.y, axis.z, quaternion.w);
    }
    
    private static DQuaternion getQuaternion(Rotation rotation) {
        double degrees = switch (rotation) {
            case NONE -> 0;
            case CLOCKWISE_90 -> -90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> 90;
        };
        return DQuaternion.rotationByDegrees(new Vec3(0, 1, 0), degrees);
    }
    
    private static UnilateralPortalState transform(
        UnilateralPortalState state, Vec3 originalPos, Vec3 newPos,
        ResourceKey<Level> dimension, Mirror mirror, Rotation rotation
    ) {
        DQuaternion orientation = state.orientation();
        Vec3 axisW = transform(orientation.rotate(new Vec3(1, 0, 0)), mirror, rotation)
            .scale(mirror == Mirror.NONE ? 1 : -1);
        Vec3 axisH = transform(orientation.rotate(new Vec3(0, 1, 0)), mirror, rotation);
        return new UnilateralPortalState(
            dimension,
            newPos.add(transform(state.position().subtract(originalPos), mirror, rotation)),
            PortalManipulation.getPortalOrientationQuaternion(axisW, axisH),
            state.width(), state.height(), state.thickness()
        );
    }
}
