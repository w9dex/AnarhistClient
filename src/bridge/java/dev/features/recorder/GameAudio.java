package dev.features.recorder;

import com.mojang.logging.LogUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

public final class GameAudio {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int BLOCK = 480;
    private static final int BYTES = BLOCK * AudioSink.CHANNELS * 2;
    private static final int QUEUED = 4;
    private static final int ALC_HRTF_SOFT = 0x1992;
    private static final int ALC_OUTPUT_LIMITER_SOFT = 0x199A;
    private static final int ALC_CONNECTED = 0x313;
    private static final int AL_DIRECT_CHANNELS_SOFT = 0x1033;

    private static final Object LOCK = new Object();
    private static final Object SINK_LOCK = new Object();
    private static volatile boolean wanted;
    private static volatile boolean unsupported;
    private static volatile AudioSink sink;

    private static volatile long loopDevice;
    private static long outDevice;
    private static long outContext;
    private static boolean outDisconnectExt;
    private static Worker worker;

    private GameAudio() {
    }

    public static void install() {
        Recorder.audioStart = GameAudio::start;
        Recorder.audioStop = GameAudio::stop;
    }

    public static void start(AudioSink target) {
        synchronized (LOCK) {
            synchronized (SINK_LOCK) {
                sink = target;
            }
            if (wanted) return;
            if (unsupported) return;
            wanted = true;
        }
        scheduleSwitch();
    }

    public static void stop() {
        synchronized (LOCK) {
            synchronized (SINK_LOCK) {
                sink = null;
            }
            if (!wanted) return;
            wanted = false;
        }
        scheduleSwitch();
    }

