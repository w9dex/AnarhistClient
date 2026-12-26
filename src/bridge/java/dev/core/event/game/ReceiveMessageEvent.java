package dev.core.event.game;

import dev.core.event.Cancellable;
import net.minecraft.network.chat.Component;

public class ReceiveMessageEvent extends Cancellable {
    public Component message;

    public static ReceiveMessageEvent get(Component message) {
        ReceiveMessageEvent event = new ReceiveMessageEvent();
        event.message = message;
        return event;
    }
}
