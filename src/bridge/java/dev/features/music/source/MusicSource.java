package dev.features.music.source;

import dev.features.music.MusicLibrary.Track;

import java.io.IOException;
import java.util.List;

public interface MusicSource {
    String id();

    String name();

    boolean available();

    List<Track> search(String query) throws IOException;

    Stream stream(Track track) throws IOException;

    enum Kind { FILE, HLS, PAGE }

    record Stream(String url, Kind kind) {
    }
}
