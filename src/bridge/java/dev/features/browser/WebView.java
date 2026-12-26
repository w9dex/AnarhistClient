package dev.features.browser;

import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefPaintEvent;
import org.cef.browser.WindowlessBrowser;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.function.Consumer;

public final class WebView implements CefRenderHandler {
    private static final Component SOURCE = new Component() {
    };
    private static int counter;

    private final WindowlessBrowser browser;
    private final Identifier id;
    private @Nullable WebTexture texture;

    private volatile int pixelWidth = 64;
    private volatile int pixelHeight = 64;
    private volatile double scale = 1;

    private final Object lock = new Object();
    private @Nullable ByteBuffer pixels;
    private int bufferWidth;
    private int bufferHeight;
    private int dirtyTop = Integer.MAX_VALUE;
    private int dirtyBottom;
    private boolean popupShown;
    private @Nullable Rectangle popupRect;
    private int @Nullable [] popupPixels;
    private int popupWidth;
    private int popupHeight;
    private volatile boolean painted;

    private volatile String url;
    private volatile String title = "";
    private volatile boolean loading = true;
    private volatile boolean canGoBack;
    private volatile boolean canGoForward;
    private volatile @Nullable String error;
    private volatile long loadStarted = System.currentTimeMillis();
    private @Nullable Consumer<String> popupHandler;

    private int buttonsDown;
    private int lastClickButton = -1;
    private long lastClickTime;
    private int lastClickX;
    private int lastClickY;
    private int clickCount;
    private int mouseX = -1;
    private int mouseY = -1;
    private volatile boolean closed;

    private static final int SHOWN_FPS = 60;
    private static final int HIDDEN_FPS = 1;
    private static final long HIDE_AFTER_MS = 300;
    private volatile long lastShown = System.currentTimeMillis();
    private boolean shown = true;

