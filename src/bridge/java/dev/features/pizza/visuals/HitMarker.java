package dev.features.pizza.visuals;

import dev.core.event.pizza.CombatEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.game.ClientSounds;

import java.util.List;

public class HitMarker extends Module {
    private final BooleanSetting marker = add(new BooleanSetting("Marker", "A cross around the crosshair on a hit", true));
    private final NumberSetting size = add(new NumberSetting("Size", "How long the lines of the cross are", 5, 2, 12, 0.5).visibleWhen(this.marker::isEnabled));
    private final NumberSetting gap = add(new NumberSetting("Gap", "How far from the middle the cross starts", 4, 0, 12, 0.5).visibleWhen(this.marker::isEnabled));
    private final dev.core.module.setting.ModeSetting style = add(new dev.core.module.setting.ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", dev.gfx.world.ColorFx.STYLES).visibleWhen(this.marker::isEnabled));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF).visibleWhen(() -> this.marker.isEnabled() && (style.is("Static") || style.is("Gradient"))));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFF8FB8).visibleWhen(() -> this.marker.isEnabled() && style.is("Gradient")));
    private final ColorSetting headColor = add(new ColorSetting("Head Color", "", 0xFFFF4A4A).visibleWhen(this.marker::isEnabled));
    public static final List<String> SOUNDS = List.of("Hit 1", "Hit 2", "Hit 3", "Hit 4", "Aimbooster", "Amongus", "Applepay", "Arenaswitch", "Bameware", "Bell", "Ben", "Bonk", "Brotato", "Bubble", "Click", "Codhit", "Combobreak", "Door", "Fatality", "Flush", "Hit9", "Kick", "Killcard", "Killdoof", "Mcbow", "Mcbutton", "Mcegg", "Mchit", "Mcold", "Mcxp", "Moneyclaim", "Mouth", "Msfrs", "Pop", "Pubgpan", "Quaver", "Rankdown", "Regulus", "Rusthead", "Satisfying", "Spiral", "Stony", "Tavern", "Ting", "Trident", "Waterdrop", "Zelda");

    private final ModeSetting sound = add(new ModeSetting("Sound", "A sound on a hit", "Hit 1", with("Off")));
    private final ModeSetting headSound = add(new ModeSetting("Head Sound", "Its own sound on a headshot", "Same", with("Off", "Same"))
        .visibleWhen(() -> !this.sound.is("Off")));
    private final ModeSetting killSound = add(new ModeSetting("Kill Sound", "A sound on a kill", "Killcard", with("Off", "Same")));
    private final NumberSetting volume = add(new NumberSetting("Volume", "", 0.7, 0.05, 1, 0.05));

    private static List<String> with(String... first) {
        List<String> all = new java.util.ArrayList<>(List.of(first));
        all.addAll(SOUNDS);
        return all;
    }

    private void play(String name) {
        if (name.equals("Off") || name.equals("Same")) return;
        ClientSounds.play(file(name), volume.getFloat());
    }

    public static String file(String name) {
        return name.startsWith("Hit ") ? "hit/hit_" + name.substring(4) : "lambda/" + name.toLowerCase(java.util.Locale.ROOT);
    }

    private long shownAt;
    private boolean head;
    private boolean kill;

    public HitMarker() {
        super("HitMarker", "CherryPizza: a cross and a sound on every hit", Category.RENDER);
        sound.onChange(v -> play(sound.get()));
        headSound.onChange(v -> play(headSound.get()));
        killSound.onChange(v -> play(killSound.get()));
    }

    @EventHandler
    private void onHit(CombatEvent.Hit event) {
        shownAt = System.currentTimeMillis();
        head = event.zone == CombatEvent.Zone.HEAD;
        kill = false;
        if (!sound.is("Off")) play(head && !headSound.is("Same") ? headSound.get() : sound.get());
    }

    @EventHandler
    private void onKill(CombatEvent.Kill event) {
        shownAt = System.currentTimeMillis();
        kill = true;
        head = event.headshot;
        play(killSound.is("Same") ? sound.get() : killSound.get());
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        if (!marker.isEnabled()) return;
        float age = (System.currentTimeMillis() - shownAt) / 1000f;
        float life = kill ? 0.8f : 0.45f;
        if (age > life) return;
        float alpha = 1 - (float) Math.pow(age / life, 2);
        Renderer2D r = event.renderer;
        float cx = r.width() / 2;
        float cy = r.height() / 2;
        float g = gap.getFloat();
        float l = size.getFloat();
        int c = Color.multiplyAlpha(head ? headColor.getColor() : dev.gfx.world.ColorFx.color(style, color, color2, 0, (System.currentTimeMillis() % 1000000L) / 1000f), alpha);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                r.line(cx + sx * g, cy + sy * g, cx + sx * (g + l), cy + sy * (g + l), 1, c);
            }
        }
    }
}
