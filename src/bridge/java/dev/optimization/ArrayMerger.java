package dev.optimization;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import it.unimi.dsi.fastutil.doubles.DoubleLists;
import net.minecraft.world.phys.shapes.IndexMerger;

public final class ArrayMerger implements IndexMerger {
    private static final DoubleList EMPTY = DoubleLists.unmodifiable(DoubleArrayList.wrap(new double[]{0.0}));

    private final double[] result;
    private final int[] firstIndices;
    private final int[] secondIndices;
    private final int resultLength;

    public ArrayMerger(DoubleList firstList, DoubleList secondList, boolean firstOnlyMatters, boolean secondOnlyMatters) {
        double[] first = elements(firstList);
        double[] second = elements(secondList);
        int firstSize = firstList.size();
        int secondSize = secondList.size();
        int capacity = firstSize + secondSize;
        result = new double[capacity];
        firstIndices = new int[capacity];
        secondIndices = new int[capacity];
        double lastValue = Double.NaN;
        int resultIndex = 0;
        int firstIndex = 0;
        int secondIndex = 0;
        while (true) {
            boolean ranOutOfFirst = firstIndex >= firstSize;
            boolean ranOutOfSecond = secondIndex >= secondSize;
            if (ranOutOfFirst && ranOutOfSecond) {
                break;
            }
            boolean choseFirst = !ranOutOfFirst && (ranOutOfSecond || first[firstIndex] < second[secondIndex] + 1.0E-7);
            if (choseFirst) {
                firstIndex++;
                if (!firstOnlyMatters && (secondIndex == 0 || ranOutOfSecond)) {
                    continue;
                }
            } else {
                secondIndex++;
                if (!secondOnlyMatters && (firstIndex == 0 || ranOutOfFirst)) {
                    continue;
                }
            }
            int currentFirst = firstIndex - 1;
            int currentSecond = secondIndex - 1;
            double nextValue = choseFirst ? first[currentFirst] : second[currentSecond];
            if (!(lastValue >= nextValue - 1.0E-7)) {
                firstIndices[resultIndex] = currentFirst;
                secondIndices[resultIndex] = currentSecond;
                result[resultIndex] = nextValue;
                resultIndex++;
                lastValue = nextValue;
            } else {
                firstIndices[resultIndex - 1] = currentFirst;
                secondIndices[resultIndex - 1] = currentSecond;
            }
        }
        resultLength = Math.max(1, resultIndex);
    }

    private static double[] elements(DoubleList list) {
        return list instanceof DoubleArrayList array ? array.elements() : list.toDoubleArray();
    }

    @Override
    public boolean forMergedIndexes(IndexMerger.IndexConsumer consumer) {
        int length = resultLength - 1;
        for (int i = 0; i < length; i++) {
            if (!consumer.merge(firstIndices[i], secondIndices[i], i)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int size() {
        return resultLength;
    }

    @Override
    public DoubleList getList() {
        return resultLength <= 1 ? EMPTY : DoubleArrayList.wrap(result, resultLength);
    }
}