    private static void scheduleSwitch() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (wanted != (loopDevice != 0L) && !(wanted && unsupported)) mc.getSoundManager().reload();
        });
    }

    public static long swapDevice(long real) {
        releaseOutput();
        if (!wanted || unsupported || real == 0L) return real;
        long loop = 0L;
        try {
            if (!ALC10.alcIsExtensionPresent(0L, "ALC_SOFT_loopback")) {
                return giveUp(real, 0L, "OpenAL has no loopback devices");
            }
            if (!ALC10.alcIsExtensionPresent(real, "ALC_EXT_thread_local_context")) {
                return giveUp(real, 0L, "OpenAL has no thread local contexts");
            }
            loop = SOFTLoopback.alcLoopbackOpenDeviceSOFT((ByteBuffer) null);
            if (loop == 0L) return giveUp(real, 0L, "the loopback device did not open");
            if (!SOFTLoopback.alcIsRenderFormatSupportedSOFT(loop, AudioSink.SAMPLE_RATE, SOFTLoopback.ALC_STEREO_SOFT, SOFTLoopback.ALC_SHORT_SOFT)) {
                return giveUp(real, loop, "the loopback device can't render 48 kHz stereo 16 bit");
            }
            long ctx;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer attr = stack.mallocInt(7);
                if (ALC10.alcIsExtensionPresent(real, "ALC_SOFT_HRTF")) attr.put(ALC_HRTF_SOFT).put(ALC10.ALC_FALSE);
                if (ALC10.alcIsExtensionPresent(real, "ALC_SOFT_output_limiter")) attr.put(ALC_OUTPUT_LIMITER_SOFT).put(ALC10.ALC_FALSE);
                attr.put(0).flip();
                ctx = ALC10.alcCreateContext(real, attr);
            }
            if (ctx == 0L) return giveUp(real, loop, "no output context on " + real);
            outDevice = real;
            outContext = ctx;
            outDisconnectExt = ALC10.alcIsExtensionPresent(real, "ALC_EXT_disconnect");
            loopDevice = loop;
            return loop;
        } catch (Throwable e) {
            LOGGER.warn("Recording without sound, the game audio could not be captured", e);
            unsupported = true;
            if (loop != 0L) ALC10.alcCloseDevice(loop);
            return real;
        }
    }

    private static long giveUp(long real, long loop, String why) {
        LOGGER.warn("Recording without sound: {}", why);
        unsupported = true;
        if (loop != 0L) ALC10.alcCloseDevice(loop);
        return real;
    }

    public static long nameDevice(long device) {
        return device != 0L && device == loopDevice ? outDevice : device;
    }

    public static long createContext(long device, IntBuffer attr) {
        if (device == 0L || device != loopDevice) return ALC10.alcCreateContext(device, attr);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int given = attr == null ? 0 : attr.remaining();
            IntBuffer full = stack.mallocInt(given + 7);
            for (int i = 0; attr != null && i + 1 < given; i += 2) {
                int key = attr.get(attr.position() + i);
                if (key == 0) break;
                full.put(key).put(attr.get(attr.position() + i + 1));
            }
            full.put(SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT).put(SOFTLoopback.ALC_STEREO_SOFT);
            full.put(SOFTLoopback.ALC_FORMAT_TYPE_SOFT).put(SOFTLoopback.ALC_SHORT_SOFT);
            full.put(ALC10.ALC_FREQUENCY).put(AudioSink.SAMPLE_RATE);
            full.put(0).flip();
            return ALC10.alcCreateContext(device, full);
        }
    }

    public static void afterInit() {
        if (loopDevice == 0L || worker != null) return;
        worker = new Worker(loopDevice, outContext);
        worker.start();
        LOGGER.info("Game sound goes through the recorder");
    }

    public static void beforeCleanup() {
        releaseOutput();
    }

    public static boolean isLoopback() {
        return loopDevice != 0L;
    }

    public static boolean outputLost() {
        long device = outDevice;
        return device != 0L && outDisconnectExt && ALC11.alcGetInteger(device, ALC_CONNECTED) == 0;
    }

    private static void releaseOutput() {
        Worker w = worker;
        worker = null;
        if (w != null) {
            w.running = false;
            try {
                w.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (outContext != 0L) ALC10.alcDestroyContext(outContext);
        if (outDevice != 0L) ALC10.alcCloseDevice(outDevice);
        outContext = 0L;
        outDevice = 0L;
        loopDevice = 0L;
    }

    private static final class Worker extends Thread {
        private final long loop;
        private final long context;
        private final ByteBuffer pcm = ByteBuffer.allocateDirect(BYTES).order(ByteOrder.LITTLE_ENDIAN);
        private volatile boolean running = true;
        private AudioSink failed;

        Worker(long loop, long context) {
            super("ruhtles-rec-audio");
            this.loop = loop;
            this.context = context;
            setDaemon(true);
            setPriority(Thread.MAX_PRIORITY);
        }

        @Override
        public void run() {
            if (!EXTThreadLocalContext.alcSetThreadContext(context)) {
                LOGGER.warn("Recording without sound, the output context did not take");
                return;
            }
            int source = 0;
            int[] buffers = new int[QUEUED];
            try {
                source = AL10.alGenSources();
                AL10.alGenBuffers(buffers);
                AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                AL10.alSourcei(source, AL_DIRECT_CHANNELS_SOFT, AL10.AL_TRUE);
                AL10.alGetError();
                for (int buffer : buffers) {
                    fill(buffer);
                    AL10.alSourceQueueBuffers(source, buffer);
                }
                AL10.alSourcePlay(source);
                while (running) {
                    int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
                    if (done <= 0) {
                        Thread.sleep(2);
                        continue;
                    }
                    while (done-- > 0) {
                        int buffer = AL10.alSourceUnqueueBuffers(source);
                        fill(buffer);
                        AL10.alSourceQueueBuffers(source, buffer);
                    }
                    if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) AL10.alSourcePlay(source);
                }
            } catch (InterruptedException ignored) {
            } catch (Throwable e) {
                LOGGER.warn("The recorder's audio thread died", e);
            } finally {
                if (source != 0) {
                    AL10.alSourceStop(source);
                    AL10.alSourcei(source, AL10.AL_BUFFER, 0);
                    AL10.alDeleteSources(source);
                }
                AL10.alDeleteBuffers(buffers);
                EXTThreadLocalContext.alcSetThreadContext(0L);
            }
        }

        private void fill(int buffer) {
            pcm.clear();
            SOFTLoopback.alcRenderSamplesSOFT(loop, pcm, BLOCK);
            pcm.limit(BYTES);
            AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16, pcm, AudioSink.SAMPLE_RATE);
            if (sink == null) return;
            synchronized (SINK_LOCK) {
                AudioSink target = sink;
                if (target == null || target == failed) return;
                try {
                    pcm.position(0).limit(BYTES);
                    target.write(pcm, BLOCK);
                } catch (Throwable e) {
                    failed = target;
                    LOGGER.warn("The recorder refused the game sound, recording goes on without it", e);
                }
            }
        }
    }
}
