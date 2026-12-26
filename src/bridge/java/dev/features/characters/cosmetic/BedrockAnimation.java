package dev.features.characters.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BedrockAnimation {
    public final String name;
    public final boolean loop;
    public final float length;
    private final Map<String, Track[]> bones = new HashMap<>();

    private record Key(float time, float[] pre, float[] post, boolean smooth, boolean easeInOut) {
    }

    private static final class Track {
        final List<Key> keys = new ArrayList<>();
    }

    private BedrockAnimation(String name, boolean loop, float length) {
        this.name = name;
        this.loop = loop;
        this.length = length;
    }

    public static String shortName(String name) {
        int dot = name.lastIndexOf('.');
        return (dot >= 0 ? name.substring(dot + 1) : name).toLowerCase(Locale.ROOT);
    }

    public static BedrockAnimation parse(String name, JsonObject json) {
        boolean loop = json.has("loop") && json.get("loop").isJsonPrimitive() && json.get("loop").getAsJsonPrimitive().isBoolean() && json.get("loop").getAsBoolean();
        float declared = json.has("animation_length") ? json.get("animation_length").getAsFloat() : 0;
        Map<String, Track[]> parsed = new HashMap<>();
        float last = 0;
        if (json.has("bones")) {
            for (Map.Entry<String, JsonElement> bone : json.getAsJsonObject("bones").entrySet()) {
                Track[] tracks = new Track[3];
                JsonObject channels = bone.getValue().getAsJsonObject();
                String[] names = { "rotation", "position", "scale" };
                for (int c = 0; c < 3; c++) {
                    if (!channels.has(names[c])) continue;
                    Track track = track(channels.get(names[c]), c);
                    if (track.keys.isEmpty()) continue;
                    tracks[c] = track;
                    last = Math.max(last, track.keys.getLast().time);
                }
                parsed.put(bone.getKey(), tracks);
            }
        }
        BedrockAnimation animation = new BedrockAnimation(shortName(name), loop, declared > 0 ? declared : last);
        animation.bones.putAll(parsed);
        return animation;
    }

    private static Track track(JsonElement element, int channel) {
        Track track = new Track();
        if (element.isJsonObject() && !isValue(element.getAsJsonObject())) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                float time;
                try {
                    time = Float.parseFloat(entry.getKey());
                } catch (NumberFormatException e) {
                    continue;
                }
                Key key = key(time, entry.getValue(), channel);
                if (key != null) track.keys.add(key);
            }
            track.keys.sort((a, b) -> Float.compare(a.time, b.time));
        } else {
            Key key = key(0, element, channel);
            if (key != null) track.keys.add(key);
        }
        return track;
    }

    private static boolean isValue(JsonObject object) {
        return object.has("vector") || object.has("pre") || object.has("post");
    }

    private static @Nullable Key key(float time, JsonElement value, int channel) {
        if (value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            boolean smooth = object.has("lerp_mode") && "catmullrom".equals(object.get("lerp_mode").getAsString());
            boolean ease = object.has("easing") && object.get("easing").getAsString().toLowerCase(Locale.ROOT).contains("inout");
            if (object.has("vector")) {
                float[] v = values(object.get("vector"), channel);
                return v == null ? null : new Key(time, v, v, smooth, ease);
            }
            float[] post = object.has("post") ? values(object.get("post"), channel) : null;
            float[] pre = object.has("pre") ? values(object.get("pre"), channel) : post;
            if (post == null) post = pre;
            return pre == null ? null : new Key(time, pre, post, smooth, ease);
        }
        float[] v = values(value, channel);
        return v == null ? null : new Key(time, v, v, false, false);
    }

    private static float @Nullable [] values(JsonElement element, int channel) {
        float[] v;
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            if (array.isEmpty()) return null;
            v = new float[3];
            for (int i = 0; i < 3; i++) v[i] = number(array.get(Math.min(i, array.size() - 1)));
        } else if (element.isJsonPrimitive()) {
            float f = number(element);
            v = new float[] { f, f, f };
        } else {
            return null;
        }
        return switch (channel) {
            case 0 -> new float[] { (float) Math.toRadians(-v[0]), (float) Math.toRadians(-v[1]), (float) Math.toRadians(v[2]) };
            case 1 -> new float[] { -v[0], v[1], v[2] };
            default -> v;
        };
    }

    private static float number(JsonElement element) {
        try {
            return element.getAsFloat();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public float localTime(float seconds) {
        if (length <= 0) return 0;
        return loop ? seconds % length : Math.min(seconds, length);
    }

    public void apply(float time, float weight, Map<String, float[]> out) {
        for (Map.Entry<String, Track[]> bone : bones.entrySet()) {
            float[] pose = out.computeIfAbsent(bone.getKey(), k -> Pose.identity());
            Track[] tracks = bone.getValue();
            for (int c = 0; c < 3; c++) {
                if (tracks[c] == null) continue;
                float[] v = sample(tracks[c], time);
                for (int i = 0; i < 3; i++) {
                    if (c == 2) pose[6 + i] *= 1 + (v[i] - 1) * weight;
                    else pose[c * 3 + i] += v[i] * weight;
                }
            }
        }
    }

    private static float[] sample(Track track, float time) {
        List<Key> keys = track.keys;
        if (keys.size() == 1 || time <= keys.getFirst().time) return keys.getFirst().pre;
        if (time >= keys.getLast().time) return keys.getLast().post;
        int next = 1;
        while (next < keys.size() - 1 && keys.get(next).time < time) next++;
        Key a = keys.get(next - 1);
        Key b = keys.get(next);
        float span = b.time - a.time;
        float t = span <= 0 ? 1 : (time - a.time) / span;
        if (b.easeInOut) t = t < 0.5f ? 2 * t * t : 1 - (float) Math.pow(-2 * t + 2, 2) / 2;
        float[] out = new float[3];
        if (a.smooth || b.smooth) {
            float[] before = next >= 2 ? keys.get(next - 2).post : a.post;
            float[] after = next + 1 < keys.size() ? keys.get(next + 1).pre : b.pre;
            for (int i = 0; i < 3; i++) out[i] = catmullRom(before[i], a.post[i], b.pre[i], after[i], t);
        } else {
            for (int i = 0; i < 3; i++) out[i] = a.post[i] + (b.pre[i] - a.post[i]) * t;
        }
        return out;
    }

    private static float catmullRom(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    public static final class Pose {
        private Pose() {
        }

        public static float[] identity() {
            return new float[] { 0, 0, 0, 0, 0, 0, 1, 1, 1 };
        }
    }
}
