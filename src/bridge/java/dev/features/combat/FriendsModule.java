package dev.features.combat;

import dev.features.combat.aura.AttackAura;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.MouseButtonEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.event.bus.EventHandler;
import dev.game.entity.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

public class FriendsModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Friend Key", "Add or remove the player you look at", KeybindSetting.NONE));
    private final BooleanSetting middleClick = add(new BooleanSetting("Middle Click", "The mouse wheel adds or removes too", false));
    private final BooleanSetting visuals = add(new BooleanSetting("Friend Visuals",
        "Friends wear what you wear: cosmetics, cape, china hat, wings, kitsune tails", true));
    private final BooleanSetting models = add(new BooleanSetting("Friend Models",
        "Friends are shown as one of your downloaded characters, each always the same one", true));

    private static volatile FriendsModule instance;

    public FriendsModule() {
        super("Friends", "Friends are never attacked", Category.MISC);
        instance = this;
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    public static boolean protects(net.minecraft.world.entity.Entity entity) {
        FriendsModule module = instance;
        return module != null && module.isEnabled() && entity instanceof Player player && Friends.isFriend(player.getGameProfile().name());
    }

    public static boolean isFriend(net.minecraft.world.entity.Entity entity) {
        return entity instanceof Player player && entity != Minecraft.getInstance().player && Friends.isFriend(player.getGameProfile().name());
    }

    public static @org.jspecify.annotations.Nullable Player friend(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || entityId == mc.player.getId()) return null;
        net.minecraft.world.entity.Entity entity = mc.level.getEntity(entityId);
        return isFriend(entity) ? (Player) entity : null;
    }

    private static boolean on(BooleanSetting setting) {
        FriendsModule module = instance;
        return module != null && module.isEnabled() && setting.isEnabled();
    }

    public static boolean visualsFor(net.minecraft.world.entity.Entity entity) {
        FriendsModule module = instance;
        return module != null && on(module.visuals) && isFriend(entity);
    }

    public static boolean visualsFor(int entityId) {
        FriendsModule module = instance;
        return module != null && on(module.visuals) && friend(entityId) != null;
    }

    public static @org.jspecify.annotations.Nullable String modelFor(int entityId) {
        FriendsModule module = instance;
        if (module == null || !on(module.models)) return null;
        Player friend = friend(entityId);
        return friend == null ? null : friend.getGameProfile().name();
    }

    public static java.util.List<Player> visualFriends() {
        FriendsModule module = instance;
        Minecraft mc = Minecraft.getInstance();
        if (module == null || !on(module.visuals) || mc.level == null) return java.util.List.of();
        java.util.List<Player> out = new java.util.ArrayList<>();
        for (Player player : mc.level.players()) if (isFriend(player)) out.add(player);
        return out;
    }

    private void toggleLooked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || !(mc.crosshairPickEntity instanceof Player player) || mc.player == null) return;
        String name = player.getGameProfile().name();
        boolean added = Friends.isFriend(name) ? !Friends.remove(name) : Friends.add(name);
        if (added) dev.game.ChatUtil.success("Added " + name + " to friends");
        else dev.game.ChatUtil.info("Removed " + name + " from friends");
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Press && key.matches(event.key)) toggleLooked();
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (middleClick.isEnabled() && event.button == 2 && event.action == KeyAction.Press) toggleLooked();
    }
}
