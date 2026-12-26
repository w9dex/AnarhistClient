package dev.features.warden;

import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Theme;

final class WardenHud {
    static void draw(RenderHudEvent event, WardenRun run) {
        var r = event.renderer;
        r.rect(8, 75, 158, 45, 5, 0xD91B1C24);
        r.text(Theme.BOLD, "AutoWarden", 14, 79, 9, 0xFFFFFFFF);
        r.text(Theme.BOLD, run.status, 14, 91, 8, 0xFFBDE6DC);
        String location = run.target == null ? "" : "  |  " + run.target.toShortString();
        r.text(Theme.BOLD, "Сундуки: " + run.visited + "  Предметы: " + run.transfer.moved + location, 14, 105, 7, 0xFFDBDDE8);
    }
}
