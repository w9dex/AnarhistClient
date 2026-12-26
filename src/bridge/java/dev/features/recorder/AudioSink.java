package dev.features.recorder;

import java.nio.ByteBuffer;

public interface AudioSink {
    int SAMPLE_RATE = 48000;
    int CHANNELS = 2;

    void write(ByteBuffer pcm, int frames);
}
