package dev.game.entity;

import dev.mixin.render.ModelPartAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class MobFaces {
    public record Face(Identifier texture, float u0, float v0, float u1, float v1) {
    }

    private record Region(float u0, float v0, float u1, float v1) {
    }

    private static final Map<EntityType<?>, Optional<Region>> REGIONS = new HashMap<>();

    private MobFaces() {
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static @Nullable Face face(LivingEntity entity, float partialTicks) {
        try {
            EntityRenderer<?, ?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
            if (!(renderer instanceof LivingEntityRenderer living)) return null;

            Optional<Region> region = REGIONS.computeIfAbsent(entity.getType(), type -> Optional.ofNullable(findRegion(living.getModel().root())));
            if (region.isEmpty()) return null;

            LivingEntityRenderState state = (LivingEntityRenderState) ((EntityRenderer) living).createRenderState(entity, partialTicks);
            Identifier texture = living.getTextureLocation(state);
            if (texture == null) return null;
            Region r = region.get();
            return new Face(texture, r.u0, r.v0, r.u1, r.v1);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static @Nullable Region findRegion(ModelPart root) {
        ModelPart head = find(root, 0);
        if (head == null) return null;

        ModelPart.Cube biggest = null;
        float biggestArea = 0;
        for (ModelPart.Cube cube : ((ModelPartAccessor) (Object) head).getCubes()) {
            float area = Math.abs((cube.maxX - cube.minX) * (cube.maxY - cube.minY));
            if (area > biggestArea) {
                biggestArea = area;
                biggest = cube;
            }
        }
        if (biggest == null) return null;

        for (ModelPart.Polygon polygon : biggest.polygons) {
            if (polygon.normal().z() > -0.5f) continue;
            float u0 = Float.MAX_VALUE, v0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
            for (ModelPart.Vertex vertex : polygon.vertices()) {
                u0 = Math.min(u0, vertex.u());
                v0 = Math.min(v0, vertex.v());
                u1 = Math.max(u1, vertex.u());
                v1 = Math.max(v1, vertex.v());
            }
            return square(u0, v0, u1, v1, biggest.maxX - biggest.minX, biggest.maxY - biggest.minY);
        }
        return null;
    }

    private static Region square(float u0, float v0, float u1, float v1, float width, float height) {
        if (width > height * 1.05f) {
            float cut = (u1 - u0) * (1 - height / width) / 2;
            return new Region(u0 + cut, v0, u1 - cut, v1);
        }
        if (height > width * 1.05f) {
            return new Region(u0, v0, u1, v0 + (v1 - v0) * width / height);
        }
        return new Region(u0, v0, u1, v1);
    }

    private static @Nullable ModelPart find(ModelPart part, int depth) {
        if (depth > 6) return null;
        Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).getChildren();
        ModelPart head = children.get("head");
        if (head != null && !((ModelPartAccessor) (Object) head).getCubes().isEmpty()) return head;
        for (ModelPart child : children.values()) {
            ModelPart found = find(child, depth + 1);
            if (found != null) return found;
        }
        if (head != null) {
            for (ModelPart child : ((ModelPartAccessor) (Object) head).getChildren().values()) {
                if (!((ModelPartAccessor) (Object) child).getCubes().isEmpty()) return child;
            }
        }
        return null;
    }
}
