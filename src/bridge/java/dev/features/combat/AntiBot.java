package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.MultiModeSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class AntiBot extends Module {
    private static final Pattern VALID_NAME = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private final MultiModeSetting checks = add(new MultiModeSetting("Checks", "What makes a player a bot",
        List.of("Tab List", "Name", "Invisible", "Spawned Close", "No Ping"), "Tab List", "Name", "Spawned Close"));

    private static volatile AntiBot instance;
    private final Map<Integer, Long> firstSeen = new HashMap<>();
    private final Map<Integer, Boolean> spawnedClose = new HashMap<>();
    private final Map<Integer, Boolean> moved = new HashMap<>();

    public AntiBot() {
        super("AntiBot", "NPCs and anticheat bots are not targets", Category.MISC);
        instance = this;
    }

    @Override
    protected void onDisable() {
        firstSeen.clear();
        spawnedClose.clear();
        moved.clear();
    }

    public static boolean isBot(Entity entity) {
        AntiBot module = instance;
        if (module == null || !module.isEnabled() || !(entity instanceof Player player)) return false;
        LocalPlayer self = Minecraft.getInstance().player;
        if (player == self) return false;
        Minecraft mc = Minecraft.getInstance();
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(player.getUUID());
        if (module.checks.isEnabled("Tab List") && info == null) return true;
        if (module.checks.isEnabled("Name") && !VALID_NAME.matcher(player.getGameProfile().name()).matches()) return true;
        if (module.checks.isEnabled("No Ping") && info != null && info.getLatency() <= 0) return true;
        if (module.checks.isEnabled("Invisible") && player.isInvisible() && !module.moved.getOrDefault(player.getId(), false)) return true;
        if (module.checks.isEnabled("Spawned Close") && module.spawnedClose.getOrDefault(player.getId(), false)) {
            Long seen = module.firstSeen.get(player.getId());
            if (seen != null && System.currentTimeMillis() - seen < 4000) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Map<Integer, Boolean> alive = new HashMap<>();
        for (Player player : mc.level.players()) {
            int id = player.getId();
            alive.put(id, true);
            if (!firstSeen.containsKey(id)) {
                firstSeen.put(id, System.currentTimeMillis());
                spawnedClose.put(id, player != mc.player && player.distanceTo(mc.player) < 4);
            }
            if (player.xo != player.getX() || player.zo != player.getZ()) moved.put(id, true);
        }
        firstSeen.keySet().removeIf(id -> !alive.containsKey(id));
        spawnedClose.keySet().removeIf(id -> !alive.containsKey(id));
        moved.keySet().removeIf(id -> !alive.containsKey(id));
    }
}
