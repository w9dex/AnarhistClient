package dev.features.misc;

import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.ui.kit.Lang;
import dev.ui.hud.Notifications;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;

import javax.imageio.ImageIO;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class ScreenshotHelper extends Module {
    private static final int HIDDEN_FRAMES = 2;

    private static volatile boolean hiding;
    private static int hiddenFrames;

    private final KeybindSetting key = add(new KeybindSetting("Key", "Key that takes the screenshot", KeybindSetting.NONE));
    private final BooleanSetting copy = add(new BooleanSetting("Copy to clipboard", "Puts the picture in the clipboard too", true));
    private final BooleanSetting hideHud = add(new BooleanSetting("Hide HUD", "Takes the picture without the hotbar and the client HUD", true));

    private boolean vanillaWasHidden;

    private static ScreenshotHelper instance;

    public ScreenshotHelper() {
        super("Screenshot", "Saves a screenshot without the HUD and copies it to the clipboard", Category.MISC);
        instance = this;
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onDisable() {
        if (hiding) restoreHud();
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action != KeyAction.Press || !key.matches(event.key) || hiding) return;
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (screen != null && screen.getFocused() instanceof EditBox) return;

        if (!hideHud.isEnabled()) {
            capture();
            return;
        }
        vanillaWasHidden = mc.gui.hud.isHidden();
        if (!vanillaWasHidden) mc.gui.hud.toggle();
        hiddenFrames = 0;
        hiding = true;
    }

    public static boolean skipPass(boolean hudPass) {
        if (!hiding) return false;
        if (!hudPass && ++hiddenFrames == HIDDEN_FRAMES) Minecraft.getInstance().execute(() -> instance.captureHidden());
        return true;
    }

    private void captureHidden() {
        try {
            capture();
        } finally {
            restoreHud();
        }
    }

    private void restoreHud() {
        Minecraft mc = Minecraft.getInstance();
        if (!vanillaWasHidden && mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        hiding = false;
    }

    private void capture() {
        Minecraft mc = Minecraft.getInstance();
        File file = freeFile(new File(mc.gameDirectory, Screenshot.SCREENSHOT_DIR));
        boolean toClipboard = copy.isEnabled();
        Screenshot.grab(mc.gameDirectory, file.getName(), mc.gameRenderer.mainRenderTarget(), 1, message -> {
            if (!file.exists()) {
                mc.execute(() -> Notifications.push(Lang.tr("Screenshot"), message.getString(), Notifications.Kind.ERROR, null));
                return;
            }
            boolean copied = toClipboard && copyToClipboard(file);
            String text = copied ? Lang.tr("Screenshot saved, copied to the clipboard") : Lang.format("Screenshot saved as %s", file.getName());
            mc.execute(() -> Notifications.push(Lang.tr("Screenshot"), text, Notifications.Kind.INFO, null));
        });
    }

    private static File freeFile(File dir) {
        String name = Util.getFilenameFormattedDateTime();
        for (int count = 1; ; count++) {
            File file = new File(dir, name + (count == 1 ? "" : "_" + count) + ".png");
            if (!file.exists()) return file;
        }
    }

    private static boolean copyToClipboard(File file) {
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                Image image = ImageIO.read(file);
                if (image != null) {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageSelection(image), null);
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) return false;
        try {
            String path = file.getAbsolutePath().replace("'", "''");
            String script = "Add-Type -AssemblyName System.Windows.Forms,System.Drawing;"
                + "$i=[System.Drawing.Image]::FromFile('" + path + "');"
                + "[System.Windows.Forms.Clipboard]::SetImage($i);$i.Dispose()";
            Process process = new ProcessBuilder(List.of("powershell", "-NoProfile", "-NonInteractive", "-STA", "-Command", script))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private record ImageSelection(Image image) implements Transferable {
        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[]{DataFlavor.imageFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.imageFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
            return image;
        }
    }
}
