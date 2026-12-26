package dev.features.events;

import dev.core.command.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class MarkCommand extends Command {
    private static final int[] PALETTE = { 0xFF60A5FA, 0xFFF472B6, 0xFF34D399, 0xFFFBBF24, 0xFFA78BFA, 0xFFF87171 };

    public MarkCommand() {
        super("mark", ".mark add <name> [x y z] | remove <name> | list | clear [all]", "Manage world markers", "marker", "marks", "way", "waypoint", "waypoints");
    }

    @Override
    public void run(String[] args) {
        Minecraft mc = Minecraft.getInstance();
        String sub = arg(args, 0).toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add", "set" -> {
                if (args.length < 2) {
                    usage(".mark add <name> [x y z]");
                    return;
                }
                int end = args.length;
                Vec3 at;
                double[] own = mc.player == null ? new double[3] : new double[] { mc.player.getX(), mc.player.getY(), mc.player.getZ() };
                double[] parsed = args.length >= 5 ? parse(Arrays.copyOfRange(args, args.length - 3, args.length), own) : null;
                if (parsed != null) {
                    end = args.length - 3;
                    at = new Vec3(parsed[0], parsed[1], parsed[2]);
                } else if (mc.player != null) {
                    at = mc.player.position();
                } else {
                    error("Not in a world");
                    return;
                }
                String name = String.join(" ", Arrays.copyOfRange(args, 1, end));
                if (name.isBlank()) {
                    usage(".mark add <name> [x y z]");
                    return;
                }
                Markers.put(name, at, PALETTE[Math.floorMod(name.hashCode(), PALETTE.length)]);
                info("Marker " + name + " at " + (int) Math.floor(at.x) + " " + (int) Math.floor(at.y) + " " + (int) Math.floor(at.z));
            }
            case "remove", "del", "delete", "rm" -> {
                String name = String.join(" ", Arrays.copyOfRange(args, Math.min(1, args.length), args.length));
                if (name.isBlank()) usage(".mark remove <name>");
                else if (Markers.remove(name)) info("Marker " + name + " removed");
                else error("No marker " + name);
            }
            case "clear" -> {
                boolean all = arg(args, 1).equalsIgnoreCase("all");
                Markers.clear(all);
                info(all ? "All markers cleared" : "Your markers cleared");
            }
            case "", "list" -> {
                List<Markers.Mark> marks = Markers.all();
                if (marks.isEmpty()) {
                    info("No markers. .mark add <name> [x y z]");
                    return;
                }
                for (Markers.Mark mark : marks) {
                    Vec3 p = mark.position();
                    String distance = mc.player == null ? "" : Math.round(p.distanceTo(mc.player.position())) + "m";
                    line(mark.name() + " " + (int) Math.floor(p.x) + " " + (int) Math.floor(p.y) + " " + (int) Math.floor(p.z), (mark.auto() ? "event, " : "") + distance);
                }
            }
            default -> usage(syntax);
        }
    }

    private static double[] parse(String[] parts, double[] own) {
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            String text = parts[i];
            try {
                if (text.startsWith("~")) out[i] = own[i] + (text.length() == 1 ? 0 : Double.parseDouble(text.substring(1)));
                else out[i] = Double.parseDouble(text) + (i != 1 && !text.contains(".") ? 0.5 : 0);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }

    @Override
    public List<String[]> suggestions(String[] words, int index) {
        List<String[]> out = new ArrayList<>();
        if (index == 0) {
            add(out, "add", "name [x y z]", "remove", "name", "list", null, "clear", "your marks, all for every mark");
        } else if (index == 1 && is(words[0].toLowerCase(Locale.ROOT), "remove", "del", "delete", "rm")) {
            for (Markers.Mark mark : Markers.all()) out.add(new String[] { mark.name(), mark.auto() ? "event" : null });
        } else if (index == 1 && words[0].equalsIgnoreCase("clear")) {
            add(out, "all", "event marks too");
        } else if (index >= 2 && is(words[0].toLowerCase(Locale.ROOT), "add", "set")) {
            add(out, "~", "where you are");
        }
        return out;
    }
}
