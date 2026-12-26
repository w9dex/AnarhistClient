package dev.features.characters.cosmetic;

import dev.boot.Ruhtles;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public record Cosmetic(String id, String name, String type, int frames, boolean icon, boolean remote) {
    public static final String CAPE = "cape";

    public Cosmetic(String id, String name, String type, int frames, boolean icon) {
        this(id, name, type, frames, icon, false);
    }

    public @Nullable Identifier texture() {
        if (remote) return RemoteCosmetics.texture(id + ".png");
        return Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/cosmetics/" + id + ".png");
    }

    public @Nullable Identifier iconTexture() {
        if (remote) return RemoteCosmetics.texture("icons/" + id + ".png");
        return Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/cosmetics/icons/" + id + ".png");
    }

    public boolean isCape() {
        return CAPE.equals(type);
    }
}
