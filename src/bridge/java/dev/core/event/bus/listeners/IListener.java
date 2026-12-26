package dev.core.event.bus.listeners;

public interface IListener {
    void call(Object event);

    Class<?> getTarget();

    int getPriority();

    /** The object whose method this listener calls, or null for a static handler. */
    default Object owner() {
        return null;
    }
}
