package dev.gfx.world;

import dev.boot.Ruhtles;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.repository.PackRepository;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class BuiltinPack {
    private static final String MOD_CONTAINER = "dev";

    private final String name;
    private final String title;
    private boolean registered;

    public BuiltinPack(String name, String title) {
        this.name = name;
        this.title = title;
    }

    public void register() {
        Identifier id = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, name);
        FabricLoader.getInstance().getModContainer(MOD_CONTAINER).ifPresent(mod ->
            registered = ResourceLoader.registerBuiltinPack(id, mod, Component.literal(title), PackActivationType.NORMAL));
    }

    public boolean apply(boolean on, boolean reloadAnyway) {
        Minecraft mc = Minecraft.getInstance();
        if (!registered || mc.gui.overlay() != null) return false;
        PackRepository repository = mc.getResourcePackRepository();
        String id = packId(repository);
        if (id == null) return false;
        List<String> ids = new ArrayList<>(repository.getSelectedIds());
        boolean changed = on ? !ids.contains(id) && ids.add(id) : ids.remove(id);
        if (changed) repository.setSelected(ids);
        if (changed || reloadAnyway) mc.reloadResourcePacks();
        return true;
    }

    public boolean isSelected() {
        PackRepository repository = Minecraft.getInstance().getResourcePackRepository();
        String id = packId(repository);
        return id != null && repository.getSelectedIds().contains(id);
    }

    private @Nullable String packId(PackRepository repository) {
        for (String id : repository.getAvailableIds()) {
            if (id.contains(Ruhtles.MOD_ID) && id.endsWith(name)) return id;
        }
        return null;
    }
}
