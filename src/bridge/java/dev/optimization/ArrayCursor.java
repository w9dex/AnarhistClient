package dev.optimization;

import java.util.Iterator;
import java.util.NoSuchElementException;

public final class ArrayCursor<T> implements Iterator<T> {
    private final T[] items;
    private int at;

    public ArrayCursor(T[] items) {
        this.items = items;
    }

    public int size() {
        return items.length;
    }

    public ArrayCursor<T> rewind() {
        at = 0;
        return this;
    }

    @Override
    public boolean hasNext() {
        return at < items.length;
    }

    @Override
    public T next() {
        if (at >= items.length) throw new NoSuchElementException();
        return items[at++];
    }
}
