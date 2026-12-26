package dev.features.recorder;

import org.lwjgl.system.MemoryUtil;

final class Frame {
    final long pixels;
    long jpeg;
    int jpegCap;
    int jpegLength;

    long ticket;
    long videoIndex;
    boolean failed;

    Frame(int width, int height) {
        long pixelBytes = (long) width * height * 4;
        pixels = MemoryUtil.nmemAllocChecked(pixelBytes);
        jpegCap = Math.max(64 * 1024, width * height);
        jpeg = MemoryUtil.nmemAllocChecked(jpegCap);
    }

    void free() {
        MemoryUtil.nmemFree(pixels);
        MemoryUtil.nmemFree(jpeg);
        jpeg = 0L;
    }
}
