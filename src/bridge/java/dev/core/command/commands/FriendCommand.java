package dev.core.command.commands;

import dev.core.command.Command;
import dev.game.entity.Friends;

import java.util.List;
import java.util.Locale;

public class FriendCommand extends Command {
    public FriendCommand() {
        super("friend", ".friend <add|remove|list|clear> <name>", "Friends are never attacked", "friends", "f");
    }

    @Override
    public void run(String[] args) {
        String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "add" -> {
                if (args.length < 2) usage(".friend add <name>");
                else if (Friends.add(args[1])) info("Added " + args[1] + " to friends");
                else info(args[1] + " is already a friend");
            }
            case "remove", "del", "delete" -> {
                if (args.length < 2) usage(".friend remove <name>");
                else if (Friends.remove(args[1])) info("Removed " + args[1] + " from friends");
                else error(args[1] + " is not a friend");
            }
            case "clear" -> {
                Friends.clear();
                info("Friend list cleared");
            }
            default -> {
                List<String> all = Friends.all();
                info(all.isEmpty() ? "No friends yet, .friend add <name>" : "Friends: " + String.join(", ", all));
            }
        }
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "add", "add a friend", "remove", "remove a friend", "list", "every friend", "clear", "remove everyone");
        else if (index == 1 && first.equals("add")) players(out);
        else if (index == 1 && is(first, "remove", "del", "delete")) {
            for (String name : dev.game.entity.Friends.all()) out.add(new String[] { name, null });
        }
        return out;
    }
}
