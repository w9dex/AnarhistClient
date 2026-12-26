package dev.features.warden;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.core.module.setting.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.LevelResource;
import java.util.ArrayList;
import java.util.List;

final class WardenMarks extends Setting<List<WardenMarks.Mark>> {
    record Mark(String world, BlockPos pos, boolean storage) {}

    WardenMarks() {
        super("Chest marks", "Containers selected with .looter", List.of());
        visibleWhen(() -> false);
    }

    private String world(Minecraft mc) {
        String server = mc.getCurrentServer() != null ? mc.getCurrentServer().ip :
            mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toString() : "local";
        return server + "|" + mc.level.dimension().identifier();
    }

    List<Mark> here(Minecraft mc) {
        String world = world(mc);
        return get().stream().filter(mark -> mark.world.equals(world)).toList();
    }

    void put(Minecraft mc, BlockPos pos, boolean storage) {
        var next = new ArrayList<>(get());
        String world = world(mc);
        next.removeIf(mark -> mark.world.equals(world) && mark.pos.equals(pos));
        next.add(new Mark(world, pos.immutable(), storage));
        set(List.copyOf(next));
    }

    void remove(Mark mark) {
        var next = new ArrayList<>(get());
        next.remove(mark);
        set(List.copyOf(next));
    }

    public JsonElement save() {
        JsonArray out = new JsonArray();
        for (Mark mark : get()) {
            JsonObject obj = new JsonObject();
            obj.addProperty("world", mark.world);
            obj.addProperty("pos", mark.pos.asLong());
            obj.addProperty("storage", mark.storage);
            out.add(obj);
        }
        return out;
    }

    public boolean load(JsonElement data) {
        if (!data.isJsonArray()) return false;
        List<Mark> next = new ArrayList<>();
        try {
            for (JsonElement entry : data.getAsJsonArray()) {
                var obj = entry.getAsJsonObject();
                next.add(new Mark(obj.get("world").getAsString(), BlockPos.of(obj.get("pos").getAsLong()), obj.get("storage").getAsBoolean()));
            }
        } catch (RuntimeException malformed) {
            return false;
        }
        set(List.copyOf(next));
        return true;
    }
}
