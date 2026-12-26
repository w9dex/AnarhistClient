package dev.optimization;

import com.google.common.collect.MapMaker;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class FlatItems {
    private static final float PIXEL = 1f / 16f + 1.0e-4f;
    private static final int MIN_QUADS = 8;
    private static final Map<List<BakedQuad>, List<BakedQuad>> FRONTS = new MapMaker().weakKeys().concurrencyLevel(1).makeMap();

    private FlatItems() {
    }

    public static List<BakedQuad> fronts(List<BakedQuad> quads) {
        if (quads.size() < MIN_QUADS) return quads;
        return FRONTS.computeIfAbsent(quads, FlatItems::onlyFronts);
    }

    private static List<BakedQuad> onlyFronts(List<BakedQuad> quads) {
        List<BakedQuad> fronts = new ArrayList<>();
        for (BakedQuad quad : quads) {
            if (quad.direction().getAxis() == Direction.Axis.Z) fronts.add(quad);
            else if (!paperThin(quad)) return quads;
        }
        return fronts.isEmpty() ? quads : List.copyOf(fronts);
    }

    private static boolean paperThin(BakedQuad quad) {
        float low = Float.MAX_VALUE;
        float high = -Float.MAX_VALUE;
        for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
            float z = quad.position(vertex).z();
            low = Math.min(low, z);
            high = Math.max(high, z);
        }
        return high - low <= PIXEL;
    }
}
