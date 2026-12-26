package dev.ui.kit;

@FunctionalInterface
public interface Notifier {
    void notify(String message, boolean error);
}
