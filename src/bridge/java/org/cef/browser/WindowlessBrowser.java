package org.cef.browser;

import org.cef.CefClient;
import org.cef.handler.CefRenderHandler;

import java.awt.Component;
import java.awt.Point;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.concurrent.CompletableFuture;

public class WindowlessBrowser extends CefBrowser_N {
    private final CefRenderHandler renderHandler;
    private final Component component;

    public WindowlessBrowser(CefClient client, String url, CefRenderHandler renderHandler, Component component) {
        super(client, url, null, null, null, null);
        this.renderHandler = renderHandler;
        this.component = component;
    }

    @Override
    public void createImmediately() {
        createBrowser(getClient(), 0, getUrl(), true, false, null, getRequestContext());
    }

    @Override
    public Component getUIComponent() {
        return component;
    }

    @Override
    public CefRenderHandler getRenderHandler() {
        return renderHandler;
    }

    @Override
    protected CefBrowser_N createDevToolsBrowser(CefClient client, String url, CefRequestContext context, CefBrowser_N parent, Point inspectAt) {
        return null;
    }

    @Override
    public CompletableFuture<BufferedImage> createScreenshot(boolean nativeResolution) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("no screenshots of a windowless browser"));
    }

    public void resized() {
        wasResized(0, 0);
    }

    public void repaint() {
        invalidate();
    }

    public void key(KeyEvent event) {
        sendKeyEvent(event);
    }

    public void mouse(MouseEvent event) {
        sendMouseEvent(event);
    }

    public void wheel(MouseWheelEvent event) {
        sendMouseWheelEvent(event);
    }

    public boolean closed() {
        return isClosed();
    }
}
