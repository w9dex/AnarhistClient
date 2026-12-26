package dev.core.command.commands;

import dev.boot.Ruhtles;
import dev.core.command.Command;
import dev.core.config.ConfigManager;
import dev.game.GameFolders;

import java.util.Locale;

public class ConfigCommand extends Command {
    public ConfigCommand() {
        super("config", ".config save [name] | load <name> | reset | share | import [name] | upload | download <code> [name] | dir | folder | bind [name]", "Configs: save, load, share as a code, open the configs folder, bind one to this server", "configs", "cfg");
    }

    @Override
    public void run(String[] args) {
        ConfigManager configs = Ruhtles.CONFIGS;
        String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        String server = ConfigManager.currentServer();
        switch (action) {
            case "save" -> {
                String name = args.length >= 2 ? ConfigManager.sanitize(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length))) : configs.current();
                if (name.isEmpty()) {
                    usage(".config save [name]");
                    return;
                }
                if (configs.save(name)) info("Saved " + name);
                else error("Could not save " + name);
            }
            case "dir", "folder" -> {
                if (!GameFolders.open(configs.directory())) error("Could not open " + configs.directory());
            }
            case "reset" -> {
                if (args.length != 1) usage(".cfg reset");
                else if (configs.reset()) info("Сброшен конфиг " + configs.current() + ". Все модули выключены.");
                else error("Не удалось сохранить конфиг " + configs.current());
            }
            case "load" -> {
                if (args.length < 2) {
                    usage(".config load <name>");
                    return;
                }
                configs.saveIfDirty();
                if (configs.load(args[1])) info("Loaded " + ConfigManager.sanitize(args[1]));
                else error("No config " + args[1]);
            }
            case "share" -> {
                String code = configs.share();
                net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(code);
                info("The code of " + configs.current() + " is in the clipboard, " + code.length() + " characters. Binds and text fields are not in it");
            }
            case "upload", "cloud" -> {
                String code = configs.share();
                String name = configs.current();
                Thread thread = new Thread(() -> {
                    try {
                        String shortCode = dev.core.cloud.CloudApi.uploadConfig(code);
                        net.minecraft.client.Minecraft.getInstance().execute(() -> {
                            net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(shortCode);
                            info("Uploaded " + name + ", code " + shortCode + " (in the clipboard). Others load it with " + dev.core.command.CommandManager.PREFIX + "config download " + shortCode);
                        });
                    } catch (Exception e) {
                        net.minecraft.client.Minecraft.getInstance().execute(() -> error("Could not upload the config: " + e.getMessage()));
                    }
                }, "Ruhtles config upload");
                thread.setDaemon(true);
                thread.start();
            }
            case "download" -> {
                if (args.length < 2) {
                    usage(".config download <code> [name]");
                    return;
                }
                String shortCode = args[1];
                String name = args.length >= 3 ? String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)) : null;
                Thread thread = new Thread(() -> {
                    try {
                        String code = dev.core.cloud.CloudApi.downloadConfig(shortCode);
                        net.minecraft.client.Minecraft.getInstance().execute(() -> {
                            String saved = configs.importShared(code, name);
                            if (saved == null) error("The code " + shortCode + " has no valid config");
                            else info("Downloaded as " + saved + ", your binds and text fields are kept");
                        });
                    } catch (dev.core.cloud.CloudApi.CloudException e) {
                        net.minecraft.client.Minecraft.getInstance().execute(() -> error(e.status == 404 ? "No config with the code " + shortCode : "Could not download: " + e.getMessage()));
                    } catch (Exception e) {
                        net.minecraft.client.Minecraft.getInstance().execute(() -> error("Could not download: " + e.getMessage()));
                    }
                }, "Ruhtles config download");
                thread.setDaemon(true);
                thread.start();
            }
            case "import" -> {
                String code = net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard();
                String name = args.length >= 2 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : null;
                String saved = configs.importShared(code, name);
                if (saved == null) error("The clipboard has no config code, copy one and try again");
                else info("Imported as " + saved + ", your binds and text fields are kept");
            }
            case "bind" -> {
                if (server == null) {
                    error("Join a server first, the config is bound to its address");
                    return;
                }
                String name = args.length >= 2 ? ConfigManager.sanitize(args[1]) : configs.current();
                if (!configs.exists(name)) {
                    error("No config " + name);
                    return;
                }
                configs.bindServer(server, name);
                info(name + " now loads every time you join " + server);
            }
            case "unbind" -> {
                if (args.length >= 2) server = args[1].toLowerCase(Locale.ROOT);
                if (server == null || configs.boundConfig(server) == null) {
                    error(server == null ? "Usage: .config unbind <address>, or join the server" : "No config is bound to " + server);
                    return;
                }
                configs.bindServer(server, null);
                info("Unbound " + server);
            }
            case "servers" -> {
                if (configs.servers().isEmpty()) info("No server has a config, .config bind on a server");
                else configs.servers().forEach((address, name) -> info(address + " -> " + name));
            }
            default -> {
                info("Configs: " + String.join(", ", configs.list()) + " (active " + configs.current() + ")");
                if (server != null && configs.boundConfig(server) != null) info(server + " loads " + configs.boundConfig(server));
            }
        }
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "save", "save the current config", "list", "every config", "load", "load a config",
            "reset", "reset the active config and disable every module",
            "dir", "open the configs folder", "folder", "open the configs folder",
            "share", "copy it as a code", "import", "take a code from the clipboard",
            "bind", "load it on this server", "unbind", "stop that", "servers", "servers with a config");
        else if (index == 1 && is(first, "load", "bind", "save")) {
            for (String name : dev.boot.Ruhtles.CONFIGS.list()) out.add(new String[] { name, null });
        }
        return out;
    }
}
