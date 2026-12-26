package dev.features.rw;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class LootTracker extends Module {
    private static final int MAX_SHOWN = 5;
    private static final float HEIGHT = 24;
    private static final float GAP = 5;
    private static final Map<Identifier, Optional<Identifier>> ICONS = new HashMap<>();

    private final NumberSetting duration = add(new NumberSetting("Duration", "How long each pickup plate stays, seconds", 3.5, 1.5, 8, 0.5));
    private final NumberSetting size = add(new NumberSetting("Size", "Scale of the pickup plates", 1, 0.6, 2, 0.05));
    private final BooleanSetting anyServer = add(new BooleanSetting("Any Server", "Also track pickups outside ReallyWorld", false));

    private static final class Plate {
        final ItemStack stack;
        final String name;
        int count;
        long born;
        final Animation in = new Animation(0);
        final Animation slot = new Animation(-1);

        Plate(ItemStack stack, String name, int count) {
            this.stack = stack;
            this.name = name;
            this.count = count;
            this.born = System.currentTimeMillis();
        }
    }

    private final List<Plate> plates = new ArrayList<>();
    private long lastFrame;

    public LootTracker() {
        super("LootTracker", "Shows a plate when you pick up a ReallyWorld donate item", Category.MISC);
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundTakeItemEntityPacket packet)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || packet.getPlayerId() != mc.player.getId()) return;
        if (!anyServer.isEnabled() && !RwServer.connected()) return;
        Entity entity = mc.level.getEntity(packet.getItemId());
        if (!(entity instanceof ItemEntity item)) return;
        ItemStack stack = item.getItem().copy();
        int amount = Math.max(1, packet.getAmount());
        if (!donate(stack)) return;
        mc.execute(() -> add(stack, amount));
    }

    static boolean donate(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (RwServer.identify(stack) != null) return true;
        Component custom = stack.get(DataComponents.CUSTOM_NAME);
        if (custom == null) return false;
        if (colored(custom)) return true;
        ItemLore lore = stack.get(DataComponents.LORE);
        return lore != null && !lore.lines().isEmpty();
    }

    private static boolean colored(Component component) {
        if (component.getString().indexOf('§') >= 0) return true;
        return component.visit((style, text) -> style.getColor() != null && !text.isBlank() ? Optional.of(Boolean.TRUE) : Optional.empty(), Style.EMPTY).isPresent();
    }

    private void add(ItemStack stack, int amount) {
        if (!isEnabled()) return;
        String name = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        if (name == null || name.isBlank()) name = Lang.tr("Donate item");
        name = name.trim();
        for (Plate plate : plates) {
            if (plate.name.equals(name) && plate.stack.is(stack.getItem())) {
                plate.count += amount;
                plate.born = System.currentTimeMillis();
                return;
            }
        }
        plates.addFirst(new Plate(stack, name, amount));
        while (plates.size() > MAX_SHOWN * 2) plates.removeLast();
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        long nanos = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((nanos - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = nanos;
        if (plates.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.hud.isHidden()) return;

        Renderer2D r = event.renderer;
        float scale = size.getFloat();
        long now = System.currentTimeMillis();
        long life = (long) (duration.get() * 1000);
        float top = r.height() * 0.22f;
        int index = 0;
        for (int i = 0; i < plates.size(); i++) {
            Plate plate = plates.get(i);
            boolean alive = now - plate.born < life && index < MAX_SHOWN;
            float shown = plate.in.update(alive ? 1 : 0, delta, alive ? 10 : 8);
            if (!alive && shown <= 0.01f) {
                plates.remove(i--);
                continue;
            }
            float target = index * (HEIGHT + GAP) * scale;
            if (plate.slot.get() < 0) plate.slot.set(target);
            float offset = plate.slot.update(target, delta, 12);
            if (alive) index++;
            draw(r, plate, top + offset, scale, shown, 1 - Math.min(1, (now - plate.born) / (float) life));
        }
    }

    private void draw(Renderer2D r, Plate plate, float y, float scale, float shown, float left) {
        String prefix = Lang.tr("Picked up") + " ";
        String label = plate.count > 1 ? plate.name + " x" + plate.count : plate.name;
        float text = 10;
        float pad = 7;
        float icon = 14;
        float w = pad + icon + 6 + Theme.MEDIUM.width(prefix, text) + Theme.BOLD.width(label, text) + pad;
        float h = HEIGHT;
        float cx = r.width() / 2;
        int accent = Theme.accentNow();
        float pop = Animation.easeOutBack(Animation.clamp01(shown));

        r.push();
        r.translate(cx, y + h * scale / 2);
        r.scale(scale * (0.85f + 0.15f * pop), scale * (0.85f + 0.15f * pop));
        r.translate(-w / 2, -h / 2);
        r.pushAlpha(Animation.clamp01(shown));
        r.shadow(0, 0, w, h, 8, 10, 0x50000000);
        r.rect(0, 0, w, h, 8, 0xD8090A0C);
        r.outline(0, 0, w, h, 8, 1, Color.withAlpha(accent, 0.35f));
        r.rect(pad, h - 3, (w - pad * 2) * left, 1.2f, 0.6f, Color.withAlpha(accent, 0.8f));

        Identifier tex = icon(plate.stack);
        float iy = (h - icon) / 2 - 0.5f;
        if (tex != null) r.texture(tex, pad, iy, icon, icon, 0, 0, 1, 1, 0, Color.WHITE, false);
        else r.circle(pad + icon / 2, h / 2, 4, accent);

        float tx = pad + icon + 6;
        float ty = Theme.textY(Theme.MEDIUM, text, h / 2 - 0.5f);
        r.text(Theme.MEDIUM, prefix, tx, ty, text, 0xA6FFFFFF);
        r.text(Theme.BOLD, label, tx + Theme.MEDIUM.width(prefix, text), ty, text, Color.lerp(0xFFFFFFFF, accent, 0.35f));
        r.popAlpha();
        r.pop();
    }

    private static @Nullable Identifier icon(ItemStack stack) {
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return ICONS.computeIfAbsent(id, k -> {
            Identifier texture = Identifier.fromNamespaceAndPath(k.getNamespace(), "textures/item/" + k.getPath() + ".png");
            return Minecraft.getInstance().getResourceManager().getResource(texture).isPresent() ? Optional.of(texture) : Optional.empty();
        }).orElse(null);
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        plates.clear();
    }

    @Override
    protected void onDisable() {
        plates.clear();
    }
}
