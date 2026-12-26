package dev.features.visuals.esp;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ScoreboardHealth extends Module {

    private final ModeSetting source = add(new ModeSetting("Source",
            "Where the health is read. Auto: the score under the name first, then a health hologram over the head, then digits next to a heart or HP in the name. Scoreboard: only the score. Hologram: only a floating health text (armor stand or text display) at the head. Name: only the name",
            "Auto", List.of("Auto", "Scoreboard", "Hologram", "Name")));
    private final NumberSetting maxHealth = add(new NumberSetting("Max Health",
            "The full health assumed for the bar; a bigger value seen on a player becomes his full health", 20, 1, 100, 1));

    private static final Pattern NUMBER_HEART = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:❤|♥|❣|\\u2764\\uFE0F?|hp|хп)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEART_NUMBER = Pattern.compile("(?:❤|♥|❣|\\u2764\\uFE0F?|hp|хп)\\s*:?\\s*(\\d+(?:[.,]\\d+)?)", Pattern.CASE_INSENSITIVE);

    private static final Pattern FRACTION = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*/\\s*(\\d+(?:[.,]\\d+)?)");

    private final Map<UUID, float[]> holograms = new HashMap<>();
    private int hologramTick = Integer.MIN_VALUE;
    private Object hologramLevel;

    private final Map<UUID, Float> seenMax = new HashMap<>();

    public ScoreboardHealth() {
        super("ScoreboardHealth", "Reads the real health of players from the score under the name or the name itself, for servers that hide it", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        seenMax.clear();
        holograms.clear();
        hologramTick = Integer.MIN_VALUE;
    }

    private static ScoreboardHealth instance() {
        try {
            return Ruhtles.MODULES.get(ScoreboardHealth.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static boolean active() {
        ScoreboardHealth module = instance();
        return module != null && module.isEnabled();
    }

    public static float health(LivingEntity entity) {
        Float resolved = resolved(entity);
        return resolved != null ? resolved : entity.getHealth();
    }

    public static float maxHealth(LivingEntity entity) {
        ScoreboardHealth module = instance();
        Float resolved = resolved(entity);
        if (module == null || resolved == null) return entity.getMaxHealth();
        float max = Math.max(module.maxHealth.getFloat(), resolved);
        if (module.source.is("Auto") || module.source.is("Hologram")) {
            float[] holo = module.hologram(entity);
            Minecraft mc = Minecraft.getInstance();
            boolean scored = module.source.is("Auto") && mc.level != null && fromScore(mc.level.getScoreboard(), (Player) entity) != null;
            if (holo != null && holo[1] > 0 && !scored) max = Math.max(holo[1], resolved);
        }
        Float seen = module.seenMax.get(entity.getUUID());
        if (seen != null) max = Math.max(max, seen);
        module.seenMax.put(entity.getUUID(), max);
        return max;
    }

    public static float absorption(LivingEntity entity) {
        return resolved(entity) != null ? 0 : entity.getAbsorptionAmount();
    }

    public static float total(LivingEntity entity) {
        return health(entity) + absorption(entity);
    }

    private static Float resolved(LivingEntity entity) {
        ScoreboardHealth module = instance();
        if (module == null || !module.isEnabled() || !(entity instanceof Player player)) return null;
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player || mc.level == null) return null;
        String mode = module.source.get();
        if (mode.equals("Auto") || mode.equals("Scoreboard")) {
            Float score = fromScore(mc.level.getScoreboard(), player);
            if (score != null) return score;
        }
        if (mode.equals("Auto") || mode.equals("Hologram")) {
            float[] holo = module.hologram(player);
            if (holo != null) return holo[0];
        }
        if (mode.equals("Auto") || mode.equals("Name")) return fromName(mc, player);
        return null;
    }

    private float[] hologram(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        if (hologramTick != mc.player.tickCount || hologramLevel != mc.level) {
            hologramTick = mc.player.tickCount;
            hologramLevel = mc.level;
            rebuildHolograms(mc);
        }
        return holograms.get(entity.getUUID());
    }

    private void rebuildHolograms(Minecraft mc) {
        holograms.clear();
        List<Player> players = new java.util.ArrayList<>();
        for (Player p : mc.level.players()) if (p != mc.player) players.add(p);
        if (players.isEmpty()) return;
        Map<UUID, Double> best = new HashMap<>();
        for (net.minecraft.world.entity.Entity entity : mc.level.entitiesForRendering()) {
            Component text = null;
            if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand stand && stand.hasCustomName()) text = stand.getCustomName();
            else if (entity instanceof net.minecraft.world.entity.Display.TextDisplay display && display.textRenderState() != null) text = display.textRenderState().text();
            if (text == null) continue;
            float[] value = parseHologram(text);
            if (value == null) continue;
            Player owner = null;
            double ownerScore = Double.MAX_VALUE;
            for (net.minecraft.world.entity.Entity v = entity.getVehicle(); v != null; v = v.getVehicle()) {
                if (v instanceof Player p && p != mc.player) {
                    owner = p;
                    ownerScore = -1;
                    break;
                }
            }
            if (owner == null) {
                for (Player p : players) {
                    double head = p.getY() + p.getBbHeight();
                    double dy = entity.getY() - head;
                    double flat = Math.hypot(entity.getX() - p.getX(), entity.getZ() - p.getZ());
                    if (flat > 1.5 || dy < -0.6 || dy > 1.2) continue;
                    double score = flat + Math.abs(dy - 0.3);
                    if (score < ownerScore) {
                        ownerScore = score;
                        owner = p;
                    }
                }
            }
            if (owner == null) continue;
            Double had = best.get(owner.getUUID());
            if (had != null && had <= ownerScore) continue;
            best.put(owner.getUUID(), ownerScore);
            holograms.put(owner.getUUID(), value);
        }
    }

    private static float[] parseHologram(Component component) {
        String text = component.getString().toLowerCase(Locale.ROOT);
        if (text.isEmpty() || text.length() > 64) return null;
        boolean marked = text.contains("❤") || text.contains("♥") || text.contains("❣") || text.contains("hp") || text.contains("хп");
        if (!marked) return null;
        Matcher fraction = FRACTION.matcher(text);
        if (fraction.find()) {
            try {
                float hp = Float.parseFloat(fraction.group(1).replace(',', '.'));
                float max = Float.parseFloat(fraction.group(2).replace(',', '.'));
                if (hp >= 0 && max > 0 && max < 10000) return new float[] { hp, max };
            } catch (NumberFormatException ignored) {
            }
        }
        Float value = match(NUMBER_HEART.matcher(text));
        if (value == null) value = match(HEART_NUMBER.matcher(text));
        return value == null ? null : new float[] { value, 0 };
    }

    private static Float fromScore(Scoreboard scoreboard, Player player) {
        Objective objective = scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME);
        if (objective == null) return null;
        ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(player, objective);
        if (score == null || score.value() <= 0) return null;
        return (float) score.value();
    }

    private static Float fromName(Minecraft mc, Player player) {
        PlayerTeam team = player.getTeam();
        Float found = null;
        if (team != null) {
            found = parse(team.getPlayerSuffix());
            if (found == null) found = parse(team.getPlayerPrefix());
        }
        if (found == null) found = parse(player.getDisplayName());
        if (found == null && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
            if (info != null) found = parse(info.getTabListDisplayName());
        }
        return found;
    }

    private static Float parse(Component component) {
        if (component == null) return null;
        String text = component.getString().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) return null;
        Float value = match(NUMBER_HEART.matcher(text));
        return value != null ? value : match(HEART_NUMBER.matcher(text));
    }

    private static Float match(Matcher matcher) {
        while (matcher.find()) {
            try {
                float value = Float.parseFloat(matcher.group(1).replace(',', '.'));
                if (value > 0 && value < 10000) return value;
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }
}