    public WebView(String url) {
        CefClient client = Chromium.client();
        if (client == null) throw new IllegalStateException("Chromium is not running");
        this.url = url;
        this.id = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "dynamic/browser_" + counter++);
        this.browser = new WindowlessBrowser(client, url, this, SOURCE);
        Chromium.add(this);
        dev.lib.Trace.log("browser", "page " + id.getPath() + " opens " + url);
        SwingUtilities.invokeLater(() -> {
            browser.createImmediately();
            browser.setWindowlessFrameRate(SHOWN_FPS);
        });
    }

    void show(boolean show) {
        if (show == shown || closed || !painted) return;
        shown = show;
        browser.setWindowlessFrameRate(show ? SHOWN_FPS : HIDDEN_FPS);
        if (show) browser.repaint();
        dev.lib.Trace.log("browser", "page " + id.getPath() + (show ? " shown" : " hidden"));
    }

    void hideIfStale(long now) {
        if (shown && now - lastShown > HIDE_AFTER_MS) show(false);
    }

    CefBrowser browser() {
        return browser;
    }

    public String url() {
        return url;
    }

    public String title() {
        return title;
    }

    public boolean loading() {
        return loading;
    }

    public float loadingFor() {
        return (System.currentTimeMillis() - loadStarted) / 1000f;
    }

    public boolean canGoBack() {
        return canGoBack;
    }

    public boolean canGoForward() {
        return canGoForward;
    }

    public @Nullable String error() {
        return error;
    }

    public boolean painted() {
        return painted;
    }

    public void popupHandler(Consumer<String> handler) {
        popupHandler = handler;
    }

    void onAddress(String url) {
        this.url = url;
    }

    void onTitle(String title) {
        this.title = title == null ? "" : title;
    }

    void onLoading(boolean loading, boolean canGoBack, boolean canGoForward) {
        if (loading && !this.loading) {
            loadStarted = System.currentTimeMillis();
            error = null;
        }
        this.loading = loading;
        this.canGoBack = canGoBack;
        this.canGoForward = canGoForward;
    }

    void onError(String code, String failedUrl) {
        error = code;
        if (failedUrl != null && !failedUrl.isEmpty()) url = failedUrl;
    }

    void onPopup(String target) {
        if (popupHandler != null) popupHandler.accept(target);
        else load(target);
    }

    public void load(String target) {
        url = target;
        error = null;
        loadStarted = System.currentTimeMillis();
        browser.loadURL(target);
    }

    public void back() {
        browser.goBack();
    }

    public void forward() {
        browser.goForward();
    }

    public void reload() {
        error = null;
        browser.reload();
    }

    public void stop() {
        browser.stopLoad();
    }

    public void focus(boolean focused) {
        browser.setFocus(focused);
    }

    public void resize(int width, int height, double ratio) {
        width = Math.max(width, 16);
        height = Math.max(height, 16);
        if (width == pixelWidth && height == pixelHeight && ratio == scale) return;
        pixelWidth = width;
        pixelHeight = height;
        scale = ratio;
        browser.resized();
    }

    public int viewWidth() {
        return (int) Math.max(1, Math.round(pixelWidth / scale));
    }

    public int viewHeight() {
        return (int) Math.max(1, Math.round(pixelHeight / scale));
    }

    @Override
    public Rectangle getViewRect(CefBrowser browser) {
        return new Rectangle(0, 0, viewWidth(), viewHeight());
    }

    @Override
    public boolean getScreenInfo(CefBrowser browser, CefScreenInfo screenInfo) {
        Rectangle rect = getViewRect(browser);
        screenInfo.Set(scale, 32, 8, false, rect, rect);
        return true;
    }

    @Override
    public Point getScreenPoint(CefBrowser browser, Point viewPoint) {
        return new Point(viewPoint);
    }

    @Override
    public void onPopupShow(CefBrowser browser, boolean show) {
        synchronized (lock) {
            popupShown = show;
            if (!show) {
                popupRect = null;
                popupPixels = null;
            }
        }
        if (!show) this.browser.repaint();
    }

    @Override
    public void onPopupSize(CefBrowser browser, Rectangle size) {
        synchronized (lock) {
            popupRect = new Rectangle(size);
        }
    }

    @Override
    public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
        if (closed) return;
        long source = MemoryUtil.memAddress(buffer);
        synchronized (lock) {
            if (closed) return;
            if (popup) {
                popupWidth = width;
                popupHeight = height;
                if (popupPixels == null || popupPixels.length != width * height) popupPixels = new int[width * height];
                for (int i = 0; i < popupPixels.length; i++) popupPixels[i] = swizzle(MemoryUtil.memGetInt(source + 4L * i));
                blitPopup();
                return;
            }
            if (pixels == null || width != bufferWidth || height != bufferHeight) {
                if (pixels != null) MemoryUtil.memFree(pixels);
                pixels = MemoryUtil.memAlloc(width * height * 4).order(ByteOrder.LITTLE_ENDIAN);
                bufferWidth = width;
                bufferHeight = height;
                dirtyRects = new Rectangle[] { new Rectangle(0, 0, width, height) };
            }
            long target = MemoryUtil.memAddress(pixels);
            for (Rectangle rect : dirtyRects) {
                int x0 = Math.clamp(rect.x, 0, width);
                int x1 = Math.clamp(rect.x + rect.width, 0, width);
                int y0 = Math.clamp(rect.y, 0, height);
                int y1 = Math.clamp(rect.y + rect.height, 0, height);
                int span = x1 - x0;
                if (span <= 0 || y1 <= y0) continue;
                if (span == width) {
                    long offset = 4L * y0 * width;
                    swizzleRun(source + offset, target + offset, span * (y1 - y0));
                } else {
                    for (int y = y0; y < y1; y++) {
                        long offset = 4L * ((long) y * width + x0);
                        swizzleRun(source + offset, target + offset, span);
                    }
                }
                markDirty(y0, y1);
            }
            if (popupShown) blitPopup();
            if (!painted) dev.lib.Trace.log("browser", "page " + id.getPath() + " painted first, " + width + "x" + height);
            painted = true;
        }
    }

    private static int swizzle(int argb) {
        return 0xFF000000 | (argb & 0x0000FF00) | ((argb & 0xFF) << 16) | ((argb >>> 16) & 0xFF);
    }

    private static final long GREEN2 = 0x0000FF000000FF00L;
    private static final long LOW2 = 0x000000FF000000FFL;
    private static final long ALPHA2 = 0xFF000000FF000000L;

    private static void swizzleRun(long from, long to, int count) {
        long end = from + 4L * (count & ~1);
        long delta = to - from;
        for (long p = from; p < end; p += 8) {
            long v = MemoryUtil.memGetLong(p);
            MemoryUtil.memPutLong(p + delta, ALPHA2 | (v & GREEN2) | ((v & LOW2) << 16) | ((v >>> 16) & LOW2));
        }
        if ((count & 1) != 0) MemoryUtil.memPutInt(end + delta, swizzle(MemoryUtil.memGetInt(end)));
    }

    private void markDirty(int top, int bottom) {
        dirtyTop = Math.min(dirtyTop, top);
        dirtyBottom = Math.max(dirtyBottom, bottom);
    }

    private void blitPopup() {
        if (!popupShown || popupRect == null || popupPixels == null || pixels == null) return;
        int x0 = (int) Math.round(popupRect.x * scale);
        int y0 = (int) Math.round(popupRect.y * scale);
        IntBuffer target = pixels.asIntBuffer();
        int top = Integer.MAX_VALUE;
        int bottom = 0;
        for (int y = 0; y < popupHeight; y++) {
            int ty = y0 + y;
            if (ty < 0 || ty >= bufferHeight) continue;
            int from = Math.max(0, -x0);
            int to = Math.min(popupWidth, bufferWidth - x0);
            if (to <= from) continue;
            target.put(ty * bufferWidth + x0 + from, popupPixels, y * popupWidth + from, to - from);
            top = Math.min(top, ty);
            bottom = Math.max(bottom, ty + 1);
        }
        if (bottom > top) markDirty(top, bottom);
    }

    @Override
    public void addOnPaintListener(Consumer<CefPaintEvent> listener) {
    }

    @Override
    public void setOnPaintListener(Consumer<CefPaintEvent> listener) {
    }

    @Override
    public void removeOnPaintListener(Consumer<CefPaintEvent> listener) {
    }

    @Override
    public boolean onCursorChange(CefBrowser browser, int cursorType) {
        return true;
    }

    @Override
    public boolean startDragging(CefBrowser browser, CefDragData dragData, int mask, int x, int y) {
        return false;
    }

    @Override
    public void updateDragCursor(CefBrowser browser, int operation) {
    }

    public @Nullable Identifier upload() {
        if (closed) return null;
        lastShown = System.currentTimeMillis();
        if (!shown) show(true);
        synchronized (lock) {
            if (pixels == null) return null;
            if (texture == null) {
                texture = new WebTexture("ruhtles browser " + id.getPath());
                Minecraft.getInstance().getTextureManager().register(id, texture);
            }
            if (texture.width() != bufferWidth || texture.height() != bufferHeight) {
                texture.resize(bufferWidth, bufferHeight);
                markDirty(0, bufferHeight);
            }
            if (dirtyBottom > dirtyTop) {
                texture.upload(pixels, dirtyTop, Math.min(dirtyBottom, bufferHeight));
                dirtyTop = Integer.MAX_VALUE;
                dirtyBottom = 0;
            }
        }
        return id;
    }

    private static int modifiers() {
        int mods = 0;
        if (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)) mods |= InputEvent.SHIFT_DOWN_MASK;
        if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)) mods |= InputEvent.CTRL_DOWN_MASK;
        if (InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT)) mods |= InputEvent.ALT_DOWN_MASK;
        if (InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI)) mods |= InputEvent.META_DOWN_MASK;
        return mods;
    }

    private static int awtButton(int button) {
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> MouseEvent.BUTTON1;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> MouseEvent.BUTTON2;
            case InputConstants.MOUSE_BUTTON_RIGHT -> MouseEvent.BUTTON3;
            default -> MouseEvent.NOBUTTON;
        };
    }

    private static int buttonMask(int awtButton) {
        return switch (awtButton) {
            case MouseEvent.BUTTON1 -> InputEvent.BUTTON1_DOWN_MASK;
            case MouseEvent.BUTTON2 -> InputEvent.BUTTON2_DOWN_MASK;
            case MouseEvent.BUTTON3 -> InputEvent.BUTTON3_DOWN_MASK;
            default -> 0;
        };
    }

    public void mouseMoved(int x, int y) {
        if (x == mouseX && y == mouseY) return;
        mouseX = x;
        mouseY = y;
        int id = buttonsDown != 0 ? MouseEvent.MOUSE_DRAGGED : MouseEvent.MOUSE_MOVED;
        browser.mouse(new MouseEvent(SOURCE, id, System.currentTimeMillis(), modifiers() | buttonsDown, x, y, 0, false, MouseEvent.NOBUTTON));
    }

    public void mouseExited() {
        if (mouseX < 0) return;
        browser.mouse(new MouseEvent(SOURCE, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), modifiers(), mouseX, mouseY, 0, false, MouseEvent.NOBUTTON));
        mouseX = -1;
        mouseY = -1;
    }

    public boolean mousePressed(int x, int y, int button) {
        if (button == InputConstants.MOUSE_BUTTON_4) {
            back();
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_5) {
            forward();
            return true;
        }
        int awt = awtButton(button);
        if (awt == MouseEvent.NOBUTTON) return false;
        long now = System.currentTimeMillis();
        boolean again = awt == lastClickButton && now - lastClickTime < 450 && Math.abs(x - lastClickX) < 5 && Math.abs(y - lastClickY) < 5;
        clickCount = again ? Math.min(clickCount + 1, 3) : 1;
        lastClickButton = awt;
        lastClickTime = now;
        lastClickX = x;
        lastClickY = y;
        mouseMoved(x, y);
        buttonsDown |= buttonMask(awt);
        focus(true);
        browser.mouse(new MouseEvent(SOURCE, MouseEvent.MOUSE_PRESSED, now, modifiers() | buttonsDown, x, y, clickCount, false, awt));
        return true;
    }

    public void mouseReleased(int x, int y, int button) {
        int awt = awtButton(button);
        if (awt == MouseEvent.NOBUTTON || (buttonsDown & buttonMask(awt)) == 0) return;
        buttonsDown &= ~buttonMask(awt);
        browser.mouse(new MouseEvent(SOURCE, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), modifiers() | buttonsDown, x, y, clickCount, false, awt));
    }

    public boolean holdsButton() {
        return buttonsDown != 0;
    }

    public void mouseWheel(int x, int y, double amount) {
        int delta = (int) Math.round(amount * 100);
        if (delta == 0) delta = amount > 0 ? 1 : -1;
        browser.wheel(new MouseWheelEvent(SOURCE, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), modifiers(), x, y, 0, false,
            MouseWheelEvent.WHEEL_BLOCK_SCROLL, 1, delta));
    }

    public boolean keyPressed(int key) {
        int scan = KeyMap.scanCode(key);
        if (scan == 0) return false;
        int vk = KeyMap.virtualKey(key);
        int mods = modifiers();
        if (Chromium.MAC && editCommand(vk, mods)) return true;
        browser.key(new ScanKeyEvent(KeyEvent.KEY_PRESSED, mods, vk, keyChar(key), KeyMap.location(key), scan));
        if (vk == KeyEvent.VK_ENTER) typed('\r');
        return true;
    }

    public void keyReleased(int key) {
        int scan = KeyMap.scanCode(key);
        if (scan == 0) return;
        browser.key(new ScanKeyEvent(KeyEvent.KEY_RELEASED, modifiers(), KeyMap.virtualKey(key), keyChar(key), KeyMap.location(key), scan));
    }

    private static char keyChar(int key) {
        if (!Chromium.MAC) return KeyEvent.CHAR_UNDEFINED;
        char c = KeyMap.macChar(key);
        return c == 0 ? KeyEvent.CHAR_UNDEFINED : c;
    }

    private boolean editCommand(int vk, int mods) {
        if ((mods & (InputEvent.META_DOWN_MASK | InputEvent.CTRL_DOWN_MASK)) == 0) return false;
        var frame = browser.getFocusedFrame();
        if (frame == null) frame = browser.getMainFrame();
        if (frame == null) return false;
        boolean shift = (mods & InputEvent.SHIFT_DOWN_MASK) != 0;
        switch (vk) {
            case KeyEvent.VK_A -> frame.selectAll();
            case KeyEvent.VK_C -> frame.copy();
            case KeyEvent.VK_V -> frame.paste();
            case KeyEvent.VK_X -> frame.cut();
            case KeyEvent.VK_Z -> {
                if (shift) frame.redo();
                else frame.undo();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    public void charTyped(int codepoint) {
        if (Chromium.MAC && codepoint > 0x7E) {
            String text = new String(Character.toChars(codepoint)).replace("\\", "\\\\").replace("'", "\\'");
            browser.executeJavaScript("document.execCommand('insertText', false, '" + text + "')", "", 0);
            return;
        }
        for (char c : Character.toChars(codepoint)) typed(c);
    }

    private void typed(char c) {
        browser.key(new ScanKeyEvent(KeyEvent.KEY_TYPED, modifiers() & ~InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_UNDEFINED, c, KeyEvent.KEY_LOCATION_UNKNOWN, 0));
    }

    @SuppressWarnings("unused")
    private static final class ScanKeyEvent extends KeyEvent {
        private final long scancode;

        ScanKeyEvent(int id, int modifiers, int keyCode, char keyChar, int location, int scancode) {
            super(SOURCE, id, System.currentTimeMillis(), modifiers, keyCode, keyChar, location);
            this.scancode = scancode;
        }
    }

    void closeBrowser() {
        if (closed) return;
        closed = true;
        browser.setCloseAllowed();
        browser.close(true);
    }

    public void close() {
        dev.lib.Trace.log("browser", "page " + id.getPath() + " closes");
        closeBrowser();
        Chromium.remove(this);
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(id);
            texture = null;
        }
        synchronized (lock) {
            if (pixels != null) MemoryUtil.memFree(pixels);
            pixels = null;
        }
    }
}
