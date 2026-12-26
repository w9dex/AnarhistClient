package dev.optimization;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.TreeMap;

public final class BestCores {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/cores");
    private static final int RELATION_CACHE = 2;
    private static final int LAST_LEVEL_CACHE = 3;
    private static final int CACHE_LEVEL = 8;
    private static final int CACHE_SIZE = 12;
    private static final int CACHE_MASK = 40;
    private static final int CACHE_GROUP = 48;
    private static final int CPU_SET_LOGICAL = 14;
    private static final int CPU_SET_EFFICIENCY = 18;
    private static final int CPU_SET_GROUP = 12;

    private interface Kernel32 extends Library {
        Pointer GetCurrentThread();

        Pointer GetCurrentProcess();

        long SetThreadAffinityMask(Pointer thread, long mask);

        boolean GetProcessAffinityMask(Pointer process, LongByReference processMask, LongByReference systemMask);

        boolean GetLogicalProcessorInformationEx(int relation, Pointer buffer, IntByReference length);

        boolean GetSystemCpuSetInformation(Pointer info, int length, IntByReference returned, Pointer process, int flags);
    }

    private static Kernel32 kernel;
    private static long all;
    private static long best;
    private static boolean pinned;

    static {
        try {
            if (Platform.isWindows()) {
                kernel = Native.load("kernel32", Kernel32.class);
                LongByReference process = new LongByReference();
                LongByReference system = new LongByReference();
                if (kernel.GetProcessAffinityMask(kernel.GetCurrentProcess(), process, system)) {
                    all = process.getValue();
                    best = biggestCache();
                    if (best == 0) best = fastestCores();
                    best &= all;
                    if (best == all) best = 0;
                }
            }
        } catch (Throwable e) {
            LOGGER.warn("Could not read the CPU layout", e);
            best = 0;
        }
        LOGGER.info("Best cores: {}", best == 0 ? "all cores are alike" : Long.toBinaryString(best));
    }

    private BestCores() {
    }

    public static boolean available() {
        return best != 0;
    }

    public static void renderThread(boolean pin) {
        if (pin == pinned || best == 0) return;
        kernel.SetThreadAffinityMask(kernel.GetCurrentThread(), pin ? best : all);
        pinned = pin;
    }

    private static long biggestCache() {
        IntByReference length = new IntByReference();
        kernel.GetLogicalProcessorInformationEx(RELATION_CACHE, null, length);
        if (length.getValue() <= 0) return 0;
        Memory buffer = new Memory(length.getValue());
        if (!kernel.GetLogicalProcessorInformationEx(RELATION_CACHE, buffer, length)) return 0;
        TreeMap<Long, Long> bySize = new TreeMap<>();
        for (long at = 0; at < length.getValue(); at += buffer.getInt(at + 4)) {
            if (buffer.getByte(at + CACHE_LEVEL) != LAST_LEVEL_CACHE || buffer.getShort(at + CACHE_GROUP) != 0) continue;
            bySize.merge(buffer.getInt(at + CACHE_SIZE) & 0xFFFFFFFFL, buffer.getLong(at + CACHE_MASK), (a, b) -> a | b);
        }
        return bySize.size() > 1 ? bySize.lastEntry().getValue() : 0;
    }

    private static long fastestCores() {
        IntByReference needed = new IntByReference();
        kernel.GetSystemCpuSetInformation(null, 0, needed, kernel.GetCurrentProcess(), 0);
        if (needed.getValue() <= 0) return 0;
        Memory buffer = new Memory(needed.getValue());
        if (!kernel.GetSystemCpuSetInformation(buffer, needed.getValue(), needed, kernel.GetCurrentProcess(), 0)) return 0;
        int top = -1;
        long mask = 0;
        boolean mixed = false;
        for (long at = 0; at < needed.getValue(); at += buffer.getInt(at)) {
            if (buffer.getShort(at + CPU_SET_GROUP) != 0) continue;
            int efficiency = buffer.getByte(at + CPU_SET_EFFICIENCY) & 0xFF;
            long bit = 1L << (buffer.getByte(at + CPU_SET_LOGICAL) & 0x3F);
            if (top >= 0 && efficiency != top) mixed = true;
            if (efficiency > top) {
                top = efficiency;
                mask = bit;
            } else if (efficiency == top) {
                mask |= bit;
            }
        }
        return mixed ? mask : 0;
    }
}
