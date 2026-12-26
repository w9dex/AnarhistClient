package dev.core.command.commands;

import dev.core.command.Command;
import dev.game.net.proxy.ProxyEntry;
import dev.game.net.proxy.Proxies;

import java.util.List;
import java.util.Locale;

public class ProxyCommand extends Command {
    public ProxyCommand() {
        super("proxy", ".proxy <on|off|list|use <name>>", "The proxy for server connections", "px");
    }

    @Override
    public void run(String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            mc.execute(() -> mc.gui.setScreen(new dev.ui.clickgui.ProxyScreen(mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen ? null : mc.gui.screen())));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "on" -> {
                ProxyEntry sel = Proxies.selected();
                if (sel == null) {
                    error("No proxy selected, .proxy use <name>");
                    return;
                }
                Proxies.setEnabled(true);
                info("Proxy on: " + sel.label() + " (next join)");
            }
            case "off" -> {
                Proxies.setEnabled(false);
                info("Proxy off (next join)");
            }
            case "list" -> {
                List<ProxyEntry> all = Proxies.all();
                if (all.isEmpty()) {
                    info("No saved proxies");
                    return;
                }
                ProxyEntry sel = Proxies.selected();
                for (ProxyEntry p : all) {
                    boolean isSel = sel != null && sel.name.equalsIgnoreCase(p.name);
                    line((isSel ? "* " : "  ") + p.label(), p.type + " " + p.host + ":" + p.port);
                }
            }
            case "use", "select" -> {
                if (args.length < 2) {
                    usage(".proxy use <name>");
                    return;
                }
                String name = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                ProxyEntry p = Proxies.byName(name);
                if (p == null) {
                    error("No proxy named " + name);
                    return;
                }
                Proxies.select(p);
                Proxies.setEnabled(true);
                info("Proxy on: " + p.label() + " (next join)");
            }
            default -> {
                ProxyEntry a = Proxies.active();
                info(a == null ? "Proxy off" : "Proxy on: " + a.label() + " " + a.type + " " + a.host + ":" + a.port);
            }
        }
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "on", "connect through the proxy", "off", "connect directly", "list", "saved proxies", "use", "pick a proxy by name");
        return out;
    }
}
