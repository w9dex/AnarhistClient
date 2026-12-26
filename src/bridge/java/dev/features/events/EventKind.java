package dev.features.events;

import java.util.Locale;

/** Server events announced on Russian anarchy servers, matched by lowercase words in chat and bossbars. */
public enum EventKind {
    VOLCANO("Volcano", 0xFFEF4444, "вулкан"),
    GEYSER("Geyser", 0xFF38BDF8, "гейзер"),
    METEOR("Meteor shower", 0xFFF97316, "метеоритный дождь", "метеорит"),
    KILLER_BEACON("Killer beacon", 0xFFF43F5E, "маяк убийца", "маяк-убийца"),
    MYSTERY_BEACON("Mystery beacon", 0xFF8B5CF6, "загадочный маяк"),
    AIRDROP("Airdrop", 0xFF22C55E, "аир-дроп", "аирдроп", "airdrop"),
    ALTAR("Undead altar", 0xFF84CC16, "алтарь нежити"),
    HELL("Hell massacre", 0xFFB91C1C, "адская резня"),
    DEATH_CHEST("Death chest", 0xFF94A3B8, "сундук смерти"),
    MYSTIC_CHEST("Mystic chest", 0xFFD946EF, "мистический сундук");

    public final String title;
    public final int color;
    private final String[] words;

    EventKind(String title, int color, String... words) {
        this.title = title;
        this.color = color;
        this.words = words;
    }

    public static EventKind find(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        for (EventKind kind : values()) for (String word : kind.words) if (lower.contains(word)) return kind;
        return null;
    }
}
