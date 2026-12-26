package dev.optimization;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.ScreenArea;

import java.util.ArrayList;

public final class SpatialList<E extends ScreenArea> extends ArrayList<E> {
    private static final int CELL_SHIFT = 5;

    private final Long2ObjectOpenHashMap<ArrayList<ScreenRectangle>> cells = new Long2ObjectOpenHashMap<>();
    private int indexedChanges;
    private int left = Integer.MAX_VALUE;
    private int top = Integer.MAX_VALUE;
    private int right = Integer.MIN_VALUE;
    private int bottom = Integer.MIN_VALUE;

    @Override
    public boolean add(E element) {
        int before = modCount;
        boolean added = super.add(element);
        if (indexedChanges == before) {
            ScreenRectangle bounds = element.bounds();
            if (bounds != null) index(bounds);
            indexedChanges = modCount;
        }
        return added;
    }

    public boolean indexed() {
        return indexedChanges == modCount;
    }

    public boolean intersects(ScreenRectangle bounds) {
        if (left >= bounds.right() || right <= bounds.left() || top >= bounds.bottom() || bottom <= bounds.top()) return false;
        int fromX = bounds.left() >> CELL_SHIFT;
        int toX = (bounds.right() - 1) >> CELL_SHIFT;
        int fromY = bounds.top() >> CELL_SHIFT;
        int toY = (bounds.bottom() - 1) >> CELL_SHIFT;
        for (int cx = fromX; cx <= toX; cx++) {
            for (int cy = fromY; cy <= toY; cy++) {
                ArrayList<ScreenRectangle> cell = cells.get(key(cx, cy));
                if (cell == null) continue;
                for (int i = 0, n = cell.size(); i < n; i++) {
                    if (cell.get(i).intersects(bounds)) return true;
                }
            }
        }
        return false;
    }

    private void index(ScreenRectangle bounds) {
        if (bounds.right() <= bounds.left() || bounds.bottom() <= bounds.top()) return;
        left = Math.min(left, bounds.left());
        top = Math.min(top, bounds.top());
        right = Math.max(right, bounds.right());
        bottom = Math.max(bottom, bounds.bottom());
        int toX = (bounds.right() - 1) >> CELL_SHIFT;
        int toY = (bounds.bottom() - 1) >> CELL_SHIFT;
        for (int cx = bounds.left() >> CELL_SHIFT; cx <= toX; cx++) {
            for (int cy = bounds.top() >> CELL_SHIFT; cy <= toY; cy++) {
                cells.computeIfAbsent(key(cx, cy), k -> new ArrayList<>(4)).add(bounds);
            }
        }
    }

    private static long key(int cx, int cy) {
        return (long) cx << 32 | (cy & 0xFFFFFFFFL);
    }
}
