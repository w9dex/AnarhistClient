package dev.features.player.itemcrafter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Stand-in for Britva's ClientTraceLog: trace lines go to the game log at debug level. */
public final class TraceLog {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/ItemCrafter");

    private TraceLog() {
    }

    public static void log(String tag, String message) {
        LOGGER.debug("[{}] {}", tag, message);
    }
}
