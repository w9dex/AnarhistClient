package dev.core.event.bus.listeners;

import dev.core.event.bus.EventHandler;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.Consumer;

public class LambdaListener implements IListener {
    private final Class<?> target;
    private final boolean isStatic;
    private final int priority;
    private final Consumer<Object> executor;
    private final Object owner;

    @SuppressWarnings("unchecked")
    public LambdaListener(MethodHandle lambdaFactory, Object object, Method method) throws Throwable {
        this.target = method.getParameters()[0].getType();
        this.isStatic = Modifier.isStatic(method.getModifiers());
        this.priority = method.getAnnotation(EventHandler.class).priority();
        this.owner = isStatic ? null : object;

        if (isStatic) this.executor = (Consumer<Object>) lambdaFactory.invokeExact();
        else this.executor = (Consumer<Object>) lambdaFactory.invokeExact(object);
    }

    @Override
    public void call(Object event) {
        executor.accept(event);
    }

    @Override
    public Class<?> getTarget() {
        return target;
    }

    @Override
    public Object owner() {
        return owner;
    }

    @Override
    public int getPriority() {
        return priority;
    }

    public boolean isStatic() {
        return isStatic;
    }
}
