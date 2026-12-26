package dev.game.rotation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.boot.Ruhtles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class RotationProfile {
    public static final int MAX_SEGMENTS = 10;
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/rotation");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final RotationProfile INSTANCE = new RotationProfile();

    public enum Easing {
        LINEAR("Linear"), SINE_IN("Sine In"), SINE_OUT("Sine Out"), SINE_IN_OUT("Sine In Out"),
        QUAD_OUT("Quad Out"), CUBIC_IN("Cubic In"), CUBIC_OUT("Cubic Out"), CUBIC_IN_OUT("Cubic In Out"),
        QUART_OUT("Quart Out"), EXPO_OUT("Expo Out"), CIRC_OUT("Circ Out"),
        BACK_IN("Back In"), BACK_OUT("Back Out"), BACK_IN_OUT("Back In Out"),
        ELASTIC_OUT("Elastic Out"), BOUNCE_OUT("Bounce Out");

        public final String label;

        Easing(String label) {
            this.label = label;
        }

        public float apply(float t) {
            t = Mth.clamp(t, 0, 1);
            final float c1 = 1.70158f;
            final float c2 = c1 * 1.525f;
            final float c3 = c1 + 1;
            return switch (this) {
                case LINEAR -> t;
                case SINE_IN -> 1 - (float) Math.cos(t * Math.PI / 2);
                case SINE_OUT -> (float) Math.sin(t * Math.PI / 2);
                case SINE_IN_OUT -> -((float) Math.cos(Math.PI * t) - 1) / 2;
                case QUAD_OUT -> 1 - (1 - t) * (1 - t);
                case CUBIC_IN -> t * t * t;
                case CUBIC_OUT -> 1 - (float) Math.pow(1 - t, 3);
                case CUBIC_IN_OUT -> t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
                case QUART_OUT -> 1 - (float) Math.pow(1 - t, 4);
                case EXPO_OUT -> t >= 1 ? 1 : 1 - (float) Math.pow(2, -10 * t);
                case CIRC_OUT -> (float) Math.sqrt(1 - Math.pow(t - 1, 2));
                case BACK_IN -> c3 * t * t * t - c1 * t * t;
                case BACK_OUT -> 1 + c3 * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2);
                case BACK_IN_OUT -> t < 0.5f
                    ? (float) (Math.pow(2 * t, 2) * ((c2 + 1) * 2 * t - c2)) / 2
                    : (float) (Math.pow(2 * t - 2, 2) * ((c2 + 1) * (t * 2 - 2) + c2) + 2) / 2;
                case ELASTIC_OUT -> t <= 0 ? 0 : t >= 1 ? 1
                    : (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1);
                case BOUNCE_OUT -> bounce(t);
            };
        }

        private static float bounce(float t) {
            float n1 = 7.5625f;
            float d1 = 2.75f;
            if (t < 1 / d1) return n1 * t * t;
            if (t < 2 / d1) return n1 * (t -= 1.5f / d1) * t + 0.75f;
            if (t < 2.5 / d1) return n1 * (t -= 2.25f / d1) * t + 0.9375f;
            return n1 * (t -= 2.625f / d1) * t + 0.984375f;
        }

        public Easing next(int step) {
            Easing[] all = values();
            return all[Math.floorMod(ordinal() + step, all.length)];
        }
    }

    public static final class Point {
        public float time;
        public float value;

        public Point(float time, float value) {
            this.time = time;
            this.value = value;
        }
    }

    private final List<Point> points = new ArrayList<>();
    private final List<Easing> easings = new ArrayList<>();
    public float duration = 150;
    public float distanceScale = 0.6f;
    public float tracking = 0.8f;
    public float jitterStatic = 0.35f;
    public float jitterDynamic = 0.12f;
    private boolean loaded;

    private RotationProfile() {
        defaults();
    }

    public static RotationProfile get() {
        INSTANCE.load();
        return INSTANCE;
    }

    public synchronized void defaults() {
        points.clear();
        easings.clear();
        points.add(new Point(0, 0));
        points.add(new Point(0.55f, 0.82f));
        points.add(new Point(1, 1));
        easings.add(Easing.CUBIC_OUT);
        easings.add(Easing.BACK_OUT);
        duration = 150;
        distanceScale = 0.6f;
        tracking = 0.8f;
        jitterStatic = 0.35f;
        jitterDynamic = 0.12f;
    }

    public synchronized List<Point> points() {
        return points;
    }

    public synchronized List<Easing> easings() {
        return easings;
    }

    public synchronized float evaluate(float t) {
        if (t <= 0) return points.getFirst().value;
        if (t >= 1) return points.getLast().value;
        for (int i = 0; i < points.size() - 1; i++) {
            Point a = points.get(i);
            Point b = points.get(i + 1);
            if (t <= b.time) {
                float span = Math.max(1.0e-4f, b.time - a.time);
                float local = (t - a.time) / span;
                return a.value + (b.value - a.value) * easings.get(i).apply(local);
            }
        }
        return points.getLast().value;
    }

    public synchronized int addPoint(float time, float value) {
        if (easings.size() >= MAX_SEGMENTS) return -1;
        for (int i = 0; i < points.size() - 1; i++) {
            if (time > points.get(i).time + 0.01f && time < points.get(i + 1).time - 0.01f) {
                points.add(i + 1, new Point(time, value));
                easings.add(i + 1, easings.get(i));
                return i + 1;
            }
        }
        return -1;
    }

    public synchronized void removePoint(int index) {
        if (index <= 0 || index >= points.size() - 1) return;
        points.remove(index);
        easings.remove(index);
    }

    public synchronized void movePoint(int index, float time, float value) {
        if (index <= 0 || index >= points.size() - 1) return;
        float min = points.get(index - 1).time + 0.01f;
        float max = points.get(index + 1).time - 0.01f;
        Point point = points.get(index);
        point.time = Mth.clamp(time, min, max);
        point.value = Mth.clamp(value, -0.3f, 1.3f);
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("rotation.json");
    }

    private synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(file())) return;
            JsonObject json = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
            List<Point> readPoints = new ArrayList<>();
            for (var element : json.getAsJsonArray("points")) {
                JsonArray pair = element.getAsJsonArray();
                readPoints.add(new Point(pair.get(0).getAsFloat(), pair.get(1).getAsFloat()));
            }
            List<Easing> readEasings = new ArrayList<>();
            for (var element : json.getAsJsonArray("easings")) readEasings.add(Easing.valueOf(element.getAsString()));
            if (readPoints.size() < 2 || readEasings.size() != readPoints.size() - 1 || readEasings.size() > MAX_SEGMENTS) return;
            points.clear();
            points.addAll(readPoints);
            easings.clear();
            easings.addAll(readEasings);
            duration = json.get("duration").getAsFloat();
            distanceScale = json.get("distanceScale").getAsFloat();
            tracking = json.get("tracking").getAsFloat();
            jitterStatic = json.get("jitterStatic").getAsFloat();
            jitterDynamic = json.get("jitterDynamic").getAsFloat();
        } catch (Exception e) {
            LOGGER.warn("Could not read the custom rotation, using the default", e);
            defaults();
        }
    }

    public synchronized void save() {
        try {
            JsonObject json = new JsonObject();
            JsonArray pointArray = new JsonArray();
            for (Point point : points) {
                JsonArray pair = new JsonArray();
                pair.add(point.time);
                pair.add(point.value);
                pointArray.add(pair);
            }
            json.add("points", pointArray);
            JsonArray easingArray = new JsonArray();
            for (Easing easing : easings) easingArray.add(easing.name());
            json.add("easings", easingArray);
            json.addProperty("duration", duration);
            json.addProperty("distanceScale", distanceScale);
            json.addProperty("tracking", tracking);
            json.addProperty("jitterStatic", jitterStatic);
            json.addProperty("jitterDynamic", jitterDynamic);
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Could not save the custom rotation", e);
        }
    }
}
