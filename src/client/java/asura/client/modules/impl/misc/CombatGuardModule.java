package asura.client.modules.impl.misc;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import net.minecraft.client.Minecraft;
import asura.client.mixin.BossBarAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class CombatGuardModule extends Module {
	private static final long COMBAT = 30_000;
	private static final Set<String> COMMANDS = Set.of("hub", "lobby");

	private long lastHit;
	private Object world;
	private String pending;
	private boolean allowed;

	public CombatGuardModule() {
		super("CombatGuard", "Asks before /hub or disconnect during PvP", Category.MISC);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() && entity instanceof Player) lastHit = System.currentTimeMillis();
			return InteractionResult.PASS;
		});
		ClientTickEvents.END_CLIENT_TICK.register(this::watch);
		ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
			String name = command.split(" ", 2)[0].toLowerCase(Locale.ROOT);
			if (allowed || !COMMANDS.contains(name) || !inCombat()) return true;
			pending = command;
			return false;
		});
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof PauseScreen) guardDisconnect(client, Screens.getWidgets(screen));
		});
	}

	private void watch(Minecraft mc) {
		if (mc.level != world) {
			world = mc.level;
			lastHit = 0;
			pending = null;
		}
		if (mc.player == null) return;
		if (!mc.player.isAlive()) lastHit = 0;
		var source = mc.player.getLastDamageSource();
		if (mc.player.hurtTime > 0 && source != null && source.getEntity() instanceof Player attacker && attacker != mc.player) {
			lastHit = System.currentTimeMillis();
		}
		if (pending != null) {
			String command = pending;
			pending = null;
			ask(mc, () -> {
				mc.gui.setScreen(null);
				allowed = true;
				try {
					mc.player.connection.sendCommand(command);
				} finally {
					allowed = false;
				}
			}, () -> mc.gui.setScreen(null));
		}
	}

	private boolean inCombat() {
		if (!enabled || mc.player == null) return false;
		if (System.currentTimeMillis() - lastHit < COMBAT) return true;
		return ((BossBarAccessor) mc.gui.hud.getBossOverlay()).asura$events().values().stream().anyMatch(bar -> {
			String name = bar.getName().getString().toLowerCase(Locale.ROOT);
			return name.contains("pvp") || name.contains("пвп");
		});
	}

	private static void ask(Minecraft mc, Runnable yes, Runnable no) {
		mc.gui.setScreen(new ConfirmScreen(ok -> (ok ? yes : no).run(),
				Component.literal("Вы точно хотите выйти?"), Component.literal("Сейчас идёт PvP!")));
	}

	private void guardDisconnect(Minecraft mc, List<AbstractWidget> widgets) {
		for (int i = 0; i < widgets.size(); i++) {
			if (!(widgets.get(i) instanceof Button original)
					|| !(original.getMessage().getContents() instanceof TranslatableContents text)
					|| !text.getKey().equals("menu.disconnect")) continue;
			Button replacement = Button.builder(original.getMessage(), b -> {
				var menu = mc.gui.screen();
				if (inCombat()) ask(mc, () -> original.onPress(null), () -> mc.gui.setScreen(menu));
				else original.onPress(null);
			}).bounds(original.getX(), original.getY(), original.getWidth(), original.getHeight()).build();
			original.visible = false;
			widgets.add(replacement);
			return;
		}
	}
}
