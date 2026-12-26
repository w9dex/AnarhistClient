package dev.core.module;

public enum Category {
    COMBAT("Combat"),
    LEGITBOT("LegitBot"),
    RAGEBOT("RageBot"),
    MOVEMENT("Movement"),
    MISC("Misc"),
    PLAYER("Player"),
    RENDER("Render");

    public final String displayName;

    Category(String displayName) {
        this.displayName = displayName;
    }
}
