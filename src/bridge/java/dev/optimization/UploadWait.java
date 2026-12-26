package dev.optimization;

import java.util.concurrent.locks.LockSupport;

public final class UploadWait {
    private static final long PARK_NANOS = 100_000L;

    private UploadWait() {
    }

    public static void pause() {
        LockSupport.parkNanos(PARK_NANOS);
    }
}
