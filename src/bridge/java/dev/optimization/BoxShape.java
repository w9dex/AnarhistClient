package dev.optimization;

import dev.mixin.optimization.accessors.VoxelShapeAccess;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.AxisCycle;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class BoxShape extends VoxelShape {
    private static final double EPSILON = 1.0E-7;
    private static final Direction.Axis[] AXES = Direction.Axis.values();

    private final double minX;
    private final double minY;
    private final double minZ;
    private final double maxX;
    private final double maxY;
    private final double maxZ;
    private DoubleList xs;
    private DoubleList ys;
    private DoubleList zs;

    public BoxShape(DiscreteVoxelShape unit, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        super(unit);
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
    }

    public int overlaps(VoxelShape other) {
        DiscreteVoxelShape unit = ((VoxelShapeAccess) other).getShape();
        if (unit.getXSize() != 1 || unit.getYSize() != 1 || unit.getZSize() != 1 || unit.isEmpty() || tiny(this) || tiny(other)) {
            return -1;
        }
        for (Direction.Axis axis : AXES) {
            if (!(max(axis) - EPSILON > other.min(axis) && min(axis) < other.max(axis) - EPSILON)) {
                return 0;
            }
        }
        return 1;
    }

    private static boolean tiny(VoxelShape shape) {
        for (Direction.Axis axis : AXES) {
            if (shape.min(axis) + 3 * EPSILON >= shape.max(axis)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public DoubleList getCoords(Direction.Axis axis) {
        int index = axis.ordinal();
        if (index == 0) {
            return xs != null ? xs : (xs = DoubleArrayList.wrap(new double[]{minX, maxX}));
        }
        if (index == 1) {
            return ys != null ? ys : (ys = DoubleArrayList.wrap(new double[]{minY, maxY}));
        }
        return zs != null ? zs : (zs = DoubleArrayList.wrap(new double[]{minZ, maxZ}));
    }

    @Override
    protected double get(Direction.Axis axis, int index) {
        if (index != 0 && index != 1) {
            throw new IndexOutOfBoundsException(index);
        }
        return index == 0 ? min(axis) : max(axis);
    }

    @Override
    public double min(Direction.Axis axis) {
        int index = axis.ordinal();
        return index == 0 ? minX : index == 1 ? minY : minZ;
    }

    @Override
    public double max(Direction.Axis axis) {
        int index = axis.ordinal();
        return index == 0 ? maxX : index == 1 ? maxY : maxZ;
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public AABB bounds() {
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Override
    public VoxelShape move(double dx, double dy, double dz) {
        return new BoxShape(shape, minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    @Override
    protected int findIndex(Direction.Axis axis, double coord) {
        return coord < max(axis) ? coord < min(axis) ? -1 : 0 : 1;
    }

    @Override
    protected double collideX(AxisCycle transform, AABB moving, double distance) {
        if (Math.abs(distance) < EPSILON) {
            return 0.0;
        }
        AxisCycle inverse = transform.inverse();
        Direction.Axis a = inverse.cycle(Direction.Axis.X);
        Direction.Axis b = inverse.cycle(Direction.Axis.Y);
        Direction.Axis c = inverse.cycle(Direction.Axis.Z);
        boolean overlaps = findIndex(b, moving.min(b) + EPSILON) <= 0 && findIndex(b, moving.max(b) - EPSILON) >= 0
                && findIndex(c, moving.min(c) + EPSILON) <= 0 && findIndex(c, moving.max(c) - EPSILON) >= 0;
        if (!overlaps) {
            return distance;
        }
        if (distance > 0.0) {
            double maxA = moving.max(a);
            if (findIndex(a, maxA - EPSILON) == -1) {
                double newDistance = min(a) - maxA;
                if (newDistance >= -EPSILON) {
                    return Math.min(distance, newDistance);
                }
            }
        } else if (distance < 0.0) {
            double minA = moving.min(a);
            if (findIndex(a, minA + EPSILON) == 1) {
                double newDistance = max(a) - minA;
                if (newDistance <= EPSILON) {
                    return Math.max(distance, newDistance);
                }
            }
        }
        return distance;
    }
}
