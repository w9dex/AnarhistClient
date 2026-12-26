package dev.ui.kit;

import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class Particles {
    public enum Kind { SPARKLE, HEART, DOT }

    private static final int MAX = 400;

    private final List<Particle> particles = new ArrayList<>();

    public void burst(float x, float y, int count, Kind kind, int color, float speed) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count && particles.size() < MAX; i++) {
            double angle = random.nextDouble(Math.PI * 2);
            float velocity = speed * (0.45f + random.nextFloat() * 0.75f);
            Particle particle = new Particle();
            particle.kind = kind;
            particle.x = x;
            particle.y = y;
            particle.vx = (float) Math.cos(angle) * velocity;
            particle.vy = (float) Math.sin(angle) * velocity - speed * 0.35f;
            particle.size = kind == Kind.HEART ? 2.2f + random.nextFloat() * 1.6f : kind == Kind.DOT ? 0.8f + random.nextFloat() * 0.8f : 2.4f + random.nextFloat() * 2.2f;
            particle.spin = (random.nextFloat() - 0.5f) * 540;
            particle.rotation = random.nextFloat() * 90;
            particle.life = 0.55f + random.nextFloat() * 0.5f;
            particle.color = color;
            particles.add(particle);
        }
    }

    public void drift(float x, float y, int color) {
        if (particles.size() >= MAX) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Particle particle = new Particle();
        particle.kind = random.nextFloat() < 0.8f ? Kind.SPARKLE : Kind.DOT;
        particle.x = x;
        particle.y = y;
        particle.vx = (random.nextFloat() - 0.5f) * 6;
        particle.vy = -4 - random.nextFloat() * 8;
        particle.size = particle.kind == Kind.DOT ? 0.6f + random.nextFloat() * 0.6f : 1.4f + random.nextFloat() * 1.8f;
        particle.spin = (random.nextFloat() - 0.5f) * 90;
        particle.life = 2.5f + random.nextFloat() * 2.5f;
        particle.gravity = 0;
        particle.drag = 0.2f;
        particle.color = color;
        particles.add(particle);
    }

    public boolean isEmpty() {
        return particles.isEmpty();
    }

    public void clear() {
        particles.clear();
    }

    public void render(Renderer2D r, float delta) {
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.age += delta;
            if (p.age >= p.life) {
                particles.remove(i);
                continue;
            }

            float drag = (float) Math.exp(-p.drag * 6 * delta);
            p.vx *= drag;
            p.vy = p.vy * drag + p.gravity * delta;
            p.x += p.vx * delta;
            p.y += p.vy * delta;
            p.rotation += p.spin * delta;

            float t = p.age / p.life;
            float scale = t < 0.15f ? Animation.easeOutBack(t / 0.15f) : 1 - Animation.easeInOutCubic((t - 0.15f) / 0.85f) * 0.6f;
            float alpha = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
            if (p.gravity == 0) alpha *= (float) Math.sin(Math.PI * t);
            draw(r, p, p.size * scale, Color.multiplyAlpha(p.color, alpha));
        }
    }

    private static void draw(Renderer2D r, Particle p, float size, int color) {
        switch (p.kind) {
            case SPARKLE -> sparkle(r, p.x, p.y, size, p.rotation, color);
            case HEART -> heart(r, p.x, p.y, size, p.rotation * 0.15f, color);
            case DOT -> r.circle(p.x, p.y, size, color);
        }
    }

    public static void sparkle(Renderer2D r, float x, float y, float size, float rotation, int color) {
        float thin = Math.max(size * 0.32f, 0.35f);
        r.push();
        r.rotate(rotation, x, y);
        r.rect(x - thin / 2, y - size, thin, size * 2, thin / 2, color);
        r.rect(x - size, y - thin / 2, size * 2, thin, thin / 2, color);
        r.circle(x, y, thin * 0.9f, color);
        r.pop();
    }

    public static void heart(Renderer2D r, float x, float y, float size, float rotation, int color) {
        float lobe = size * 0.55f;
        r.push();
        r.rotate(rotation, x, y);
        r.circle(x - lobe * 0.72f, y - lobe * 0.35f, lobe, color);
        r.circle(x + lobe * 0.72f, y - lobe * 0.35f, lobe, color);
        r.rotate(45, x, y + lobe * 0.35f);
        float side = lobe * 1.75f;
        r.rect(x - side / 2, y + lobe * 0.35f - side / 2, side, side, lobe * 0.25f, color);
        r.pop();
    }

    private static final class Particle {
        Kind kind;
        float x;
        float y;
        float vx;
        float vy;
        float size;
        float rotation;
        float spin;
        float age;
        float life;
        float gravity = 60;
        float drag = 0.5f;
        int color;
    }
}
