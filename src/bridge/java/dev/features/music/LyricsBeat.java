package dev.features.music;

final class LyricsBeat {
    private final float[] levels = new float[AudioMeter.BANDS];
    private int lastWord = -1;
    private float onset;
    private float kick;

    float update(float delta, int line, int word, boolean singing) {
        int key = line < 0 ? -1 : line * 1000 + word;
        if (key != lastWord) {
            lastWord = key;
            if (key >= 0 && singing) onset = 1;
        }
        onset *= (float) Math.exp(-delta * 9);
        float heard = MusicPlayer.get().active() ? MusicPlayer.get().levels(levels) : 0;
        float rate = heard > kick ? 40 : 7;
        kick += (heard - kick) * (1 - (float) Math.exp(-delta * rate));
        return Math.max(kick, onset * 0.7f);
    }
}
