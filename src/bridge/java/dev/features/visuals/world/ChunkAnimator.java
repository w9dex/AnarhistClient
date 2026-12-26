package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class ChunkAnimator extends Module {
    private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
    private static final int MAX_REMEMBERED_SECTIONS = 65_536;
    private static final int NEARBY_RADIUS = 32;
    private static volatile @Nullable ChunkAnimator instance;

    private final ModeSetting mode = add(new ModeSetting("Mode", "How sections come into place", "Rise", List.of("Rise", "Drop", "Slide")));
    private final ModeSetting easing = add(new ModeSetting("Easing", "The shape of the motion", "Out Cubic", List.of("Out Cubic", "Out Back", "Out Bounce")));
    private final NumberSetting duration = add(new NumberSetting("Duration", "How long a section takes to settle, in seconds", 0.7, 0.2, 2, 0.05));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far a section travels, in blocks", 16, 4, 64, 1));
    private final Long2LongLinkedOpenHashMap firstUploads = new Long2LongLinkedOpenHashMap();

    public ChunkAnimator() {
        super("ChunkAnimator", "Loaded chunks rise, drop or slide into place", Category.RENDER);
        instance = this;
    }

    public static BlockPos offset(BlockPos origin, long uploadedTime, long now) {
        ChunkAnimator module = instance;
        if (SODIUM || module == null || !module.isEnabled() || uploadedTime == 0L) return origin;

        // A resource reload or terrain rebuild uploads another mesh for an existing section.
        // Reuse its first upload so the settled terrain doesn't animate a second time.
        long firstUpload = module.firstUploads.putIfAbsent(origin.asLong(), uploadedTime);
        if (firstUpload == 0) {
            firstUpload = uploadedTime;
            if (module.firstUploads.size() > MAX_REMEMBERED_SECTIONS) module.firstUploads.removeFirstLong();
        }
        long ms = (long) (module.duration.get() * 1000);
        long elapsed = now - firstUpload;
        if (elapsed >= ms || elapsed < 0) return origin;

        Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
        double dx = origin.getX() + 8 - eye.x;
        double dz = origin.getZ() + 8 - eye.z;
        if (dx * dx + dz * dz < NEARBY_RADIUS * NEARBY_RADIUS) return origin;

        float t = (float) elapsed / ms;
        float left = 1 - ease(module.easing.get(), t);
        int travel = Math.round(left * module.distance.getFloat());
        if (travel == 0) return origin;

        return switch (module.mode.get()) {
            case "Drop" -> origin.offset(0, travel, 0);
            case "Slide" -> slide(origin, travel);
            default -> origin.offset(0, -travel, 0);
        };
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        firstUploads.clear();
    }

    @Override
    protected void onDisable() {
        firstUploads.clear();
    }

    private static BlockPos slide(BlockPos origin, int travel) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return origin.offset(0, -travel, 0);
        Vec3 eye = mc.player.position();
        double dx = origin.getX() + 8 - eye.x;
        double dz = origin.getZ() + 8 - eye.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1) return origin.offset(0, -travel, 0);
        return origin.offset((int) Math.round(dx / len * travel), 0, (int) Math.round(dz / len * travel));
    }

    private static float ease(String name, float t) {
        return switch (name) {
            case "Out Back" -> {
                float c1 = 1.70158f, c3 = c1 + 1;
                float u = t - 1;
                yield 1 + c3 * u * u * u + c1 * u * u;
            }
            case "Out Bounce" -> bounce(t);
            default -> {
                float u = 1 - t;
                yield 1 - u * u * u;
            }
        };
    }

    private static float bounce(float t) {
        float n1 = 7.5625f, d1 = 2.75f;
        if (t < 1 / d1) return n1 * t * t;
        if (t < 2 / d1) return n1 * (t -= 1.5f / d1) * t + 0.75f;
        if (t < 2.5 / d1) return n1 * (t -= 2.25f / d1) * t + 0.9375f;
        return n1 * (t -= 2.625f / d1) * t + 0.984375f;
    }
}
