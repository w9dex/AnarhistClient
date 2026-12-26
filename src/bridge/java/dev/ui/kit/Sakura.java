package dev.ui.kit;

import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class Sakura {
    private static final int MAX = 260;

    private final List<Petal> petals = new ArrayList<>();
    private float edgeCarry;
    private float spawnTimer;
    private float time;

    public void fall(float width, float height, float delta, float perSecond) {
        spawnTimer -= delta;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        while (spawnTimer <= 0 && petals.size() < MAX) {
            spawnTimer += 1 / perSecond * (0.6f + random.nextFloat() * 0.8f);
            Petal petal = falling(random, height);
            if (random.nextFloat() < 0.8f) {
                petal.x = random.nextFloat() * width * 1.1f - width * 0.1f;
                petal.y = -12;
            } else {
                petal.x = -12;
                petal.y = random.nextFloat() * height * 0.6f;
            }
            petals.add(petal);
        }
    }

    public void prewarm(float width, float height, int count) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count && petals.size() < MAX; i++) {
            Petal petal = falling(random, height);
            petal.x = random.nextFloat() * width;
            petal.y = random.nextFloat() * height;
            petal.age = petal.life * (0.15f + random.nextFloat() * 0.4f);
            petals.add(petal);
        }
    }

    private static Petal falling(ThreadLocalRandom random, float height) {
        Petal petal = petal(random);
        petal.vx = 10 + random.nextFloat() * 16;
        petal.vy = 16 + random.nextFloat() * 18;
        petal.life = (height + 40) / petal.vy * 1.2f;
        petal.background = true;
        return petal;
    }

    public void edge(float x, float top, float height, float count) {
        edgeCarry += count;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        while (edgeCarry >= 1 && petals.size() < MAX) {
            edgeCarry--;
            Petal petal = petal(random);
            petal.x = x + (random.nextFloat() - 0.5f) * 10;
            petal.y = top + random.nextFloat() * height;
            petal.vx = 50 + random.nextFloat() * 70;
            petal.vy = -12 + random.nextFloat() * 26;
            petal.gravity = 34;
            petal.drag = 1.2f;
            petal.life = 0.45f + random.nextFloat() * 0.35f;
            petals.add(petal);
        }
    }

    public boolean edgeDone() {
        for (Petal petal : petals) {
            if (!petal.background) return false;
        }
        return true;
    }

    private static Petal petal(ThreadLocalRandom random) {
        Petal petal = new Petal();
        petal.size = 3.2f + random.nextFloat() * 2.6f;
        petal.rotation = random.nextFloat() * 360;
        petal.spin = (random.nextFloat() - 0.5f) * 120;
        petal.flutter = random.nextFloat() * 6.28f;
        petal.flutterSpeed = 2.2f + random.nextFloat() * 2.4f;
        petal.tint = random.nextFloat();
        return petal;
    }

    public void clear() {
        petals.clear();
    }

    public boolean isEmpty() {
        return petals.isEmpty();
    }

    public void render(Renderer2D r, float delta, int color, float alpha) {
        time += delta;
        int pink = Color.lerp(0xFFFFC7D9, color, 0.3f);
        int light = Color.lerp(0xFFFFE6EE, color, 0.3f);
        for (int i = petals.size() - 1; i >= 0; i--) {
            Petal p = petals.get(i);
            p.age += delta;
            if (p.age >= p.life) {
                petals.remove(i);
                continue;
            }

            float drag = (float) Math.exp(-p.drag * delta);
            p.vx *= drag;
            p.vy = p.vy * drag + p.gravity * delta;
            float sway = p.background ? (float) Math.sin(time * 0.9f + p.flutter) * 10 : 0;
            p.x += (p.vx + sway) * delta;
            p.y += p.vy * delta;
            p.rotation += p.spin * delta;

            float t = p.age / p.life;
            float shown;
            if (p.background) shown = Animation.clamp01(t * 6) * (1 - Animation.clamp01((t - 0.85f) / 0.15f));
            else shown = t < 0.1f ? t / 0.1f : 1 - Animation.easeInOutCubic((t - 0.1f) / 0.9f);
            float a = shown * alpha * (p.background ? 0.55f : 0.85f);
            if (a <= 0.01f) continue;
            draw(r, p, Color.multiplyAlpha(Color.lerp(pink, light, p.tint), a));
        }
    }

    private static void draw(Renderer2D r, Petal p, int color) {
        float flip = (float) Math.cos(p.flutter + p.age * p.flutterSpeed);
        float width = p.size * 1.35f;
        float height = p.size;
        float squeeze = 0.25f + 0.75f * Math.abs(flip);
        r.push();
        r.translate(p.x, p.y);
        r.rotate(p.rotation, 0, 0);
        r.scale(squeeze, 1);
        r.rect(-width / 2, -height / 2, width, height, height * 0.5f, height * 0.12f, height * 0.5f, height * 0.12f, color);
        r.pop();
    }

    private static final class Petal {
        float x;
        float y;
        float vx;
        float vy;
        float size;
        float rotation;
        float spin;
        float flutter;
        float flutterSpeed;
        float tint;
        float age;
        float life;
        float gravity = 0;
        float drag = 0;
        boolean background;
    }
}
