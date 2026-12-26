package dev.features.characters;

import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class CharacterAssets {
    private static final int RANGE_SIZE = 8 * 1024;
    private static final int RANGE_WORKERS = 4;
    private static final ExecutorService RANGES = Executors.newFixedThreadPool(RANGE_WORKERS, task -> {
        Thread thread = new Thread(task, "ruhtles-character-range");
        thread.setDaemon(true);
        return thread;
    });

    private final String server;
    private final String token;
    private volatile long lastInterruptedTransfer;

    CharacterAssets(String server, String token) {
        this.server = server;
        this.token = token;
    }

    byte[] fetch(String path) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transfer(path, out, new Characters.Download());
        return out.toByteArray();
    }

    void transfer(String path, OutputStream out, Characters.Download download) throws IOException {
        if (download.cancelled.get()) return;
        HttpURLConnection first = connection(path);
        long interrupted = lastInterruptedTransfer;
        boolean preferRanges = interrupted != 0 && System.nanoTime() - interrupted < TimeUnit.MINUTES.toNanos(5);
        if (preferRanges) first.setRequestProperty("Range", "bytes=0-" + (RANGE_SIZE - 1));

        @Nullable String etag;
        long total;
        boolean resumable;
        try {
            int status = first.getResponseCode();
            if (status != 200 && !(preferRanges && status == 206)) throw new IOException("HTTP " + status);
            long length = first.getContentLengthLong();
            total = status == 206 ? rangeTotal(first, length) : length;
            etag = first.getHeaderField("ETag");
            resumable = status == 206 || "bytes".equalsIgnoreCase(first.getHeaderField("Accept-Ranges"));
            if (total >= 0) download.total = total;

            try (InputStream in = first.getInputStream()) {
                byte[] buffer = new byte[64 * 1024];
                while (!download.cancelled.get() && (length < 0 || download.done < length)) {
                    int limit = length < 0 ? buffer.length : (int) Math.min(buffer.length, length - download.done);
                    int read;
                    try {
                        read = in.read(buffer, 0, limit);
                        if (read < 0 && length >= 0) throw new EOFException("Incomplete asset");
                    } catch (IOException e) {
                        if (total < 0 || !resumable) throw e;
                        lastInterruptedTransfer = System.nanoTime();
                        break;
                    }
                    if (read < 0) return;
                    out.write(buffer, 0, read);
                    download.done += read;
                }
            }
        } finally {
            first.disconnect();
        }
        if (download.done < total) transferRanges(path, out, download, total, etag);
    }

    private void transferRanges(String path, OutputStream out, Characters.Download download, long total, @Nullable String etag) throws IOException {
        while (!download.cancelled.get() && download.done < total) {
            List<Future<byte[]>> batch = new ArrayList<>(RANGE_WORKERS);
            try {
                for (long start = download.done; start < total && batch.size() < RANGE_WORKERS; start += RANGE_SIZE) {
                    long offset = start;
                    long end = Math.min(offset + RANGE_SIZE, total) - 1;
                    batch.add(RANGES.submit(() -> fetchRange(path, offset, end, total, etag)));
                }
                for (Future<byte[]> future : batch) {
                    if (download.cancelled.get()) return;
                    byte[] bytes = future.get();
                    if (download.cancelled.get()) return;
                    out.write(bytes);
                    download.done += bytes.length;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Asset download interrupted", e);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof IOException cause) throw cause;
                throw new IOException("Could not resume asset download", e.getCause());
            } finally {
                for (Future<byte[]> future : batch) future.cancel(true);
            }
        }
    }

    private byte[] fetchRange(String path, long start, long end, long total, @Nullable String etag) throws IOException {
        HttpURLConnection connection = connection(path);
        String range = start + "-" + end;
        connection.setRequestProperty("Range", "bytes=" + range);
        if (etag != null) connection.setRequestProperty("If-Range", etag);
        try {
            if (connection.getResponseCode() != 206 || !("bytes " + range + "/" + total).equals(connection.getHeaderField("Content-Range"))) {
                throw new IOException("Unexpected range response for " + path);
            }
            try (InputStream in = connection.getInputStream()) {
                int length = (int) (end - start + 1);
                byte[] bytes = in.readNBytes(length);
                if (bytes.length != length) throw new EOFException("Incomplete range for " + path);
                return bytes;
            }
        } catch (IOException | RuntimeException e) {
            connection.disconnect();
            throw e;
        }
    }

    private static long rangeTotal(HttpURLConnection connection, long length) throws IOException {
        String range = connection.getHeaderField("Content-Range");
        String prefix = "bytes 0-" + (length - 1) + "/";
        if (range == null || length <= 0 || length > RANGE_SIZE || !range.startsWith(prefix)) {
            throw new IOException("Invalid initial asset range");
        }
        try {
            long total = Long.parseLong(range.substring(prefix.length()));
            if (length == Math.min(RANGE_SIZE, total)) return total;
        } catch (NumberFormatException ignored) {
        }
        throw new IOException("Invalid asset size");
    }

    private HttpURLConnection connection(String path) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(server + path).toURL().openConnection();
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(6_000);
        connection.setRequestProperty("X-Ruhtles", token);
        connection.setRequestProperty("User-Agent", "ruhtles");
        return connection;
    }
}
