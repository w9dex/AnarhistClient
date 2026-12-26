package dev.optimization;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

public final class Workers {
    private static final int CORES = Runtime.getRuntime().availableProcessors();
    private static final int MIN_CORES = 6;
    private static final int SPINS = 256;
    public static final int COUNT = CORES >= MIN_CORES ? Math.min(8, CORES - 2) : 1;
    private static final AtomicInteger NUMBER = new AtomicInteger();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(COUNT, task -> {
        Thread thread = new Thread(task, "ruhtles worker " + NUMBER.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private Workers() {
    }

    public static Throwable run(int blocks, IntConsumer block) {
        AtomicInteger next = new AtomicInteger();
        AtomicInteger done = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread caller = Thread.currentThread();
        Runnable worker = () -> {
            for (int index = next.getAndIncrement(); index < blocks; index = next.getAndIncrement()) {
                try {
                    block.accept(index);
                } catch (Throwable failure) {
                    error.compareAndSet(null, failure);
                } finally {
                    // The last block out wakes the caller directly, so the wait below costs nothing once it is over.
                    if (done.incrementAndGet() == blocks) LockSupport.unpark(caller);
                }
            }
        };
        for (int helper = Math.min(COUNT, blocks - 1); helper > 0; helper--) {
            try {
                POOL.execute(worker);
            } catch (RejectedExecutionException e) {
                break;
            }
        }
        // The caller takes blocks too and only stops once every block is claimed, so what is left to wait for is the
        // handful still in flight on the helpers.
        worker.run();
        for (int spin = 0; done.get() < blocks; spin++) {
            // A short spin covers the usual case; after that the thread sleeps until unparked rather than waking on a
            // timer, which on Windows rounds up to whole milliseconds and would cost the frame it is trying to save.
            if (spin < SPINS) Thread.onSpinWait();
            else LockSupport.park();
        }
        return error.get();
    }
}
