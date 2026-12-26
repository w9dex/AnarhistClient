package dev.features.visuals.world;

import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.event.world.PlaySoundEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class RTXSounds extends Module {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/rtx-sounds");
    private static final int RAYS = 24;
    private static final int BOUNCES = 3;
    private static final double MAX_DISTANCE = 32;

    private final NumberSetting occlusion = add(new NumberSetting("Occlusion", "How much walls muffle sounds", 1, 0, 2, 0.05));
    private final NumberSetting reverb = add(new NumberSetting("Reverb", "How much echo closed spaces give", 1, 0, 2, 0.05));
    private final BooleanSetting visualizer = add(new BooleanSetting("Visualizer", "Draw the traced sound paths", true));
    private final BooleanSetting onlyThirdPerson = add(new BooleanSetting("Only F5", "Draw the paths only in third person", true).visibleWhen(visualizer::isEnabled));
    private final NumberSetting segments = add(new NumberSetting("Segments", "How many strokes can be shown at once", 500, 100, 1000, 10).visibleWhen(visualizer::isEnabled));
    private final ColorSetting clear = add(new ColorSetting("Clear Color", "A sound you hear straight", 0xFF7FE8FF).visibleWhen(visualizer::isEnabled));
    private final ColorSetting bounced = add(new ColorSetting("Bounce Color", "A sound that reaches you around corners", 0xFFE070FF).visibleWhen(visualizer::isEnabled));
    private final ColorSetting blocked = add(new ColorSetting("Blocked Color", "A sound behind a wall", 0xFFFF7A4A).visibleWhen(visualizer::isEnabled));

    private record Treatment(float directGain, float directHigh, float send, long time) {
    }

    private record Path(List<Vec3> points, int kind) {
    }

    private record Trace(Vec3 source, List<Path> paths, long start) {
    }

    private static volatile RTXSounds instance;
    private static final Map<Long, Treatment> TREATMENTS = new ConcurrentHashMap<>();
    private static volatile float decay = 1;
    private static volatile float reverbGain;
    private static volatile boolean efxFailed;
    private static int filter;
    private static int sendFilter;
    private static int slot;
    private static int effect;
    private static boolean efxReady;
    private static long efxContext;

    private final List<Trace> traces = new ArrayList<>();
    private int roomTicks;

    public RTXSounds() {
        super("RTXSounds", "Ray traced sound with occlusion, reverb and a visualizer", Category.RENDER);
        instance = this;
    }

    @Override
    protected void onDisable() {
        traces.clear();
        TREATMENTS.clear();
        reverbGain = 0;
    }

    private static long key(double x, double y, double z) {
        long ix = Math.round(x * 2) & 0x1FFFFF;
        long iy = Math.round(y * 2) & 0x1FFFFF;
        long iz = Math.round(z * 2) & 0x1FFFFF;
        return ix | iy << 21 | iz << 42;
    }

    @EventHandler
    private void onSound(PlaySoundEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        SoundInstance sound = event.sound;
        if (sound.isRelative() || sound.getAttenuation() == SoundInstance.Attenuation.NONE) return;
        Vec3 source = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        Vec3 ears = mc.gameRenderer.mainCamera().position();
        double distance = source.distanceTo(ears);
        if (distance > MAX_DISTANCE || distance < 0.5) return;
        trace(mc.level, mc.player, ears, source);
    }

    private void trace(ClientLevel level, Entity player, Vec3 ears, Vec3 source) {
        List<Path> paths = new ArrayList<>();
        double wall = wallThickness(level, player, ears, source);
        boolean open = wall <= 0.01;
        paths.add(new Path(List.of(ears, source), open ? 0 : 2));

        ThreadLocalRandom random = ThreadLocalRandom.current();
        int found = 0;
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int r = 0; r < RAYS; r++) {
            double y = 1 - (r + 0.5) / RAYS * 2;
            double radius = Math.sqrt(1 - y * y);
            double theta = golden * r + random.nextDouble() * 0.6;
            Vec3 dir = new Vec3(Math.cos(theta) * radius, y, Math.sin(theta) * radius);
            Vec3 from = ears;
            List<Vec3> points = new ArrayList<>();
            points.add(ears);
            for (int b = 0; b < BOUNCES; b++) {
                BlockHitResult hit = level.clip(new ClipContext(from, from.add(dir.scale(MAX_DISTANCE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() != HitResult.Type.BLOCK) break;
                Vec3 at = hit.getLocation();
                Direction face = hit.getDirection();
                Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
                Vec3 bounce = at.add(normal.scale(0.05));
                points.add(bounce);
                if (level.clip(new ClipContext(bounce, source, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                    List<Vec3> path = new ArrayList<>(points);
                    path.add(source);
                    paths.add(new Path(path, 1));
                    found++;
                    break;
                }
                dir = dir.subtract(normal.scale(2 * dir.dot(normal)));
                from = bounce;
            }
        }
        float around = Math.min(1, found / (float) RAYS * 3);
        float occ = occlusion.getFloat();
        float directHigh = open ? 1 : (float) Math.max(0.04, Math.exp(-wall * 0.9 * occ));
        float directGain = open ? 1 : (float) Math.max(0.15, Math.exp(-wall * 0.35 * occ));
        directHigh = Math.max(directHigh, around * 0.55f);
        directGain = Math.max(directGain, 0.3f + around * 0.5f);
        float send = Math.min(1, reverbGain * reverb.getFloat());
        TREATMENTS.put(key(source.x, source.y, source.z), new Treatment(directGain, directHigh, send, System.currentTimeMillis()));
        if (TREATMENTS.size() > 256) TREATMENTS.entrySet().removeIf(e -> System.currentTimeMillis() - e.getValue().time > 2000);

        if (visualizer.isEnabled()) traces.add(new Trace(source, paths, System.currentTimeMillis()));
    }

    private static double wallThickness(ClientLevel level, Entity player, Vec3 from, Vec3 to) {
        double length = from.distanceTo(to);
        Vec3 step = to.subtract(from).normalize().scale(0.25);
        double thickness = 0;
        Vec3 at = from;
        BlockPos last = null;
        for (double d = 0; d < length - 0.5; d += 0.25) {
            at = at.add(step);
            BlockPos pos = BlockPos.containing(at);
            if (pos.equals(last)) continue;
            last = pos;
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getCollisionShape(level, pos).isEmpty()) continue;
            thickness += state.canOcclude() ? 1 : 0.35;
        }
        return thickness;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || ++roomTicks < 10) return;
        roomTicks = 0;
        Vec3 ears = mc.gameRenderer.mainCamera().position();
        int hits = 0;
        double total = 0;
        int count = 32;
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int r = 0; r < count; r++) {
            double y = 1 - (r + 0.5) / count * 2;
            double radius = Math.sqrt(1 - y * y);
            Vec3 dir = new Vec3(Math.cos(golden * r) * radius, y, Math.sin(golden * r) * radius);
            BlockHitResult hit = mc.level.clip(new ClipContext(ears, ears.add(dir.scale(48)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                hits++;
                total += hit.getLocation().distanceTo(ears);
            }
        }
        float enclosed = hits / (float) count;
        float size = hits == 0 ? 48 : (float) (total / hits);
        reverbGain = (float) Math.pow(enclosed, 1.6) * 0.55f;
        decay = Math.clamp(0.4f + size / 10f, 0.4f, 6f);
    }

    public static void onPlay(int source) {
        RTXSounds module = instance;
        if (module == null || !module.isEnabled() || efxFailed) return;
        try {
            if (efxReady && ALC10.alcGetCurrentContext() != efxContext) efxReady = false;
            if (!efxReady && !setUp()) return;
            if (AL10.alGetSourcei(source, AL10.AL_SOURCE_RELATIVE) == AL10.AL_TRUE) return;
            float[] x = new float[1];
            float[] y = new float[1];
            float[] z = new float[1];
            AL10.alGetSource3f(source, AL10.AL_POSITION, x, y, z);
            Treatment treatment = TREATMENTS.remove(key(x[0], y[0], z[0]));
            if (treatment == null) return;
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, treatment.directGain);
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, treatment.directHigh);
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter);
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, decay);
            EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
            EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAIN, treatment.send);
            EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAINHF, 0.7f);
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, sendFilter);
        } catch (Throwable e) {
            efxFailed = true;
            LOGGER.warn("Ray traced sound is off, the sound device has no EFX", e);
        }
    }

    private static boolean setUp() {
        long device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext());
        if (!ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            efxFailed = true;
            LOGGER.warn("The sound device has no EFX, ray traced sound is off");
            return false;
        }
        filter = EXTEfx.alGenFilters();
        EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        sendFilter = EXTEfx.alGenFilters();
        EXTEfx.alFilteri(sendFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        effect = EXTEfx.alGenEffects();
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DENSITY, 1f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DIFFUSION, 0.9f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, 0.7f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, 0.6f);
        slot = EXTEfx.alGenAuxiliaryEffectSlots();
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
        efxContext = ALC10.alcGetCurrentContext();
        efxReady = true;
        return true;
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        traces.removeIf(t -> now - t.start > 1400);
        Minecraft mc = Minecraft.getInstance();
        if (!visualizer.isEnabled() || traces.isEmpty()) return;
        if (onlyThirdPerson.isEnabled() && mc.options.getCameraType().isFirstPerson()) return;

        int budget = segments.getInt();
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (int i = traces.size() - 1; i >= 0 && budget > 0; i--) {
            Trace trace = traces.get(i);
            float t = (now - trace.start) / 1400f;
            float grow = Math.min(1, t * 4);
            float fade = t < 0.5f ? 1 : 1 - (t - 0.5f) / 0.5f;
            for (Path path : trace.paths) {
                if (budget <= 0) break;
                int color = Color.withAlpha(switch (path.kind) {
                    case 0 -> clear.getColor();
                    case 1 -> bounced.getColor();
                    default -> blocked.getColor();
                }, 255);
                budget -= drawPath(light, camera, path.points, grow, fade, color);
            }
            DynamicLights.add(trace.source, clear.getColor(), 3f, 0.5f * fade);
            JapanFx.glow(light, camera, trace.source, 0.12, Color.multiplyAlpha(Color.withAlpha(clear.getColor(), 255), 0.9f * fade));
            JapanFx.glow(light, camera, trace.source, 0.35 * (1 + t), Color.multiplyAlpha(Color.withAlpha(clear.getColor(), 255), 0.25f * fade));
        }
        light.submit();
    }

    private static int drawPath(World3D.Mesh light, Vec3 camera, List<Vec3> points, float grow, float fade, int color) {
        double total = 0;
        for (int i = 1; i < points.size(); i++) total += points.get(i - 1).distanceTo(points.get(i));
        double shown = total * grow;
        int used = 0;
        double walked = 0;
        for (int i = 1; i < points.size() && walked < shown; i++) {
            Vec3 a = points.get(i - 1);
            Vec3 b = points.get(i);
            double length = a.distanceTo(b);
            int strokes = Math.max(1, (int) Math.ceil(length / 0.6));
            for (int s = 0; s < strokes && walked < shown; s++) {
                double t0 = (double) s / strokes;
                double t1 = (s + 0.7) / strokes;
                walked += length / strokes;
                Vec3 p0 = a.lerp(b, t0);
                Vec3 p1 = a.lerp(b, Math.min(1, t1));
                float along = (float) (walked / Math.max(total, 1.0e-3));
                int c = Color.multiplyAlpha(color, fade * (0.35f + 0.65f * along));
                JapanFx.streak(light, camera, p0, p1, 0.018, c, c);
                used++;
            }
            if (walked >= length * 0.999 || i == points.size() - 1) {
                JapanFx.glow(light, camera, b, 0.06, Color.multiplyAlpha(color, 0.9f * fade));
                JapanFx.glow(light, camera, b, 0.16, Color.multiplyAlpha(color, 0.25f * fade));
            }
        }
        return used;
    }
}
