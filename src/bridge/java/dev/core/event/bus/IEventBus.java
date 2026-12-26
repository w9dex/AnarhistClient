package dev.core.event.bus;

import dev.core.event.bus.listeners.IListener;

import java.lang.invoke.MethodHandles;

public interface IEventBus {
    void registerLookup(String packagePrefix, MethodHandles.Lookup lookup);

    boolean isListening(Class<?> eventClass);

    boolean isSubscribed(Object object);

    boolean isSubscribed(Class<?> klass);

    boolean isSubscribed(IListener listener);

    <T> T post(T event);

    <T extends ICancellable> T post(T event);

    void subscribe(Object object);

    void subscribe(Class<?> klass);

    void subscribe(IListener listener);

    void unsubscribe(Object object);

    void resubscribe(Object object);

    void unsubscribe(Class<?> klass);

    void unsubscribe(IListener listener);
}
