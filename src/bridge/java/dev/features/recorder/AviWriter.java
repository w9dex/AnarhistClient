package dev.features.recorder;

import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

final class AviWriter implements AutoCloseable {
    static long segmentLimit = 1_000_000_000L;
    private static final int SUPER_ENTRIES = 256;
    private static final int KEYFRAME = 0x10;

    private static final int VIDEO = 0;
    private static final int AUDIO = 1;

    private final FileChannel channel;
    private final ByteBuffer out = ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.LITTLE_ENDIAN);
    private final ByteBuffer patch = ByteBuffer.allocate(SUPER_ENTRIES * 16 + 16).order(ByteOrder.LITTLE_ENDIAN);
    private long flushed;

    private final int width;
    private final int height;
    private final int fps;
    private final boolean audio;

    private long avihData;
    private final long[] strhData = new long[2];
    private final long[] indxData = new long[2];
    private long dmlhData;

    private boolean firstSegment = true;
    private long riffStart;
    private long moviStart;
    private final IntList[] segOffsets = {new IntList(), new IntList()};
    private final IntList[] segSizes = {new IntList(), new IntList()};
    private long segAudioSamples;
    private final IntList idx1 = new IntList();

    private final long[][] superOffset = new long[2][SUPER_ENTRIES];
    private final int[][] superSize = new int[2][SUPER_ENTRIES];
    private final int[][] superDuration = new int[2][SUPER_ENTRIES];
    private final int[] superCount = new int[2];

    private long videoFrames;
    private long audioSamples;
    private long firstRiffFrames;
    private final int[] maxChunk = new int[2];

    private int lastOffset = -1;
    private int lastSize;
    private long lastIdx1Offset;
    private long lastCopy;
    private int lastCopyCap;
    private int lastCopyLen;

    AviWriter(Path file, int width, int height, int fps, boolean audio) throws IOException {
        this.channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.audio = audio;
        writeHeader();
    }

    long position() {
        return flushed + out.position();
    }

    long videoFrames() {
        return videoFrames;
    }

    boolean hasVideo() {
        return lastCopyLen > 0;
    }

    private void writeHeader() throws IOException {
        int streams = audio ? 2 : 1;
        riffStart = position();
        fourcc("RIFF");
        out.putInt(0);
        fourcc("AVI ");

        long hdrl = beginList("hdrl");
        fourcc("avih");
        out.putInt(56);
        avihData = position();
        out.putInt(1_000_000 / fps);
        out.putInt(0);
        out.putInt(0);
        out.putInt(0x10 | 0x20 | 0x100 | 0x800);
        out.putInt(0);
        out.putInt(0);
        out.putInt(streams);
        out.putInt(0);
        out.putInt(width);
        out.putInt(height);
        zeros(16);

        long strl = beginList("strl");
        fourcc("strh");
        out.putInt(56);
        strhData[VIDEO] = position();
        fourcc("vids");
        fourcc("MJPG");
        out.putInt(0);
        out.putInt(0);
        out.putInt(0);
        out.putInt(1);
        out.putInt(fps);
        out.putInt(0);
        out.putInt(0);
        out.putInt(0);
        out.putInt(-1);
        out.putInt(0);
        out.putShort((short) 0);
        out.putShort((short) 0);
        out.putShort((short) width);
        out.putShort((short) height);
        fourcc("strf");
        out.putInt(40);
        out.putInt(40);
        out.putInt(width);
        out.putInt(height);
        out.putShort((short) 1);
        out.putShort((short) 24);
        fourcc("MJPG");
        out.putInt(width * height * 3);
        zeros(16);
        indxData[VIDEO] = superIndex("00dc");
        endList(strl);

        if (audio) {
            strl = beginList("strl");
            fourcc("strh");
            out.putInt(56);
            strhData[AUDIO] = position();
            fourcc("auds");
            out.putInt(0);
            out.putInt(0);
            out.putInt(0);
            out.putInt(0);
            out.putInt(AudioSink.CHANNELS * 2);
            out.putInt(AudioSink.SAMPLE_RATE * AudioSink.CHANNELS * 2);
            out.putInt(0);
            out.putInt(0);
            out.putInt(0);
            out.putInt(-1);
            out.putInt(AudioSink.CHANNELS * 2);
            zeros(8);
            fourcc("strf");
            out.putInt(18);
            out.putShort((short) 1);
            out.putShort((short) AudioSink.CHANNELS);
            out.putInt(AudioSink.SAMPLE_RATE);
            out.putInt(AudioSink.SAMPLE_RATE * AudioSink.CHANNELS * 2);
            out.putShort((short) (AudioSink.CHANNELS * 2));
            out.putShort((short) 16);
            out.putShort((short) 0);
            indxData[AUDIO] = superIndex("01wb");
            endList(strl);
        }

        long odml = beginList("odml");
        fourcc("dmlh");
        out.putInt(248);
        dmlhData = position();
        zeros(248);
        endList(odml);
        endList(hdrl);

        moviStart = beginList("movi");
    }

    private long superIndex(String chunkId) throws IOException {
        int size = 24 + SUPER_ENTRIES * 16;
        need(8 + size);
        fourcc("indx");
        out.putInt(size);
        long data = position();
        out.putShort((short) 4);
        out.put((byte) 0);
        out.put((byte) 0);
        out.putInt(0);
        fourcc(chunkId);
        zeros(12 + SUPER_ENTRIES * 16);
        return data;
    }

    void writeVideo(long address, int length) throws IOException {
        room(length);
        long chunk = position();
        chunkHeader("00dc", length);
        bytes(address, length);
        pad(length);
        lastOffset = (int) (chunk + 8 - moviStart);
        lastSize = length;
        lastIdx1Offset = chunk - (moviStart + 8);
        addVideoEntry();
        if (address != lastCopy) {
            if (length > lastCopyCap) {
                lastCopy = MemoryUtil.nmemRealloc(lastCopy, length);
                if (lastCopy == 0L) throw new IOException("Out of memory");
                lastCopyCap = length;
            }
            MemoryUtil.memCopy(address, lastCopy, length);
        }
        lastCopyLen = length;
        maxChunk[VIDEO] = Math.max(maxChunk[VIDEO], length);
    }

    void repeatVideo() throws IOException {
        if (lastCopyLen == 0) return;
        room(0);
        if (lastOffset < 0) {
            writeVideo(lastCopy, lastCopyLen);
            return;
        }
        addVideoEntry();
    }

    private void addVideoEntry() {
        segOffsets[VIDEO].add(lastOffset);
        segSizes[VIDEO].add(lastSize);
        if (firstSegment) idx1Entry("00dc", lastIdx1Offset, lastSize);
        videoFrames++;
    }

    void writeAudio(byte[] data, int length) throws IOException {
        if (!audio || length <= 0) return;
        room(length);
        long chunk = position();
        chunkHeader("01wb", length);
        int at = 0;
        while (at < length) {
            if (!out.hasRemaining()) flush();
            int n = Math.min(out.remaining(), length - at);
            out.put(data, at, n);
            at += n;
        }
        pad(length);
        segOffsets[AUDIO].add((int) (chunk + 8 - moviStart));
        segSizes[AUDIO].add(length);
        if (firstSegment) idx1Entry("01wb", chunk - (moviStart + 8), length);
        int samples = length / (AudioSink.CHANNELS * 2);
        segAudioSamples += samples;
        audioSamples += samples;
        maxChunk[AUDIO] = Math.max(maxChunk[AUDIO], length);
    }

    private void room(int length) throws IOException {
        long index = 32 + 8L * segOffsets[VIDEO].size + 32 + 8L * segOffsets[AUDIO].size + 16;
        if (firstSegment) index += 8 + 16L * (idx1.size / 4 + 1);
        long projected = position() + 8 + length + 1 + index;
        if (projected - riffStart > segmentLimit && segOffsets[VIDEO].size + segOffsets[AUDIO].size > 0) {
            closeSegment();
            riffStart = position();
            need(24);
            fourcc("RIFF");
            out.putInt(0);
            fourcc("AVIX");
            moviStart = beginList("movi");
        }
    }

    private void closeSegment() throws IOException {
        standardIndex(VIDEO, "ix00", "00dc", segOffsets[VIDEO].size);
        if (audio && segOffsets[AUDIO].size > 0) standardIndex(AUDIO, "ix01", "01wb", segAudioSamples);
        patchInt(moviStart + 4, (int) (position() - moviStart - 8));
        if (firstSegment) {
            need(8);
            fourcc("idx1");
            out.putInt(idx1.size * 4);
            for (int i = 0; i < idx1.size; i++) {
                need(4);
                out.putInt(idx1.data[i]);
            }
            firstRiffFrames = videoFrames;
            firstSegment = false;
        }
        patchInt(riffStart + 4, (int) (position() - riffStart - 8));
        for (int s = 0; s < 2; s++) {
            segOffsets[s].size = 0;
            segSizes[s].size = 0;
        }
        segAudioSamples = 0;
        lastOffset = -1;
    }

    private void standardIndex(int stream, String fcc, String chunkId, long duration) throws IOException {
        int n = segOffsets[stream].size;
        if (superCount[stream] >= SUPER_ENTRIES) throw new IOException("The recording is too large");
        long start = position();
        need(32);
        fourcc(fcc);
        out.putInt(24 + 8 * n);
        out.putShort((short) 2);
        out.put((byte) 0);
        out.put((byte) 1);
        out.putInt(n);
        fourcc(chunkId);
        out.putLong(moviStart);
        out.putInt(0);
        int[] offsets = segOffsets[stream].data;
        int[] sizes = segSizes[stream].data;
        for (int i = 0; i < n; i++) {
            need(8);
            out.putInt(offsets[i]);
            out.putInt(sizes[i]);
        }
        int k = superCount[stream]++;
        superOffset[stream][k] = start;
        superSize[stream][k] = 32 + 8 * n;
        superDuration[stream][k] = (int) duration;
    }

    void finish(float seconds) throws IOException {
        closeSegment();
        flush();
        long total = position();
        patchInt(avihData + 4, (int) Math.min(Integer.MAX_VALUE, seconds > 0 ? (long) (total / seconds) : 0));
        patchInt(avihData + 16, (int) firstRiffFrames);
        patchInt(avihData + 28, Math.max(maxChunk[VIDEO], maxChunk[AUDIO]) + 8);
        patchInt(strhData[VIDEO] + 32, (int) videoFrames);
        patchInt(strhData[VIDEO] + 36, maxChunk[VIDEO]);
        if (audio) {
            patchInt(strhData[AUDIO] + 32, (int) audioSamples);
            patchInt(strhData[AUDIO] + 36, maxChunk[AUDIO]);
        }
        patchInt(dmlhData, (int) videoFrames);
        for (int s = 0; s < (audio ? 2 : 1); s++) {
            patchInt(indxData[s] + 4, superCount[s]);
            patch.clear();
            for (int i = 0; i < superCount[s]; i++) {
                patch.putLong(superOffset[s][i]);
                patch.putInt(superSize[s][i]);
                patch.putInt(superDuration[s][i]);
            }
            patch.flip();
            writeAt(patch, indxData[s] + 24);
        }
        channel.force(false);
    }

    @Override
    public void close() throws IOException {
        if (lastCopy != 0L) {
            MemoryUtil.nmemFree(lastCopy);
            lastCopy = 0L;
        }
        channel.close();
    }

    private long beginList(String type) throws IOException {
        need(12);
        long start = position();
        fourcc("LIST");
        out.putInt(0);
        fourcc(type);
        return start;
    }

    private void endList(long start) throws IOException {
        patchInt(start + 4, (int) (position() - start - 8));
    }

    private void chunkHeader(String fcc, int length) throws IOException {
        need(8);
        fourcc(fcc);
        out.putInt(length);
    }

    private void pad(int length) throws IOException {
        if ((length & 1) != 0) {
            need(1);
            out.put((byte) 0);
        }
    }

    private void idx1Entry(String fcc, long offset, int size) {
        idx1.add(fcc(fcc));
        idx1.add(KEYFRAME);
        idx1.add((int) offset);
        idx1.add(size);
    }

    private void fourcc(String fcc) {
        out.putInt(fcc(fcc));
    }

    private static int fcc(String fcc) {
        return fcc.charAt(0) | fcc.charAt(1) << 8 | fcc.charAt(2) << 16 | fcc.charAt(3) << 24;
    }

    private void zeros(int count) throws IOException {
        for (int i = 0; i < count; i++) {
            need(1);
            out.put((byte) 0);
        }
    }

    private void bytes(long address, int length) throws IOException {
        if (length > out.remaining()) flush();
        if (length > out.capacity()) {
            ByteBuffer direct = MemoryUtil.memByteBuffer(address, length);
            writeAt(direct, flushed);
            flushed += length;
            return;
        }
        MemoryUtil.memCopy(address, MemoryUtil.memAddress(out), length);
        out.position(out.position() + length);
    }

    private void need(int bytes) throws IOException {
        if (out.remaining() < bytes) flush();
    }

    private void flush() throws IOException {
        out.flip();
        int length = out.remaining();
        writeAt(out, flushed);
        flushed += length;
        out.clear();
    }

    private void patchInt(long at, int value) throws IOException {
        if (at >= flushed) {
            out.putInt((int) (at - flushed), value);
            return;
        }
        patch.clear();
        patch.putInt(value);
        patch.flip();
        writeAt(patch, at);
    }

    private void writeAt(ByteBuffer buffer, long at) throws IOException {
        long position = at;
        while (buffer.hasRemaining()) position += channel.write(buffer, position);
    }

    static final class IntList {
        int[] data = new int[1024];
        int size;

        void add(int value) {
            if (size == data.length) data = Arrays.copyOf(data, size * 2);
            data[size++] = value;
        }
    }
}
