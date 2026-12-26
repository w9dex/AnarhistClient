package dev.core.command.commands;

import dev.core.command.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class GpsCommand extends Command {
    public GpsCommand() {
        super("gps", ".gps <x> [y] <z> [name]", "Set the GPS mark, off clears it", "goto", "waypoint");
    }

    @Override
    public void run(String[] args) {
        dev.features.map.Gps gps = dev.features.map.Gps.get();
        Minecraft mc = Minecraft.getInstance();
        if (args.length == 0) {
            Vec3 at = gps.target();
            if (at == null) info("No GPS mark. .gps <x> [y] <z> [name], .gps <player>, .gps off");
            else info("GPS: " + (gps.label().isEmpty() ? "" : gps.label() + " ") + (int) Math.floor(at.x) + " " + (int) Math.floor(at.y) + " " + (int) Math.floor(at.z)
                + (mc.player == null ? "" : ", " + Math.round(at.distanceTo(mc.player.position())) + "m away"));
            return;
        }
        String first = args[0].toLowerCase(Locale.ROOT);
        if (first.equals("off") || first.equals("clear") || first.equals("stop") || first.equals("remove")) {
            gps.clear();
            info("GPS mark cleared");
            return;
        }
        List<Double> numbers = new ArrayList<>();
        int index = 0;
        double[] own = mc.player == null ? new double[3] : new double[] { mc.player.getX(), mc.player.getY(), mc.player.getZ() };
        while (index < args.length && numbers.size() < 3) {
            Double value = coordinate(args[index], 0);
            if (value == null) break;
            numbers.add(value);
            index++;
        }
        String name = String.join(" ", Arrays.copyOfRange(args, index, args.length));
        if (numbers.isEmpty()) {
            if (mc.level != null) {
                for (net.minecraft.world.entity.player.Player player : mc.level.players()) {
                    if (player != mc.player && player.getGameProfile().name().equalsIgnoreCase(args[0])) {
                        gps.follow(player);
                        info("GPS follows " + player.getGameProfile().name());
                        return;
                    }
                }
            }
            usage(".gps <x> [y] <z> [name], .gps <player>, .gps off");
            return;
        }
        if (numbers.size() == 1) {
            usage(".gps <x> [y] <z> [name]");
            return;
        }
        boolean three = numbers.size() == 3;
        int[] axes = three ? new int[] { 0, 1, 2 } : new int[] { 0, 2 };
        double[] values = new double[3];
        for (int i = 0; i < numbers.size(); i++) {
            Double value = coordinate(args[i], own[axes[i]]);
            values[axes[i]] = value == null ? 0 : value;
        }
        double x = args[0].contains(".") || args[0].startsWith("~") ? values[0] : values[0] + 0.5;
        String zText = args[three ? 2 : 1];
        double z = zText.contains(".") || zText.startsWith("~") ? values[2] : values[2] + 0.5;
        gps.set(x, three ? values[1] : null, z, name);
        info("GPS set to " + (int) Math.floor(x) + (three ? " " + (int) Math.floor(values[1]) : "") + " " + (int) Math.floor(z)
            + (name.isEmpty() ? "" : " (" + name + ")"));
    }

    private static @Nullable Double coordinate(String text, double own) {
        try {
            if (text.startsWith("~")) return own + (text.length() == 1 ? 0 : Double.parseDouble(text.substring(1)));
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) {
            add(out, "off", "clear the mark", "~", "where you are");
            players(out);
        }
        return out;
    }
}
