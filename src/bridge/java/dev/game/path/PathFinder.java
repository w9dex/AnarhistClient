package dev.game.path;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PathFinder {
    public enum Status { RUNNING, FOUND, PARTIAL, FAILED }

    private static final double[][] CARDINAL = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
    private static final double[][] DIAGONAL = { { 1, 1 }, { 1, -1 }, { -1, 1 }, { -1, -1 } };

    private final PathWorld world;
    private final Goal goal;
    private final BlockPos start;
    private final int maxNodes;
    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final Heap open = new Heap();
    private Node best;
    private Status status = Status.RUNNING;
    private @Nullable List<Move> result;
    private int expanded;

    public PathFinder(PathWorld world, BlockPos start, Goal goal, int maxNodes) {
        this.world = world;
        this.goal = goal;
        this.start = start;
        this.maxNodes = maxNodes;
        Node first = node(start.getX(), start.getY(), start.getZ());
        first.g = 0;
        first.h = goal.heuristic(start.getX(), start.getY(), start.getZ());
        open.add(first);
        best = first;
    }

    public Status status() {
        return status;
    }

    public @Nullable List<Move> result() {
        return result;
    }

    public Goal goal() {
        return goal;
    }

    public int expanded() {
        return expanded;
    }

    public Status step(long budgetNanos) {
        if (status != Status.RUNNING) return status;
        long end = System.nanoTime() + budgetNanos;
        while (!open.isEmpty()) {
            Node current = open.poll();
            current.closed = true;
            if (goal.reached(current.x, current.y, current.z)) {
                finish(current, Status.FOUND);
                return status;
            }
            if (current.h < best.h || current.h == best.h && current.g < best.g) best = current;
            expand(current);
            expanded++;
            if (expanded >= maxNodes) {
                finish(best, best == nodes.get(BlockPos.asLong(start.getX(), start.getY(), start.getZ())) ? Status.FAILED : Status.PARTIAL);
                return status;
            }
            if ((expanded & 31) == 0 && System.nanoTime() > end) return status;
        }
        finish(best, best.parent == null ? Status.FAILED : Status.PARTIAL);
        return status;
    }

    private void finish(Node end, Status how) {
        List<Move> moves = new ArrayList<>();
        for (Node n = end; n.parent != null; n = n.parent) moves.add(n.move);
        Collections.reverse(moves);
        result = moves.isEmpty() && how != Status.FOUND ? null : moves;
        status = result == null ? Status.FAILED : how;
    }

    private Node node(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        Node n = nodes.get(key);
        if (n == null) {
            n = new Node(x, y, z);
            nodes.put(key, n);
        }
        return n;
    }

    private void offer(Node from, Move move) {
        BlockPos to = move.to();
        Node n = node(to.getX(), to.getY(), to.getZ());
        if (n.closed) return;
        double g = from.g + move.cost();
        if (g >= n.g) return;
        n.g = g;
        n.parent = from;
        n.move = move;
        if (n.heapIndex < 0) {
            n.h = goal.heuristic(n.x, n.y, n.z);
            open.add(n);
        } else {
            open.update(n);
        }
    }

    private void expand(Node n) {
        int x = n.x, y = n.y, z = n.z;
        BlockPos from = new BlockPos(x, y, z);
        boolean inWater = world.water(x, y, z);
        double walk = inWater ? PathWorld.SWIM : PathWorld.SPRINT;

        for (double[] d : CARDINAL) {
            int tx = x + (int) d[0], tz = z + (int) d[1];
            if (!world.loaded(tx, tz)) continue;
            traverse(n, from, tx, y, tz, walk);
            ascend(n, from, x, y, z, tx, tz, walk);
            descend(n, from, tx, y, tz, walk);
        }
        for (double[] d : DIAGONAL) {
            int tx = x + (int) d[0], tz = z + (int) d[1];
            if (!world.loaded(tx, tz)) continue;
            if (!world.passable(tx, y, z) || !world.passable(tx, y + 1, z) || !world.passable(x, y, tz) || !world.passable(x, y + 1, tz)) continue;
            if (world.canStand(tx, y, tz)) offer(n, new Move(Move.Type.WALK, from, new BlockPos(tx, y, tz), walk * Math.sqrt(2), List.of(), null));
        }
        if (world.allowBreak && !inWater && world.standable(x, y - 2, z)) {
            double cost = world.breakCost(x, y - 1, z);
            if (cost < PathWorld.INFINITY && cost > 0) {
                offer(n, new Move(Move.Type.DIG_DOWN, from, new BlockPos(x, y - 1, z), cost + 2, List.of(new BlockPos(x, y - 1, z)), null));
            }
        }
        if (world.allowPlace && !inWater && world.standable(x, y - 1, z)) {
            double head = world.breakCost(x, y + 2, z);
            if (head < PathWorld.INFINITY) {
                List<BlockPos> breaks = head > 0 ? List.of(new BlockPos(x, y + 2, z)) : List.of();
                offer(n, new Move(Move.Type.PILLAR, from, new BlockPos(x, y + 1, z), PathWorld.JUMP + PathWorld.PLACE + head, breaks, from));
            }
        }
        if (inWater) {
            if (world.passable(x, y + 1, z) && world.passable(x, y + 2, z)) offer(n, new Move(Move.Type.SWIM, from, new BlockPos(x, y + 1, z), PathWorld.SWIM, List.of(), null));
            if (world.water(x, y - 1, z)) offer(n, new Move(Move.Type.SWIM, from, new BlockPos(x, y - 1, z), PathWorld.SWIM, List.of(), null));
        }
    }

    private void traverse(Node n, BlockPos from, int tx, int y, int tz, double walk) {
        double feet = world.breakCost(tx, y, tz);
        if (feet >= PathWorld.INFINITY) return;
        double head = world.breakCost(tx, y + 1, tz);
        if (head >= PathWorld.INFINITY) return;
        List<BlockPos> breaks = breaks(tx, y + 1, tz, head, tx, y, tz, feet);
        BlockPos to = new BlockPos(tx, y, tz);
        if (world.standable(tx, y - 1, tz) || world.water(tx, y, tz)) {
            offer(n, new Move(Move.Type.WALK, from, to, walk + feet + head, breaks, null));
        } else if (world.allowPlace && world.canPlaceAt(tx, y - 1, tz) && world.passable(tx, y - 2, tz)) {
            offer(n, new Move(Move.Type.BRIDGE, from, to, walk + PathWorld.PLACE + feet + head, breaks, new BlockPos(tx, y - 1, tz)));
        }
    }

    private void ascend(Node n, BlockPos from, int x, int y, int z, int tx, int tz, double walk) {
        if (!world.standable(tx, y, tz)) return;
        double above = world.breakCost(x, y + 2, z);
        if (above >= PathWorld.INFINITY) return;
        double feet = world.breakCost(tx, y + 1, tz);
        if (feet >= PathWorld.INFINITY) return;
        double head = world.breakCost(tx, y + 2, tz);
        if (head >= PathWorld.INFINITY) return;
        List<BlockPos> breaks = new ArrayList<>(3);
        if (above > 0) breaks.add(new BlockPos(x, y + 2, z));
        if (head > 0) breaks.add(new BlockPos(tx, y + 2, tz));
        if (feet > 0) breaks.add(new BlockPos(tx, y + 1, tz));
        offer(n, new Move(Move.Type.ASCEND, from, new BlockPos(tx, y + 1, tz), walk + PathWorld.JUMP + above + feet + head, breaks, null));
    }

    private void descend(Node n, BlockPos from, int tx, int y, int tz, double walk) {
        if (world.standable(tx, y - 1, tz) || world.water(tx, y, tz)) return;
        if (!world.passable(tx, y, tz) || !world.passable(tx, y + 1, tz)) return;
        for (int k = 1; k <= Math.max(world.maxFall, 3) + 20; k++) {
            int ty = y - k;
            if (!world.passable(tx, ty, tz)) return;
            if (world.water(tx, ty, tz)) {
                offer(n, new Move(Move.Type.DESCEND, from, new BlockPos(tx, ty, tz), walk + k * 1.2, List.of(), null));
                return;
            }
            if (world.standable(tx, ty - 1, tz)) {
                if (k > world.maxFall) return;
                offer(n, new Move(Move.Type.DESCEND, from, new BlockPos(tx, ty, tz), walk + fallTicks(k), List.of(), null));
                return;
            }
        }
    }

    private static double fallTicks(int blocks) {
        return Math.sqrt(blocks * 2 / 0.08) * 0.5 + 1;
    }

    private static List<BlockPos> breaks(int hx, int hy, int hz, double head, int fx, int fy, int fz, double feet) {
        if (head <= 0 && feet <= 0) return List.of();
        List<BlockPos> list = new ArrayList<>(2);
        if (head > 0) list.add(new BlockPos(hx, hy, hz));
        if (feet > 0) list.add(new BlockPos(fx, fy, fz));
        return list;
    }

    private static final class Node {
        final int x, y, z;
        double g = Double.MAX_VALUE;
        double h;
        @Nullable Node parent;
        @Nullable Move move;
        boolean closed;
        int heapIndex = -1;

        Node(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        double f() {
            return g + h;
        }
    }

    private static final class Heap {
        private Node[] items = new Node[1024];
        private int size;

        boolean isEmpty() {
            return size == 0;
        }

        void add(Node n) {
            if (size == items.length) items = java.util.Arrays.copyOf(items, size * 2);
            items[size] = n;
            n.heapIndex = size;
            up(size++);
        }

        void update(Node n) {
            up(n.heapIndex);
        }

        Node poll() {
            Node top = items[0];
            items[0] = items[--size];
            items[0].heapIndex = 0;
            items[size] = null;
            if (size > 0) down(0);
            top.heapIndex = -1;
            return top;
        }

        private void up(int i) {
            Node n = items[i];
            while (i > 0) {
                int p = (i - 1) >> 1;
                if (items[p].f() <= n.f()) break;
                items[i] = items[p];
                items[i].heapIndex = i;
                i = p;
            }
            items[i] = n;
            n.heapIndex = i;
        }

        private void down(int i) {
            Node n = items[i];
            while (true) {
                int l = 2 * i + 1;
                if (l >= size) break;
                int c = l + 1 < size && items[l + 1].f() < items[l].f() ? l + 1 : l;
                if (items[c].f() >= n.f()) break;
                items[i] = items[c];
                items[i].heapIndex = i;
                i = c;
            }
            items[i] = n;
            n.heapIndex = i;
        }
    }
}
