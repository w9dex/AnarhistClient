package dev.game;

import dev.boot.Ruhtles;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientSounds {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/sounds");

    public enum Sound {
        MODULE_ENABLE("ui/modules/enable"), MODULE_DISABLE("ui/modules/disable"),
        MODULE_ENABLE_KEY("ui/modules/enable_alt"), MODULE_DISABLE_KEY("ui/modules/disable_alt"),
        GUI_OPEN("ui/navigation/gui_open"), GUI_CLOSE("ui/navigation/gui_close"),
        CATEGORY("ui/navigation/category_swoosh"), CATEGORY_BACK("ui/navigation/category_swoosh_back"),
        HOVER("ui/navigation/hover"), PANEL_EXPAND("ui/navigation/panel_expand"), PANEL_COLLAPSE("ui/navigation/panel_collapse"),
        SCROLL("ui/navigation/scroll_tick"), SEARCH("ui/navigation/search_open"),
        INFO("ui/notifications/info"), SUCCESS("ui/notifications/success"), WARNING("ui/notifications/warning"),
        ERROR("ui/notifications/error"), CONFIG_LOAD("ui/notifications/config_load"), CONFIG_SAVE("ui/notifications/config_save"),
        FRIEND_ADD("ui/notifications/friend_add"), FRIEND_REMOVE("ui/notifications/friend_remove"),
        CHECKBOX_ON("ui/settings/checkbox_on"), CHECKBOX_OFF("ui/settings/checkbox_off"),
        SLIDER_GRAB("ui/settings/slider_grab"), SLIDER_TICK("ui/settings/slider_tick"), SLIDER_RELEASE("ui/settings/slider_release"),
        MODE_NEXT("ui/settings/mode_next"), MODE_PREV("ui/settings/mode_prev"), MODE_TOGGLE("ui/settings/mode_toggle"),
        DROPDOWN_OPEN("ui/settings/dropdown_open"), DROPDOWN_CLOSE("ui/settings/dropdown_close"), COLOR_PICK("ui/settings/color_pick"),
        BIND_CLICK("ui/settings/bind_click"), BIND_LISTEN("ui/settings/bind_listen"), BIND_SET("ui/settings/bind_set"),
        BIND_CANCEL("ui/settings/bind_cancel"), TEXT_TYPE("ui/settings/text_type"), TEXT_DELETE("ui/settings/text_delete"),
        DEATH("death"), KIRISUTE("kirisute"),
        COMBO_0("combo_0"), COMBO_1("combo_1"), COMBO_2("combo_2"), COMBO_3("combo_3"),
        COMBO_4("combo_4"), COMBO_5("combo_5"), COMBO_6("combo_6"), COMBO_7("combo_7");

        public static Sound combo(int step) {
            return values()[COMBO_0.ordinal() + Math.clamp(step, 0, 7)];
        }

        final String file;

        Sound(String file) {
            this.file = file;
        }
    }

    private record Pcm(int alFormat, int rate, byte[] bytes) {
    }

    private static final Pcm EMPTY = new Pcm(0, 0, new byte[0]);
    private static final Map<String, Pcm> PCM = new ConcurrentHashMap<>();

    private static final Object LOCK = new Object();
    private static final Map<String, Integer> BUFFERS = new HashMap<>();
    private static final int SOURCES = 8;
    private static final int[] sources = new int[SOURCES];
    private static int nextSource;
    private static long context;

    private static volatile float volume = 0.7f;
    private static final long[] lastPlayed = new long[Sound.values().length];

    private ClientSounds() {
    }

    public static void setVolume(float value) {
        volume = value;
    }

    public static void play(Sound sound) {
        play(sound, 1);
    }

    public static void play(Sound sound, float gain) {
        long now = System.currentTimeMillis();
        synchronized (lastPlayed) {
            if (now - lastPlayed[sound.ordinal()] < 60) return;
            lastPlayed[sound.ordinal()] = now;
        }
        playFile(sound.file, gain);
    }

    public static void play(String file, float gain) {
        playFile(file, gain);
    }

    /** Plays with its own volume (still under the game's master volume) and pitch. */
    public static void playAt(String file, float level, float pitch) {
        start(file, level * master(), pitch);
    }

    private static void playFile(String file, float gain) {
        start(file, volume * master() * gain, 1f);
    }

    private static void start(String file, float level, float pitch) {
        if (level <= 0.001f) return;
        Pcm pcm = PCM.computeIfAbsent(file, ClientSounds::read);
        if (pcm == EMPTY) return;
        synchronized (LOCK) {
            try {
                if (!ready()) return;
                int buffer = BUFFERS.computeIfAbsent(file, f -> upload(pcm));
                if (buffer == 0) return;
                int source = sources[nextSource];
                nextSource = (nextSource + 1) % SOURCES;
                AL10.alSourceStop(source);
                AL10.alSourcei(source, AL10.AL_BUFFER, buffer);
                AL10.alSourcef(source, AL10.AL_GAIN, Math.min(level, 1f));
                AL10.alSourcef(source, AL10.AL_PITCH, pitch);
                AL10.alSourcePlay(source);
            } catch (Throwable e) {
                LOGGER.debug("Could not play {}", file, e);
            }
        }
    }

    private static float master() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc.options == null ? 1 : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        } catch (Throwable e) {
            return 1;
        }
    }

    private static boolean ready() {
        long current = ALC10.alcGetCurrentContext();
        if (current == 0L) return false;
        if (current == context) return true;
        BUFFERS.clear();
        context = current;
        AL10.alGetError();
        AL10.alGenSources(sources);
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            context = 0L;
            return false;
        }
        for (int source : sources) {
            AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
            AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
        }
        nextSource = 0;
        return true;
    }

    private static int upload(Pcm pcm) {
        int buffer = AL10.alGenBuffers();
        ByteBuffer data = MemoryUtil.memAlloc(pcm.bytes.length);
        try {
            data.put(pcm.bytes).flip();
            AL10.alBufferData(buffer, pcm.alFormat, data, pcm.rate);
        } finally {
            MemoryUtil.memFree(data);
        }
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            AL10.alDeleteBuffers(buffer);
            return 0;
        }
        return buffer;
    }

    private static Pcm read(String file) {
        String path = "/assets/" + Ruhtles.MOD_ID + "/sounds/" + file + ".wav";
        try (InputStream raw = ClientSounds.class.getResourceAsStream(path)) {
            if (raw == null) throw new IllegalStateException("missing " + path);
            try (AudioInputStream in = AudioSystem.getAudioInputStream(new BufferedInputStream(raw))) {
                AudioFormat source = in.getFormat();
                int channels = Math.min(2, source.getChannels());
                AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, source.getSampleRate(), 16, channels, channels * 2,
                    source.getSampleRate(), false);
                try (AudioInputStream converted = AudioSystem.getAudioInputStream(target, in)) {
                    byte[] bytes = converted.readAllBytes();
                    int format = channels == 2 ? AL10.AL_FORMAT_STEREO16 : AL10.AL_FORMAT_MONO16;
                    return new Pcm(format, (int) source.getSampleRate(), bytes);
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Could not load sound {}", path, e);
            return EMPTY;
        }
    }
}
