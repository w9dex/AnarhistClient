package dev.features.chain;

import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class ChainIcons {
    private static final Map<String, Optional<Identifier>> TEXTURES = new HashMap<>();

    private ChainIcons() {
    }

    public static Icon icon(Chain.Type type) {
        return switch (type) {
            case SMELT -> IconFont.HUD_FLASK;
            case CRAFT -> IconFont.GRID;
            case MODULE -> IconFont.HUD_POWER;
            case COMMAND -> IconFont.KEYBOARD;
            case WAIT -> IconFont.CLOCK;
        };
    }

    public static String itemOf(Chain.Step step) {
        return switch (step.type) {
            case SMELT, CRAFT, MODULE -> step.item;
            default -> "";
        };
    }

    public static @Nullable Identifier texture(String itemId) {
        if (itemId == null || itemId.isBlank()) return null;
        return TEXTURES.computeIfAbsent(itemId, id -> {
            Item item = Chain.item(id);
            if (item == null) return Optional.empty();
            Identifier key = BuiltInRegistries.ITEM.getKey(item);
            Identifier texture = Identifier.fromNamespaceAndPath(key.getNamespace(), "textures/item/" + key.getPath() + ".png");
            return Minecraft.getInstance().getResourceManager().getResource(texture).isPresent() ? Optional.of(texture) : Optional.empty();
        }).orElse(null);
    }

    public static void draw(Renderer2D r, Chain.Step step, float cx, float cy, float size, int iconColor, float alpha) {
        Identifier texture = texture(itemOf(step));
        if (texture != null) {
            float s = size * 1.15f;
            r.texture(texture, cx - s / 2, cy - s / 2, s, s, 0, 0, 1, 1, 0, Color.withAlpha(Color.WHITE, alpha), false);
        } else {
            r.icon(icon(step.type), cx, cy, size, Color.multiplyAlpha(iconColor, alpha), 0.07f);
        }
    }
}
