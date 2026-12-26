package dev.ui.kit;

import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class Snow {
    private static final int MAX_FLAKES = 520;
    private static final int MAX_CRUMBS = 900;
    private static final float FRONT = 0.82f;
    private static final float LAND_FROM = 0.3f;
    private static final float LAND_TO = 0.78f;

    private final List<Flake> flakes = new ArrayList<>();
    private final List<Crumb> crumbs = new ArrayList<>();
    private final Map<Object, Cap> caps = new HashMap<>();

    private float width;
    private float height;
    private float time;
    private float spawnCarry;
    private int frame;
    private boolean prewarmed;

    private float mouseX = Float.NaN;
    private float mouseY = Float.NaN;
    private float mouseVX;
    private float mouseVY;
    private boolean mouseActive;
    public float pileRate = 4.5f;
    public boolean crumble = true;

    public Cap cap(Object key) {
        return caps.computeIfAbsent(key, k -> {
            Cap cap = new Cap();
            cap.owner = this;
            return cap;
        });
    }

    public void frame(float width, float height, float delta, float mouseX, float mouseY, boolean mouseActive, float density, float wind, boolean falling) {
        this.width = width;
        this.height = height;
        frame++;
        time += delta;
        delta = Math.min(delta, 1 / 20f);

        if (mouseActive && this.mouseActive && !Float.isNaN(this.mouseX) && delta > 0) {
            float vx = (mouseX - this.mouseX) / delta;
            float vy = (mouseY - this.mouseY) / delta;
            float k = Math.min(1, delta * 30);
            mouseVX += (vx - mouseVX) * k;
            mouseVY += (vy - mouseVY) * k;
        } else {
            mouseVX = 0;
            mouseVY = 0;
        }
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.mouseActive = mouseActive && crumble;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (!prewarmed && falling && width > 1) {
            prewarmed = true;
            int count = (int) (width * height / 9000 * density);
            for (int i = 0; i < count && flakes.size() < MAX_FLAKES; i++) {
                Flake flake = newFlake(random);
                flake.y = random.nextFloat() * height;
                flakes.add(flake);
            }
        }
        if (falling) {
            spawnCarry += delta * density * width * 0.045f;
            while (spawnCarry >= 1) {
                spawnCarry--;
                if (flakes.size() >= MAX_FLAKES) {
                    spawnCarry = 0;
                    break;
                }
                flakes.add(newFlake(random));
            }
        }

        for (Cap cap : caps.values()) cap.step(this, delta, random);
        stepFlakes(delta, wind, random);
        stepCrumbs(delta, random);
    }

    private Flake newFlake(ThreadLocalRandom random) {
        Flake flake = new Flake();
        flake.depth = (float) Math.pow(random.nextFloat(), 1.5);
        float z = flake.depth;
        flake.size = 0.8f + z * z * 5.6f + random.nextFloat() * 0.5f;
        flake.fall = (11 + z * 36) * (0.8f + random.nextFloat() * 0.4f);
        float near = Animation.clamp01((z - 0.64f) / 0.36f);
        float far = Animation.clamp01((0.32f - z) / 0.32f);
        flake.blur = Math.min(1, near * near * 1.1f + far * 0.25f);
        flake.alpha = (0.32f + 0.6f * z) * (1 - near * 0.35f);
        flake.seed = flake.size > 2.1f && random.nextFloat() < 0.75f ? 0.42f + random.nextFloat() * 0.58f : random.nextFloat() * 0.42f;
        flake.rotation = random.nextFloat() * 360;
        flake.spin = (random.nextFloat() - 0.5f) * (flake.seed >= 0.42f ? 70 : 30);
        flake.swayPhase = random.nextFloat() * 6.283f;
        flake.swaySpeed = 0.6f + random.nextFloat() * 0.9f;
        flake.swayAmount = 5 + z * 13;
        flake.glintPhase = random.nextFloat() * 100;
        flake.glintSpeed = 0.5f + random.nextFloat() * 1.2f;
        flake.x = random.nextFloat() * (width + 120) - 60;
        flake.y = -flake.size * 2 - random.nextFloat() * 20;
        return flake;
    }

    private void stepFlakes(float delta, float wind, ThreadLocalRandom random) {
        float gust = 0.65f + 0.25f * (float) Math.sin(time * 0.23f) + 0.18f * (float) Math.sin(time * 0.61f + 1.3f);
        float windSpeed = wind * 34 * gust;
        float mouseSpeed = (float) Math.hypot(mouseVX, mouseVY);
        for (int i = flakes.size() - 1; i >= 0; i--) {
            Flake f = flakes.get(i);
            f.age += delta;
            float z = f.depth;
            float parallax = 0.45f + 0.55f * z;
            float sway = (float) Math.sin(time * f.swaySpeed + f.swayPhase) * f.swayAmount
                + (float) Math.sin(time * f.swaySpeed * 2.3f + f.swayPhase * 1.7f) * f.swayAmount * 0.3f;
            float targetVX = windSpeed * parallax + sway;
            f.vx += (targetVX - f.vx) * Math.min(1, delta * 2.2f);
            f.vy += (f.fall - f.vy) * Math.min(1, delta * 1.5f);

            if (mouseActive && z > 0.22f && z < 0.86f) {
                float dx = f.x - mouseX;
                float dy = f.y - mouseY;
                float d2 = dx * dx + dy * dy;
                float reach = 16 + f.size * 2;
                if (d2 < reach * reach) {
                    float d = (float) Math.sqrt(d2) + 0.001f;
                    if (d < 3 + f.size * 0.6f && mouseSpeed > 60) {
                        burst(f, random);
                        flakes.remove(i);
                        continue;
                    }
                    float push = (1 - d / reach) * (1 - d / reach);
                    f.vx += (dx / d * 90 + mouseVX * 0.5f) * push * delta * 8;
                    f.vy += (dy / d * 90 + mouseVY * 0.5f) * push * delta * 8;
                }
            }

            float lastY = f.y;
            f.x += f.vx * delta;
            f.y += f.vy * delta;
            f.rotation += f.spin * delta;

            if (z >= LAND_FROM && z <= LAND_TO && f.vy > 0) {
                Cap landed = landing(f.x, lastY, f.y, f.size * 0.4f);
                if (landed != null) {
                    landed.deposit(f.x, f.size * 0.42f * pileRate);
                    if (f.size > 1.6f && random.nextFloat() < 0.5f) spawnCrumb(f.x, f.y - 0.5f, (random.nextFloat() - 0.5f) * 20, -10 - random.nextFloat() * 18, 0.35f + random.nextFloat() * 0.35f, random);
                    flakes.remove(i);
                    continue;
                }
            }
            if (f.y > height + 20 || f.x < -80 || f.x > width + 80) flakes.remove(i);
        }
    }

    private void burst(Flake f, ThreadLocalRandom random) {
        int count = 4 + (int) (f.size * 1.4f);
        for (int k = 0; k < count; k++) {
            float angle = random.nextFloat() * 6.283f;
            float speed = 18 + random.nextFloat() * 50;
            spawnCrumb(f.x, f.y, (float) Math.cos(angle) * speed + mouseVX * 0.25f, (float) Math.sin(angle) * speed - 20 + mouseVY * 0.25f,
                0.35f + random.nextFloat() * f.size * 0.18f, random);
        }
    }

    private Cap landing(float x, float lastY, float y, float pad) {
        Cap best = null;
        float bestTop = Float.MAX_VALUE;
        for (Cap cap : caps.values()) {
            if (!cap.active(frame) || cap.alpha < 0.5f) continue;
            float surface = cap.surface(x);
            if (Float.isNaN(surface)) continue;
            if (lastY <= surface + pad && y >= surface - pad && surface < bestTop) {
                best = cap;
                bestTop = surface;
            }
        }
        return best;
    }

    private void spawnCrumb(float x, float y, float vx, float vy, float size, ThreadLocalRandom random) {
        if (crumbs.size() >= MAX_CRUMBS) return;
        Crumb c = new Crumb();
        c.x = x;
        c.y = y;
        c.vx = vx;
        c.vy = vy;
        c.size = Math.max(0.35f, size);
        c.life = 0.9f + random.nextFloat() * 1.1f;
        c.seed = random.nextFloat() * 0.4f;
        crumbs.add(c);
    }

    private void stepCrumbs(float delta, ThreadLocalRandom random) {
        for (int i = crumbs.size() - 1; i >= 0; i--) {
            Crumb c = crumbs.get(i);
            c.age += delta;
            if (c.age >= c.life || c.y > height + 10) {
                crumbs.remove(i);
                continue;
            }
            float drag = (float) Math.exp(-1.6f * delta);
            c.vx *= drag;
            c.vy = c.vy * (float) Math.exp(-0.4f * delta) + 240 * delta;
            float lastY = c.y;
            c.x += c.vx * delta;
            c.y += c.vy * delta;
            if (c.age > 0.12f && c.vy > 0) {
                Cap landed = landing(c.x, lastY, c.y, 0.3f);
                if (landed != null) {
                    landed.deposit(c.x, c.size * 0.55f);
                    crumbs.remove(i);
                }
            }
        }
    }

    public void renderBack(Renderer2D r, float alpha) {
        render(r, alpha, false);
    }

    public void renderFront(Renderer2D r, float alpha) {
        render(r, alpha, true);
        if (alpha <= 0.01f) return;
        for (Crumb c : crumbs) {
            float t = c.age / c.life;
            float a = alpha * (t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f) * 0.95f;
            r.snowflake(c.x, c.y, c.size * 1.6f, 0, c.seed, 0.12f, 0, 0, Color.withAlpha(0xFFFFFFFF, a));
        }
    }

    private void render(Renderer2D r, float alpha, boolean front) {
        if (alpha <= 0.01f) return;
        for (Flake f : flakes) {
            if (f.depth >= FRONT != front) continue;
            float fade = Animation.clamp01(f.age * 2.5f);
            float a = f.alpha * alpha * fade;
            if (a <= 0.01f) continue;
            float glint = 0;
            if (f.seed >= 0.42f && f.blur < 0.4f) {
                float wave = (float) Math.sin(time * f.glintSpeed + f.glintPhase);
                glint = (float) Math.pow(Math.max(0, wave), 60) * 0.9f;
            }
            r.snowflake(f.x, f.y, f.size, f.rotation, f.seed, f.blur, glint, f.rotation / 120f, Color.withAlpha(0xFFFFFFFF, a));
        }
    }

    public void clear() {
        flakes.clear();
        crumbs.clear();
        prewarmed = false;
    }

    public static final class Cap {
        private static final float BIN = 2;
        private static final float REPOSE = 1.25f;

        private float x;
        private float y;
        private float w;
        private float radius;
        private float ox;
        private float oy;
        private float alpha = 1;
        private float max = 6;
        private int seen = -10;
        private int placedAt = -10;
        private float lastSX = Float.NaN;
        private float lastSY = Float.NaN;
        private float movedX;
        private float movedY;
        private float[] h = new float[0];
        private float spillCarry;
        private boolean fresh = true;
        private Snow owner;

        public void place(float x, float y, float w, float radius, float ox, float oy, float max, float alpha) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.ox = ox;
            this.oy = oy;
            this.max = max;
            this.alpha = alpha;
            int n = Math.max(2, (int) Math.ceil(w / BIN) + 1);
            if (n != h.length) {
                float[] next = new float[n];
                for (int i = 0; i < n; i++) {
                    float src = h.length == 0 ? 0 : (float) i / (n - 1) * (h.length - 1);
                    int a = (int) src;
                    int b = Math.min(a + 1, Math.max(h.length - 1, 0));
                    next[i] = h.length == 0 ? 0 : Animation.lerp(h[a], h[b], src - a);
                }
                h = next;
            }
            this.w = w;
            if (fresh) {
                fresh = false;
                for (int i = 0; i < n; i++) h[i] = limit(i) * (0.32f + 0.2f * lump(i * 0.11f) + 0.08f * lump(i * 0.5f + 7));
                relax(1, null);
            }
            float sx = x + ox;
            float sy = y + oy;
            int frameNow = owner == null ? 0 : owner.frame;
            if (placedAt >= frameNow - 1 && !Float.isNaN(lastSX)) {
                movedX += sx - lastSX;
                movedY += sy - lastSY;
            }
            placedAt = frameNow;
            lastSX = sx;
            lastSY = sy;
        }

        private boolean active(int frame) {
            return seen >= frame - 2;
        }

        private float limit(int i) {
            float px = i * BIN;
            float fromEdge = Math.min(px, w - px);
            float corner = Math.max(radius * 1.15f, 3);
            float t = Animation.clamp01(fromEdge / corner);
            return max * (0.12f + 0.88f * (float) Math.sqrt(t)) * (0.86f + 0.14f * lump(i * 0.23f + 3));
        }

        private float drop(int i) {
            float px = i * BIN;
            float fromEdge = Math.min(px, w - px);
            if (fromEdge >= radius || radius <= 0) return 0;
            float d = radius - fromEdge;
            return radius - (float) Math.sqrt(Math.max(0, radius * radius - d * d));
        }

        private float surface(float sx) {
            float lx = sx - ox - x;
            if (lx < 0 || lx > w) return Float.NaN;
            int i = Math.min(h.length - 1, Math.round(lx / BIN));
            return y + oy + drop(i) - h[i];
        }

        private void deposit(float sx, float amount) {
            float lx = (sx - ox - x) / BIN;
            int center = Math.round(lx);
            float total = 0;
            for (int k = -2; k <= 2; k++) total += (float) Math.exp(-k * k * 0.5f);
            for (int k = -2; k <= 2; k++) {
                int i = center + k;
                if (i < 0 || i >= h.length) continue;
                h[i] += amount * (float) Math.exp(-k * k * 0.5f) / total;
            }
        }

        private void step(Snow snow, float delta, ThreadLocalRandom random) {
            owner = snow;
            if (placedAt >= snow.frame - 1) seen = snow.frame;
            if (!active(snow.frame) || h.length == 0) {
                lastSX = Float.NaN;
                movedX = 0;
                movedY = 0;
                return;
            }
            float sx = x + ox;
            float sy = y + oy;

            float moved = (float) Math.hypot(movedX, movedY);
            if (snow.crumble && moved > 0.15f && alpha > 0.3f) {
                float speed = moved / Math.max(delta, 1.0e-3f);
                float share = Animation.clamp01((speed - 25) / 900) * Math.min(1, delta * 6 + moved * 0.04f);
                if (share > 0) {
                    for (int i = 0; i < h.length; i++) {
                        float lost = h[i] * share;
                        if (lost <= 0.01f) continue;
                        h[i] -= lost;
                        float top = sy + drop(i) - h[i];
                        spillCarry += lost / 0.45f;
                        while (spillCarry >= 1) {
                            spillCarry--;
                            snow.spawnCrumb(sx + i * BIN + (random.nextFloat() - 0.5f) * BIN, top - random.nextFloat() * lost,
                                movedX / Math.max(delta, 1.0e-3f) * 0.6f + (random.nextFloat() - 0.5f) * 40, movedY / Math.max(delta, 1.0e-3f) * 0.6f - random.nextFloat() * 40,
                                0.4f + random.nextFloat() * 0.8f, random);
                        }
                    }
                }
            }
            movedX = 0;
            movedY = 0;

            if (snow.mouseActive && alpha > 0.3f) {
                float reach = 5;
                float mx = snow.mouseX;
                float my = snow.mouseY;
                if (mx > sx - reach && mx < sx + w + reach && my > sy - max - reach * 2 && my < sy + reach) {
                    for (int i = Math.max(0, (int) ((mx - sx - reach) / BIN)); i < h.length && i * BIN + sx <= mx + reach; i++) {
                        float dx = sx + i * BIN - mx;
                        if (Math.abs(dx) > reach) continue;
                        float dy = (float) Math.sqrt(reach * reach - dx * dx);
                        float base = sy + drop(i);
                        float top = base - h[i];
                        if (top > my + dy || base < my - dy) continue;
                        float keep = Math.max(0, base - (my + dy));
                        float lost = h[i] - keep;
                        if (lost <= 0.02f) continue;
                        h[i] = keep;
                        int count = 1 + (int) (lost / 0.5f);
                        for (int k = 0; k < count; k++) {
                            float side = Math.signum(dx == 0 ? random.nextFloat() - 0.5f : dx);
                            snow.spawnCrumb(sx + i * BIN + (random.nextFloat() - 0.5f) * BIN, top + random.nextFloat() * lost,
                                snow.mouseVX * 0.35f + side * (10 + random.nextFloat() * 35), snow.mouseVY * 0.35f - 25 - random.nextFloat() * 55,
                                0.4f + random.nextFloat() * 0.9f, random);
                        }
                    }
                }
            }

            relax(Math.min(1, delta * 14), snow);
        }

        private void relax(float rate, Snow snow) {
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i + 1 < h.length; i++) {
                    float diff = h[i] - h[i + 1];
                    float excess = Math.abs(diff) - REPOSE;
                    if (excess <= 0) continue;
                    float move = excess * 0.5f * rate;
                    if (diff > 0) {
                        h[i] -= move;
                        h[i + 1] += move;
                    } else {
                        h[i] += move;
                        h[i + 1] -= move;
                    }
                }
            }
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (int i = 0; i < h.length; i++) {
                float limit = limit(i);
                if (h[i] <= limit) continue;
                float over = (h[i] - limit) * rate;
                h[i] -= over;
                boolean end = i < 3 || i >= h.length - 3;
                if (end && snow != null && snow.crumble && over > 0.01f) {
                    spillCarry += over / 0.5f;
                    while (spillCarry >= 1) {
                        spillCarry--;
                        float side = i < 3 ? -1 : 1;
                        snow.spawnCrumb(x + ox + i * BIN, y + oy + drop(i) - h[i], side * (8 + random.nextFloat() * 18), -5 - random.nextFloat() * 10, 0.4f + random.nextFloat() * 0.6f, random);
                    }
                }
            }
        }

        public void render(Renderer2D r, float time) {
            float a = alpha;
            if (a <= 0.01f || h.length == 0) return;
            int top = Color.withAlpha(0xFFFBFDFF, a);
            int bottom = Color.withAlpha(0xFFC4D2E8, a);
            r.shadow(x + radius * 0.5f, y - 0.5f, Math.max(0, w - radius), 1.5f, 0.75f, 2.5f, Color.withAlpha(0xFF0B1424, 0.22f * a));
            for (int i = 0; i < h.length; i++) {
                float height = shown(i);
                if (height < 0.12f) continue;
                float px = x + i * BIN - BIN / 2 - 0.25f;
                float base = y + drop(i) + 0.6f;
                float round = Math.min(BIN * 0.62f, height * 0.6f);
                r.gradient(px, base - height - 0.6f, BIN + 0.5f, height + 0.6f, round, round, 0, 0, top, top, bottom, bottom);
            }
            int crust = Color.withAlpha(0xFFFFFFFF, 0.55f * a);
            for (int i = 0; i < h.length; i++) {
                float height = shown(i);
                if (height < 0.6f) continue;
                float base = y + drop(i) + 0.6f;
                r.rect(x + i * BIN - BIN / 2, base - height - 0.6f, BIN, 0.7f, 0.35f, crust);
                float spark = lump(i * 1.7f + 11);
                if (spark > 0.72f) {
                    float wave = (float) Math.sin(time * (1.3f + spark * 2) + i * 2.1f);
                    float glint = (float) Math.pow(Math.max(0, wave), 24);
                    if (glint > 0.05f) r.snowflake(x + i * BIN, base - height - 0.2f, 1.1f, 45, 0.9f, 0, glint * a, 0, Color.withAlpha(0xFFFFFFFF, a));
                }
            }
        }

        private float shown(int i) {
            float left = h[Math.max(0, i - 1)];
            float right = h[Math.min(h.length - 1, i + 1)];
            return h[i] * 0.6f + (left + right) * 0.2f;
        }

        private static float lump(float t) {
            int i = (int) Math.floor(t);
            float f = t - i;
            float u = f * f * (3 - 2 * f);
            return Animation.lerp(hash(i), hash(i + 1), u);
        }

        private static float hash(int i) {
            int n = i * 374761393 + 668265263;
            n = (n ^ (n >>> 13)) * 1274126177;
            return ((n ^ (n >>> 16)) & 0xFFFFFF) / (float) 0xFFFFFF;
        }
    }

    private static final class Flake {
        float x;
        float y;
        float vx;
        float vy;
        float depth;
        float size;
        float fall;
        float blur;
        float alpha;
        float seed;
        float rotation;
        float spin;
        float swayPhase;
        float swaySpeed;
        float swayAmount;
        float glintPhase;
        float glintSpeed;
        float age;
    }

    private static final class Crumb {
        float x;
        float y;
        float vx;
        float vy;
        float size;
        float life;
        float age;
        float seed;
    }
}
