package dev.optimization.ducks;

import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public interface BlockStateCacheAccess {
    VoxelShape getCollisionShape();

    void setCollisionShape(VoxelShape newShape);

    boolean[] getFaceSturdy();

    void setFaceSturdy(boolean[] newFaceSturdyArray);
}
