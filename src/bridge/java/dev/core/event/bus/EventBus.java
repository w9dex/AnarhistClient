package dev.core.event.bus;

import dev.core.event.bus.listeners.IListener;
import dev.core.event.bus.listeners.LambdaListener;

import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class EventBus implements IEventBus {
    private static final Map<Method, MethodHandle> LAMBDA_FACTORY_CACHE = new ConcurrentHashMap<>();

    private final Map<Object, List<IListener>> listenerCache = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Set<Object> subscribed = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private final Map<Class<?>, List<IListener>> staticListenerCache = new ConcurrentHashMap<>();

    private final Map<Class<?>, List<IListener>> listenerMap = new ConcurrentHashMap<>();

    private final List<LookupInfo> lookupInfos = new ArrayList<>();

    @Override
    public void registerLookup(String packagePrefix, MethodHandles.Lookup lookup) {
        synchronized (lookupInfos) {
            int i = 0;
            while (i < lookupInfos.size() && lookupInfos.get(i).packagePrefix.length() > packagePrefix.length()) {
                i++;
            }
            lookupInfos.add(i, new LookupInfo(packagePrefix, lookup));
        }
    }

    @Override
    public boolean isListening(Class<?> eventKlass) {
        List<IListener> listeners = listenerMap.get(eventKlass);
        return listeners != null && !listeners.isEmpty();
    }

    @Override
    public boolean isSubscribed(Object object) {
        return subscribed.contains(object);
    }

    @Override
    public boolean isSubscribed(Class<?> klass) {
        return staticListenerCache.containsKey(klass);
    }

    @Override
    public boolean isSubscribed(IListener listener) {
        List<IListener> listeners = listenerMap.get(listener.getTarget());
        return listeners != null && listeners.contains(listener);
    }

    @Override
    public <T> T post(T event) {
        // Panic kill switch: once unhooked, every event is dropped so all bus-driven hooks go silent at once.
        if (!dev.core.hide.Hooks.active) return event;

        List<IListener> listeners = listenerMap.get(event.getClass());

        if (listeners != null) {
            // Bots: inside a bot's context only the whitelisted modules on for that bot hear events.
            boolean bots = dev.features.bots.BotModules.filtering();
            for (IListener listener : listeners) {
                if (bots && !dev.features.bots.BotModules.allow(listener.owner())) continue;
                if (dev.core.module.ModuleLocks.any && dev.core.module.ModuleLocks.blocked(listener.owner())) continue;
                call(listener, event);
            }
        }

        return event;
    }

    @Override
    public <T extends ICancellable> T post(T event) {
        // Panic kill switch: once unhooked, every event is dropped so all bus-driven hooks go silent at once.
        if (!dev.core.hide.Hooks.active) return event;

        List<IListener> listeners = listenerMap.get(event.getClass());

        if (listeners != null) {
            event.setCancelled(false);
            boolean bots = dev.features.bots.BotModules.filtering();

            for (IListener listener : listeners) {
                if (bots && !dev.features.bots.BotModules.allow(listener.owner())) continue;
                if (dev.core.module.ModuleLocks.any && dev.core.module.ModuleLocks.blocked(listener.owner())) continue;
                call(listener, event);
                if (event.isCancelled()) break;
            }
        }

        return event;
    }

    /**
     * One handler call, timed while the frame profiler is on. Off, this is a single field read: every bit of work a
     * module does starts here, so this is the one spot that can answer which module is eating the frame.
     */
    private static void call(IListener listener, Object event) {
        if (!dev.optimization.FrameProfiler.active) {
            listener.call(event);
            return;
        }
        long started = System.nanoTime();
        try {
            listener.call(event);
        } finally {
            dev.optimization.FrameProfiler.spent(listener.owner(), System.nanoTime() - started);
        }
    }

    @Override
    public void subscribe(Object object) {
        if (!subscribed.add(object)) return;
        subscribe(listenerCache.computeIfAbsent(object, o -> createListeners(o.getClass(), o)));
    }

    @Override
    public void subscribe(Class<?> klass) {
        subscribe(staticListenerCache.computeIfAbsent(klass, k -> createListeners(k, null)));
    }

    private void subscribe(List<IListener> listeners) {
        for (IListener listener : listeners) subscribe(listener);
    }

    @Override
    public void subscribe(IListener listener) {
        insert(listenerMap.computeIfAbsent(listener.getTarget(), aClass -> new CopyOnWriteArrayList<>()), listener);
    }

    private void insert(List<IListener> listeners, IListener listener) {
        int i = 0;
        for (; i < listeners.size(); i++) {
            if (listener.getPriority() > listeners.get(i).getPriority()) break;
        }

        listeners.add(i, listener);
    }

    @Override
    public void unsubscribe(Object object) {
        List<IListener> listeners = listenerCache.get(object);
        if (listeners != null) {
            if (subscribed.remove(object)) unsubscribe(listeners);
        }
        else unsubscribe(object.getClass());
    }

    @Override
    public void resubscribe(Object object) {
        if (!isSubscribed(object)) return;
        unsubscribe(object);
        listenerCache.remove(object);
        subscribe(object);
    }

    @Override
    public void unsubscribe(Class<?> klass) {
        List<IListener> staticListeners = staticListenerCache.remove(klass);
        if (staticListeners != null) unsubscribe(staticListeners);
    }

    private void unsubscribe(List<IListener> listeners) {
        for (IListener listener : listeners) unsubscribe(listener);
    }

    @Override
    public void unsubscribe(IListener listener) {
        List<IListener> l = listenerMap.get(listener.getTarget());
        if (l != null) l.remove(listener);
    }

    private List<IListener> createListeners(Class<?> klass, Object object) {
        List<IListener> listeners = new ArrayList<>();

        while (klass != Object.class) {
            MethodHandles.Lookup lookup = null;

            for (Method method : klass.getDeclaredMethods()) {
                boolean isStatic = Modifier.isStatic(method.getModifiers());
                if (!isValid(method) || (object == null && !isStatic)) {
                    continue;
                }

                MethodHandle lambdaFactory = LAMBDA_FACTORY_CACHE.get(method);
                try {
                    if (lambdaFactory == null) {
                        if (lookup == null) {
                            lookup = MethodHandles.privateLookupIn(klass, getLookupInfo(klass));
                        }

                        lambdaFactory = LambdaMetafactory.metafactory(
                            lookup, "accept",
                            isStatic ? MethodType.methodType(Consumer.class) : MethodType.methodType(Consumer.class, klass),
                            MethodType.methodType(void.class, Object.class),
                            lookup.unreflect(method),
                            MethodType.methodType(void.class, method.getParameters()[0].getType())
                        ).getTarget();

                        if (!isStatic) {
                            lambdaFactory = lambdaFactory.asType(MethodType.methodType(Consumer.class, Object.class));
                        }

                        LAMBDA_FACTORY_CACHE.put(method, lambdaFactory);
                    }

                    listeners.add(new LambdaListener(lambdaFactory, object, method));
                } catch (Throwable throwable) {
                    String message = String.format(
                        "Could not create lambda listener for '%s.%s(%s)'.",
                        klass.getSimpleName(), method.getName(), method.getParameters()[0].getType().getSimpleName()
                    );
                    throw new IllegalStateException(message, throwable);
                }
            }

            klass = klass.getSuperclass();
        }

        return new CopyOnWriteArrayList<>(listeners);
    }

    private boolean isValid(Method method) {
        if (!method.isAnnotationPresent(EventHandler.class)) return false;
        if (method.getReturnType() != void.class) return false;
        if (method.getParameterCount() != 1) return false;

        return !method.getParameters()[0].getType().isPrimitive();
    }

    private MethodHandles.Lookup getLookupInfo(Class<?> klass) {
        synchronized (lookupInfos) {
            for (LookupInfo info : lookupInfos) {
                if (klass.getName().startsWith(info.packagePrefix)) return info.lookup;
            }
        }

        throw new NoLambdaFactoryException(klass);
    }
}
