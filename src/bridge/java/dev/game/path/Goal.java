package dev.game.path;

import net.minecraft.core.BlockPos;

public interface Goal {
    boolean reached(int x, int y, int z);

    double heuristic(int x, int y, int z);

    BlockPos display();

    static Goal block(BlockPos pos) {
        return new Goal() {
            public boolean reached(int x, int y, int z) {
                return x == pos.getX() && y == pos.getY() && z == pos.getZ();
            }

            public double heuristic(int x, int y, int z) {
                return distance(x - pos.getX(), y - pos.getY(), z - pos.getZ());
            }

            public BlockPos display() {
                return pos;
            }
        };
    }

    static Goal near(BlockPos pos, double radius) {
        return new Goal() {
            public boolean reached(int x, int y, int z) {
                return pos.distToCenterSqr(x + 0.5, y + 0.5, z + 0.5) <= radius * radius;
            }

            public double heuristic(int x, int y, int z) {
                return Math.max(0, distance(x - pos.getX(), y - pos.getY(), z - pos.getZ()) - radius * PathWorld.SPRINT);
            }

            public BlockPos display() {
                return pos;
            }
        };
    }

    static Goal column(int gx, int gz) {
        return new Goal() {
            public boolean reached(int x, int y, int z) {
                return x == gx && z == gz;
            }

            public double heuristic(int x, int y, int z) {
                return distance(x - gx, 0, z - gz);
            }

            public BlockPos display() {
                return new BlockPos(gx, 64, gz);
            }
        };
    }

    static Goal touching(BlockPos target) {
        return new Goal() {
            public boolean reached(int x, int y, int z) {
                return touches(x, y, z) || touches(x, y + 1, z);
            }

            private boolean touches(int x, int y, int z) {
                int d = Math.abs(x - target.getX()) + Math.abs(y - target.getY()) + Math.abs(z - target.getZ());
                return d == 1;
            }

            public double heuristic(int x, int y, int z) {
                return Math.max(0, distance(x - target.getX(), y - target.getY(), z - target.getZ()) - PathWorld.SPRINT);
            }

            public BlockPos display() {
                return target;
            }
        };
    }

    static Goal reach(BlockPos target, double reach) {
        return new Goal() {
            public boolean reached(int x, int y, int z) {
                if (x == target.getX() && z == target.getZ() && (y == target.getY() || y + 1 == target.getY())) return false;
                double dx = x + 0.5 - (target.getX() + 0.5), dy = y + 1.62 - (target.getY() + 0.5), dz = z + 0.5 - (target.getZ() + 0.5);
                return dx * dx + dy * dy + dz * dz <= reach * reach;
            }

            public double heuristic(int x, int y, int z) {
                return Math.max(0, distance(x - target.getX(), y - target.getY(), z - target.getZ()) - reach * PathWorld.SPRINT);
            }

            public BlockPos display() {
                return target;
            }
        };
    }

    static double distance(int dx, int dy, int dz) {
        double flat = Math.sqrt((double) dx * dx + (double) dz * dz);
        return flat * PathWorld.SPRINT + Math.abs(dy) * (dy > 0 ? PathWorld.JUMP : 1.0);
    }
}
