package dev.optimization;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.List;

public final class EntityOcclusion {
    private static final int MAX_SPAN = 2;
    private static final LongOpenHashSet VISIBLE = new LongOpenHashSet();

    private EntityOcclusion() {
    }

    public static void capture(List<SectionRenderDispatcher.RenderSection> sections) {
        VISIBLE.clear();
        for (int index = 0, size = sections.size(); index < size; index++) VISIBLE.add(sections.get(index).getSectionNode());
    }

    public static boolean hidden(Entity entity) {
        if (VISIBLE.isEmpty()) return false;
        AABB box = entity.getBoundingBox();
        int minX = SectionPos.blockToSectionCoord(box.minX);
        int minY = SectionPos.blockToSectionCoord(box.minY);
        int minZ = SectionPos.blockToSectionCoord(box.minZ);
        int maxX = SectionPos.blockToSectionCoord(box.maxX);
        int maxY = SectionPos.blockToSectionCoord(box.maxY);
        int maxZ = SectionPos.blockToSectionCoord(box.maxZ);
        if (maxX - minX > MAX_SPAN || maxY - minY > MAX_SPAN || maxZ - minZ > MAX_SPAN) return false;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (VISIBLE.contains(SectionPos.asLong(x, y, z))) return false;
                }
            }
        }
        return true;
    }
}
