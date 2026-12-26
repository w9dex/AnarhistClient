package dev.features.misc;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.features.misc.captcha.CaptchaRecognizer;
import dev.game.ChatUtil;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * Solves the BotFilter map captcha: a wall of item frames with maps showing a 5-digit number,
 * shown in a barrier-floored room above Y 250. The digits are read by a local YOLO ONNX model.
 */
public class AutoCaptcha extends Module {
    private static final double MIN_CAPTCHA_ROOM_HEIGHT = 250.0;
    private static final long REQUEST_DELAY_MILLIS = 900L;
    private static final long RETRY_DELAY_MILLIS = 600L;
    private static final int MAX_RETRIES = 4;

    private final BooleanSetting saveFailures = add(new BooleanSetting("Save failures", "Save unread or rejected captchas as PNG to .minecraft/captcha/hard", true));

    private CaptchaRecognizer recognizer;
    private boolean modelLoadFailed;
    private State state = new State();

    public AutoCaptcha() {
        super("AutoCaptcha", "Reads the BotFilter map captcha and types the number", Category.MISC);
        alias("captcha", "botfilter", "капча");
    }

    @Override
    protected void onDisable() {
        state = new State();
        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }
        modelLoadFailed = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) updateCaptchaState();
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSystemChatPacket chatPacket)) return;
        String text = chatPacket.content().getString().toLowerCase(Locale.ROOT);
        State s = state;
        if (text.contains("введите номер с картинки")) s.requestPending = true;
        else if (text.contains("проверка пройдена") || text.contains("приятной игры")) s.acceptedPending = true;
        else if (text.contains("неверн") || text.contains("неправильн")) s.rejectedPending = true;
    }

    private CaptchaRecognizer getRecognizer() {
        if (recognizer == null && !modelLoadFailed) {
            recognizer = CaptchaRecognizer.load();
            modelLoadFailed = recognizer == null;
        }
        return recognizer;
    }

    private void updateCaptchaState() {
        State s = state;
        long now = System.currentTimeMillis();
        if (s.acceptedPending) {
            s.acceptedPending = false;
            handleAttemptResult(s, true);
        }
        if (s.rejectedPending) {
            s.rejectedPending = false;
            handleAttemptResult(s, false);
        }
        if (!isInCaptchaRoom()) {
            s.requestPending = false;
            s.scheduledAtMillis = 0L;
            s.retryCount = 0;
            return;
        }
        if (s.requestPending) {
            s.requestPending = false;
            s.scheduledAtMillis = now + REQUEST_DELAY_MILLIS;
            s.retryCount = 0;
        }
        if (s.scheduledAtMillis != 0L && now >= s.scheduledAtMillis) {
            s.scheduledAtMillis = 0L;
            submitCaptcha(s, now);
        }
    }

    private void handleAttemptResult(State s, boolean accepted) {
        String code = s.submittedCode;
        Sheet sheet = s.submittedSheet;
        float confidence = s.submittedConfidence;
        s.submittedCode = null;
        s.submittedSheet = null;
        if (code == null) return;
        if (!accepted && sheet != null) {
            saveSheet(sheet, String.format(Locale.ROOT, "wrong_c%02d_%s_%d", Math.round(confidence * 100.0F), code, System.currentTimeMillis()));
        }
        if (accepted) ChatUtil.success("Code " + code + " accepted");
        else ChatUtil.warn("Code " + code + " was wrong, waiting for the next captcha");
    }

    private void submitCaptcha(State s, long now) {
        Minecraft mc = Minecraft.getInstance();
        Sheet sheet = findCaptchaSheet();
        String code = "";
        if (sheet != null) {
            CaptchaRecognizer rec = getRecognizer();
            if (rec == null) {
                ChatUtil.error("Captcha model failed to load, turning off");
                setEnabled(false);
                return;
            }
            code = rec.recognize(toRgbPixels(sheet.pixels()), sheet.width(), sheet.height());
        }
        if (code.isEmpty()) {
            if (++s.retryCount < MAX_RETRIES) {
                s.scheduledAtMillis = now + RETRY_DELAY_MILLIS;
            } else {
                ChatUtil.error("Could not read the captcha, waiting for the next one");
                if (sheet != null) saveSheet(sheet, "unread_" + now);
            }
            return;
        }
        s.submittedCode = code;
        s.submittedSheet = sheet;
        s.submittedConfidence = recognizer == null ? 0.0F : recognizer.getConfidence();
        if (mc.player != null && mc.player.connection != null) mc.player.connection.sendChat(code);
        ChatUtil.info("Sent " + code);
    }

    private boolean isInCaptchaRoom() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.getY() <= MIN_CAPTCHA_ROOM_HEIGHT) return false;
        double feetY = player.getBoundingBox().minY;
        for (int depth = 1; depth <= 2; depth++) {
            BlockPos pos = BlockPos.containing(player.getX(), feetY - depth + 0.5, player.getZ());
            if (mc.level.getBlockState(pos).is(Blocks.BARRIER)) return true;
        }
        return false;
    }

    private static MapId getMapId(ItemStack stack) {
        return stack != null && !stack.isEmpty() ? stack.get(DataComponents.MAP_ID) : null;
    }

    private static byte[] getMapPixels(MapId mapId) {
        Minecraft mc = Minecraft.getInstance();
        if (mapId == null || mc.level == null) return null;
        MapItemSavedData data = mc.level.getMapData(mapId);
        return data != null && data.colors != null && data.colors.length >= 16384 ? data.colors : null;
    }

    private Sheet findCaptchaSheet() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        Direction facing = Direction.fromYRot(mc.player.getYRot()).getOpposite();
        Map<Integer, List<ItemFrame>> byDepth = new HashMap<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof ItemFrame frame && frame.getDirection() == facing
                    && getMapPixels(getMapId(frame.getItem())) != null) {
                BlockPos pos = frame.blockPosition();
                int depth = facing.getStepX() * pos.getX() + facing.getStepZ() * pos.getZ();
                byDepth.computeIfAbsent(depth, k -> new ArrayList<>()).add(frame);
            }
        }
        List<ItemFrame> largest = null;
        for (List<ItemFrame> wall : byDepth.values()) {
            if (largest == null || wall.size() > largest.size()) largest = wall;
        }
        return largest != null && !largest.isEmpty() ? assembleSheet(largest, facing) : null;
    }

    private Sheet assembleSheet(List<ItemFrame> frames, Direction facing) {
        Direction colDir = facing.getCounterClockWise();
        int minCol = Integer.MAX_VALUE, maxCol = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (ItemFrame f : frames) {
            BlockPos p = f.blockPosition();
            int col = colDir.getStepX() * p.getX() + colDir.getStepZ() * p.getZ();
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);
            minY = Math.min(minY, p.getY());
            maxY = Math.max(maxY, p.getY());
        }
        int cols = maxCol - minCol + 1;
        int rows = maxY - minY + 1;
        if (cols <= 0 || rows <= 0 || cols * rows > 64) return null;
        int width = cols * 128, height = rows * 128;
        byte[] cw = new byte[width * height];
        byte[] ccw = new byte[width * height];
        for (ItemFrame f : frames) {
            byte[] px = getMapPixels(getMapId(f.getItem()));
            if (px == null) continue;
            BlockPos p = f.blockPosition();
            int tileCol = colDir.getStepX() * p.getX() + colDir.getStepZ() * p.getZ() - minCol;
            int tileRow = maxY - p.getY();
            int rotation = f.getRotation() % 4;
            copyMapTile(cw, width, tileCol, tileRow, rotateMapTile(px, rotation, true));
            copyMapTile(ccw, width, tileCol, tileRow, rotateMapTile(px, rotation, false));
        }
        int cwMatches = countTileSeamMatches(cw, width, cols, rows);
        int ccwMatches = countTileSeamMatches(ccw, width, cols, rows);
        return new Sheet(cwMatches >= ccwMatches ? cw : ccw, width, height);
    }

    private static boolean isDarkMapPixel(byte packed) {
        int id = packed & 255;
        if (id >> 2 == 0) return false;
        int rgb = MapColor.getColorFromPackedId(id);
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        return (r * 30 + g * 59 + b * 11) / 100 <= 180;
    }

    private static void copyMapTile(byte[] sheet, int sheetWidth, int col, int row, byte[] tile) {
        for (int y = 0; y < 128; y++) {
            System.arraycopy(tile, y * 128, sheet, (row * 128 + y) * sheetWidth + col * 128, 128);
        }
    }

    private static int countTileSeamMatches(byte[] px, int w, int cols, int rows) {
        int matches = 0;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col + 1 < cols; col++) {
                int seamX = col * 128 + 127;
                for (int y = row * 128; y < (row + 1) * 128; y++) {
                    if (isDarkMapPixel(px[y * w + seamX]) == isDarkMapPixel(px[y * w + seamX + 1])) matches++;
                }
            }
        }
        for (int row = 0; row + 1 < rows; row++) {
            int seamY = row * 128 + 127;
            for (int x = 0; x < w; x++) {
                if (isDarkMapPixel(px[seamY * w + x]) == isDarkMapPixel(px[(seamY + 1) * w + x])) matches++;
            }
        }
        return matches;
    }

    private static byte[] rotateMapTile(byte[] pixels, int rotation, boolean clockwise) {
        byte[] cur = pixels;
        int turns = clockwise ? rotation : (4 - rotation) % 4;
        for (int t = 0; t < turns; t++) {
            byte[] next = new byte[16384];
            for (int y = 0; y < 128; y++) {
                for (int x = 0; x < 128; x++) next[y * 128 + x] = cur[x * 128 + (127 - y)];
            }
            cur = next;
        }
        return cur == pixels ? pixels.clone() : cur;
    }

    private static int[] toRgbPixels(byte[] mapPixels) {
        int[] rgb = new int[mapPixels.length];
        for (int i = 0; i < rgb.length; i++) rgb[i] = MapColor.getColorFromPackedId(mapPixels[i] & 255) & 0xFFFFFF;
        return rgb;
    }

    private void saveSheet(Sheet sheet, String stem) {
        if (!saveFailures.get()) return;
        File dir = new File(new File(Minecraft.getInstance().gameDirectory, "captcha"), "hard");
        if (!dir.exists()) dir.mkdirs();
        BufferedImage image = new BufferedImage(sheet.width(), sheet.height(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < sheet.height(); y++) {
            for (int x = 0; x < sheet.width(); x++) {
                image.setRGB(x, y, MapColor.getColorFromPackedId(sheet.pixels()[y * sheet.width() + x] & 255) & 0xFFFFFF);
            }
        }
        File file = new File(dir, stem + ".png");
        try {
            ImageIO.write(image, "png", file);
        } catch (Exception e) {
            ChatUtil.error(file.getName() + " was not saved: " + e);
        }
    }

    private record Sheet(byte[] pixels, int width, int height) {
    }

    private static final class State {
        volatile boolean requestPending;
        volatile boolean acceptedPending;
        volatile boolean rejectedPending;
        long scheduledAtMillis;
        int retryCount;
        String submittedCode;
        Sheet submittedSheet;
        float submittedConfidence;
    }
}
