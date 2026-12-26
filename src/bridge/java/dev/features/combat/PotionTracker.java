package dev.features.combat;

import dev.core.event.bus.EventHandler;
import dev.core.event.entity.EntityRemovedEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.ChatUtil;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.Projector;
import dev.lib.Color;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The server never tells you other players' effects, so this watches for them: a potion drunk to the
 * end, a golden apple eaten, a splash potion breaking next to someone. It then shows what each player
 * is under and how long it has left, over their head.
 */
public class PotionTracker extends Module {
    private static final int DRINK_TICKS = 30;

    private final BooleanSetting overHead = add(new BooleanSetting("Over Head", "Effect icons with time left over each player", true));
    private final BooleanSetting chat = add(new BooleanSetting("Chat", "A chat line when someone drinks or eats something", false));
    private final BooleanSetting apples = add(new BooleanSetting("Golden Apples", "Count golden apples as effects too", true));
    private final BooleanSetting splash = add(new BooleanSetting("Splash", "Effects from splash potions that break near players", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How far players are tracked", 48, 8, 128, 4));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 2, 0.05));

    /** An effect we believe a player has, ending at a game tick. */
    public record Tracked(Holder<MobEffect> effect, int amplifier, long endsAt) {
    }

    private final Map<Integer, List<Tracked>> effects = new HashMap<>();
    private final Map<Integer, ItemStack> using = new HashMap<>();
    private final Map<Integer, Integer> useTicks = new HashMap<>();
    private long tick;

    public PotionTracker() {
        super("PotionTracker", "Shows which potions and golden apples other players used and how long they last", Category.COMBAT);
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        clear();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        clear();
    }

    private void clear() {
        effects.clear();
        using.clear();
        useTicks.clear();
    }

    /** What we believe a player is under right now, for other modules and the HUD. */
    public List<Tracked> of(Player player) {
        List<Tracked> list = effects.get(player.getId());
        if (list == null) return List.of();
        List<Tracked> live = new ArrayList<>();
        for (Tracked t : list) if (t.endsAt > tick) live.add(t);
        return live;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        tick++;
        double max = range.get() * range.get();
        for (Player player : mc.level.players()) {
            if (player == mc.player || player.distanceToSqr(mc.player) > max) continue;
            int id = player.getId();
            if (player.isUsingItem()) {
                using.put(id, player.getUseItem().copy());
                useTicks.merge(id, 1, Integer::sum);
                continue;
            }
            ItemStack used = using.remove(id);
            int ticks = useTicks.getOrDefault(id, 0);
            useTicks.remove(id);
            if (used == null || ticks < DRINK_TICKS) continue;
            consumed(player, used);
        }
        for (Iterator<Map.Entry<Integer, List<Tracked>>> it = effects.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, List<Tracked>> entry = it.next();
            entry.getValue().removeIf(t -> t.endsAt <= tick);
            if (entry.getValue().isEmpty() || mc.level.getEntity(entry.getKey()) == null) it.remove();
        }
    }

    private void consumed(Player player, ItemStack stack) {
        List<MobEffectInstance> gained = new ArrayList<>();
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (stack.is(Items.POTION) && contents != null) {
            for (MobEffectInstance effect : contents.getAllEffects()) gained.add(effect);
        } else if (apples.isEnabled() && stack.is(Items.GOLDEN_APPLE)) {
            gained.add(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
            gained.add(new MobEffectInstance(MobEffects.ABSORPTION, 2400, 0));
        } else if (apples.isEnabled() && stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
            gained.add(new MobEffectInstance(MobEffects.REGENERATION, 400, 1));
            gained.add(new MobEffectInstance(MobEffects.ABSORPTION, 2400, 3));
            gained.add(new MobEffectInstance(MobEffects.RESISTANCE, 6000, 0));
            gained.add(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 6000, 0));
        }
        if (gained.isEmpty()) return;
        apply(player, gained, 1);
        if (chat.isEnabled()) {
            String name = dev.features.misc.StreamerMode.filter(player.getGameProfile().name());
            ChatUtil.info(Lang.format("%s used %s", name, stack.getHoverName().getString()));
        }
    }

    private void apply(Player player, List<MobEffectInstance> gained, double intensity) {
        List<Tracked> list = effects.computeIfAbsent(player.getId(), k -> new ArrayList<>());
        for (MobEffectInstance effect : gained) {
            if (effect.getEffect().value().isInstantaneous()) continue;
            int duration = (int) (effect.getDuration() * intensity);
            if (duration < 20) continue;
            list.removeIf(t -> t.effect.equals(effect.getEffect()) && t.amplifier <= effect.getAmplifier());
            list.add(new Tracked(effect.getEffect(), effect.getAmplifier(), tick + duration));
        }
    }

    @EventHandler
    private void onRemoved(EntityRemovedEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!splash.isEnabled() || mc.level == null || !(event.entity instanceof ThrownSplashPotion potion)) return;
        PotionContents contents = potion.getItem().get(DataComponents.POTION_CONTENTS);
        if (contents == null) return;
        List<MobEffectInstance> gained = new ArrayList<>();
        for (MobEffectInstance effect : contents.getAllEffects()) gained.add(effect);
        if (gained.isEmpty()) return;
        Vec3 at = potion.position();
        for (Player player : mc.level.players()) {
            if (player == mc.player) continue;
            double distance = player.position().add(0, player.getBbHeight() / 2, 0).distanceTo(at);
            if (distance > 4) continue;
            // vanilla weakens a splash with distance from where it broke
            apply(player, gained, Math.max(0.25, 1 - distance / 4));
        }
    }

    private static final Map<Holder<MobEffect>, Identifier> ICONS = new HashMap<>();

    private static Identifier icon(Holder<MobEffect> effect) {
        return ICONS.computeIfAbsent(effect, e -> {
            Identifier id = e.unwrapKey().map(k -> k.identifier()).orElse(Identifier.withDefaultNamespace("strength"));
            return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/mob_effect/" + id.getPath() + ".png");
        });
    }

    private static String roman(int amplifier) {
        return switch (amplifier) {
            case 0 -> "";
            case 1 -> "II";
            case 2 -> "III";
            case 3 -> "IV";
            case 4 -> "V";
            default -> String.valueOf(amplifier + 1);
        };
    }

    @EventHandler
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!overHead.isEnabled() || mc.level == null || mc.gui.hud.isHidden() || effects.isEmpty()) return;
        Renderer2D r = event.renderer;
        float s = scale.getFloat();
        float iconSize = 11 * s;
        float text = 6.5f * s;
        for (Map.Entry<Integer, List<Tracked>> entry : effects.entrySet()) {
            if (!(mc.level.getEntity(entry.getKey()) instanceof Player player)) continue;
            List<Tracked> list = of(player);
            if (list.isEmpty()) continue;
            Vec3 head = player.getPosition(event.tickDelta).add(0, player.getBbHeight() + 0.75, 0);
            float[] at = Projector.toScreen(head);
            if (at == null) continue;
            float cell = iconSize + 16 * s;
            float x = at[0] - cell * list.size() / 2;
            float y = at[1] - iconSize - 4;
            for (Tracked t : list) {
                long left = Math.max(0, t.endsAt - tick);
                int seconds = (int) (left / 20);
                String time = seconds >= 60 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60) : seconds + "s";
                int color = t.effect.value().isBeneficial() ? 0xFFFFFFFF : 0xFFFF7A7A;
                r.rect(x, y - 1, cell - 2 * s, iconSize + 2, 3 * s, 0xB0101014);
                r.texture(icon(t.effect), x + 1, y, iconSize, iconSize, 0, Color.withAlpha(0xFFFFFFFF, 1f));
                String label = roman(t.amplifier);
                float tx = x + iconSize + 2;
                if (!label.isEmpty()) {
                    r.text(Theme.BOLD, label, tx, Theme.textY(Theme.BOLD, text, y + iconSize * 0.3f), text, Theme.accentNow() | 0xFF000000);
                }
                r.text(Theme.MEDIUM, time, tx, Theme.textY(Theme.MEDIUM, text, y + iconSize * (label.isEmpty() ? 0.5f : 0.78f)), text,
                    seconds <= 10 ? 0xFFFFC34D : color);
                x += cell;
            }
        }
    }
}
