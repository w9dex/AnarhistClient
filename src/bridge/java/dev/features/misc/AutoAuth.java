package dev.features.misc;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.TextSetting;
import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import java.util.Locale;

public class AutoAuth extends Module {
    private static final long COMMAND_THROTTLE_MILLIS = 4000L;

    private final TextSetting registerPassword = add(new TextSetting("Register password", "Password sent with /reg", "Hellorr67", 64, "Password"));
    private final TextSetting loginPassword = add(new TextSetting("Login password", "Password sent with /login", "Hellorr67", 64, "Password"));

    private long lastRegisterMillis;
    private long lastLoginMillis;
    private volatile boolean pendingRegister;
    private volatile boolean pendingLogin;

    public AutoAuth() {
        super("AutoAuth", "Registers and logs in on servers automatically", Category.MISC);
    }

    @Override
    protected void onEnable() {
        if (registerPassword.get().isBlank() || loginPassword.get().isBlank()) {
            ChatUtil.warn("[AutoAuth] укажите пароль в настройках модуля — он общий для всех аккаунтов");
        }
    }

    @Override
    protected void onDisable() {
        lastRegisterMillis = 0;
        lastLoginMillis = 0;
        pendingRegister = false;
        pendingLogin = false;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSystemChatPacket packet)) return;
        String message = packet.content().getString();
        if (message.contains("Ⓖ") || message.contains("Ⓛ")) return;
        String normalized = message.toLowerCase(Locale.ROOT).trim();
        if (isRegisterPrompt(normalized)) pendingRegister = true;
        if (isLoginPrompt(normalized)) pendingLogin = true;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (pendingRegister) {
            pendingRegister = false;
            sendAuthCommand(true);
        }
        if (pendingLogin) {
            pendingLogin = false;
            sendAuthCommand(false);
        }
    }

    private void sendAuthCommand(boolean registration) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        long now = System.currentTimeMillis();
        if (now - (registration ? lastRegisterMillis : lastLoginMillis) < COMMAND_THROTTLE_MILLIS) return;
        if (registration) lastRegisterMillis = now;
        else lastLoginMillis = now;
        String password = (registration ? registerPassword : loginPassword).get();
        if (password == null || password.isBlank()) {
            ChatUtil.error("[AutoAuth] пароль в настройках пуст — вводить нечем");
            return;
        }
        mc.getConnection().sendCommand(registration ? "reg " + password + " " + password : "login " + password);
    }

    private static boolean isRegisterPrompt(String message) {
        return message.contains("/register") || message.contains("зарегистрируйтесь") || message.contains("/reg");
    }

    private static boolean isLoginPrompt(String message) {
        for (String token : message.split(" ")) {
            if (token.equals("/login") || token.equals("/l")) return true;
        }
        return false;
    }
}
