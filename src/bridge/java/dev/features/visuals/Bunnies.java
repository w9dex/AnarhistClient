package dev.features.visuals;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class Bunnies extends Module {
    private static final String[] PHRASES = {
        "ой зайчики", "зайки почему вас так много", "мы зайки", "прыг-прыг", "морковку дай", "нас тут много", "я зайка",
        "ой", "не трогай меня", "пип", "мы захватим мир", "кто съел морковку?", "зайчики-зайчики", "я самый быстрый",
        "держите меня семеро", "уиии", "а ты кто", "это мой мир теперь", "хоп!", "зайки рулят", "почему так много зайцев",
        "мяу (я зайка)", "люблю тебя", "АААА", "мы размножаемся", "я потерялся", "догони!", "зайка в деле", "ыыы"
    };
    private static final String[] PETTED = {
        "мур", "ещё!", "спасибо", "я счастлив", "люблю тебя", "ой как приятно", "погладь ещё", "ты лучший", "хрум", "<3",
        "за ушком!", "я твой зайка", "ммм", "не останавливайся", "уиии"
    };
    private static final Rabbit.Variant[] VARIANTS = { Rabbit.Variant.BROWN, Rabbit.Variant.WHITE, Rabbit.Variant.BLACK,
        Rabbit.Variant.WHITE_SPLOTCHED, Rabbit.Variant.GOLD, Rabbit.Variant.SALT };

    private final NumberSetting count = add(new NumberSetting("Count", "How many bunnies", 30, 1, 200, 1));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far around you they run", 10, 3, 32, 1));
    private final NumberSetting chatty = add(new NumberSetting("Chatty", "How often they say something", 1, 0, 4, 0.1));
    private final BooleanSetting patHand = add(new BooleanSetting("PatPat hand", "The patting hand of the PatPat mod over the head while you pet", true));
    private static final net.minecraft.resources.Identifier PAT_TEXTURE =
        net.minecraft.resources.Identifier.fromNamespaceAndPath("ruhtles", "textures/patpat/patpat.png");
    private static final int PAT_FRAMES = 5;
    private final BooleanSetting attack =add(new BooleanSetting("Attack target", "They all run at your current target and leap onto it", true));
    private static final String[] ATTACK = {
        "В АТАКУ!", "за морковку!", "кусь!", "бей его!", "зайки вперёд!", "АААА", "он наш!", "не уйдёшь!", "кусь-кусь", "мы толпа!"
    };
    private final BooleanSetting sounds = add(new BooleanSetting("Sounds", "Rabbit sounds: hops, chatter, petting and the attack", true));
    private final NumberSetting volume = add(new NumberSetting("Volume", "How loud the bunnies are", 0.6, 0.05, 1.5, 0.05));
    private final BooleanSetting babies =add(new BooleanSetting("Babies", "Some of them are little", true));

    private final List<Bunny> bunnies = new ArrayList<>();
    private static final java.util.Map<Integer, Long> PATS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long PAT_NS = 300_000_000L;

    public static float squash(Entity entity) {
        if (PATS.isEmpty()) return 0;
        Long start = PATS.get(entity.getId());
        if (start == null) return 0;
        float t = (System.nanoTime() - start) / (float) PAT_NS;
        if (t >= 1) {
            PATS.remove(entity.getId(), start);
            return 0;
        }
        return t < 0.35f ? t / 0.35f : (float) Math.pow(1 - (t - 0.35f) / 0.65f, 2);
    }
    private static int nextId = -0x5A1000;

    public Bunnies() {
        super("Bunnies", "A crowd of real rabbit mobs around you doing nonsense and talking, only you see them", Category.RENDER);
    }

    private enum Act { WANDER, CHASE_YOU, CHASE_BUNNY, SPIN, SIT, BOUNCE, FLEE }

    private static final class Bunny {
        Rabbit rabbit;
        double x, y, z;
        double vy;
        float yaw;
        Act act = Act.WANDER;
        int actTicks;
        Bunny chased;
        int talkTicks;
        int hopCooldown;
        int pettedTicks;
        int stuck;
        double slotAngle, slotDist;
    }

    private boolean rightHeld;
    private int petCooldown;

    @EventHandler
    private void onMouse(dev.core.event.game.MouseButtonEvent event) {
        if (event.button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) return;
        if (event.action == dev.core.event.game.KeyAction.Release) {
            rightHeld = false;
            return;
        }
        if (event.action != dev.core.event.game.KeyAction.Press) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.player == null || !mc.player.isShiftKeyDown()) return;
        if (looked(mc.player) == null) return;
        event.setCancelled(true);
        rightHeld = true;
        petCooldown = 0;
    }

    private Bunny looked(LocalPlayer player) {
        Vec3 eyes = player.getEyePosition();
        Vec3 end = eyes.add(player.getViewVector(1).scale(4.5));
        Bunny best = null;
        double bestDist = Double.MAX_VALUE;
        for (Bunny b : bunnies) {
            var hit = b.rabbit.getBoundingBox().inflate(0.15).clip(eyes, end);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eyes);
            if (d < bestDist) {
                bestDist = d;
                best = b;
            }
        }
        return best;
    }

    private void pet(Bunny b, ClientLevel level, LocalPlayer player, ThreadLocalRandom r) {
        b.pettedTicks = 30;
        PATS.put(b.rabbit.getId(), System.nanoTime());
        b.act = Act.SIT;
        b.actTicks = 40;
        b.yaw = yawTo(b.x, b.z, player.getX(), player.getZ());
        if (b.vy == 0 && !patHand.get()) {
            b.vy = 0.25;
            b.rabbit.handleEntityEvent((byte) 1);
            sound(b, net.minecraft.sounds.SoundEvents.RABBIT_JUMP, 0.5f, r);
                sound(b, net.minecraft.sounds.SoundEvents.RABBIT_JUMP, 0.35f, r);
        }
        for (int i = 0; i < 2 + r.nextInt(2); i++) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.HEART, b.x + (r.nextDouble() - 0.5) * 0.5,
                b.y + b.rabbit.getBbHeight() + 0.2 + r.nextDouble() * 0.3, b.z + (r.nextDouble() - 0.5) * 0.5, 0, 0.05, 0);
        }
        if (b.talkTicks == 0 || r.nextFloat() < 0.35f) {
            b.rabbit.setCustomName(Component.literal(PETTED[r.nextInt(PETTED.length)]));
            b.rabbit.setCustomNameVisible(true);
            sound(b, net.minecraft.sounds.SoundEvents.RABBIT_AMBIENT, 1f, r);
            b.talkTicks = 40;
        }
    }

    @Override
    protected void onDisable() {
        removeAll();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        bunnies.clear();
    }

    @EventHandler
    private void onHud(dev.core.event.render.RenderHudEvent event) {
        if (!patHand.get() || PATS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gui.hud.isHidden()) return;
        long now = System.nanoTime();
        float[] bottom = new float[3];
        float[] top = new float[3];
        for (Bunny b : bunnies) {
            Long start = PATS.get(b.rabbit.getId());
            if (start == null) continue;
            float t = (now - start) / (float) PAT_NS;
            if (t >= 1) continue;
            Vec3 pos = b.rabbit.getPosition(event.tickDelta);
            double head = b.rabbit.getBbHeight() * (1 - squash(b.rabbit) * 0.32f) + 0.11;
            if (!dev.gfx.world.Projector.toScreen(pos.add(0, head, 0), bottom)) continue;
            if (!dev.gfx.world.Projector.toScreen(pos.add(0, head + 0.85, 0), top)) continue;
            float size = bottom[1] - top[1];
            if (size < 2) continue;
            int frame = Math.min(PAT_FRAMES - 1, (int) (t * PAT_FRAMES));
            float u0 = frame / (float) PAT_FRAMES;
            event.renderer.texture(PAT_TEXTURE, bottom[0] - size / 2, top[1], size, size, u0, 0, u0 + 1f / PAT_FRAMES, 1, 0, 0xFFFFFFFF, false);
        }
    }

    private void removeAll() {
        ClientLevel level = Minecraft.getInstance().level;
        for (Bunny b : bunnies) {
            if (level != null) level.removeEntity(b.rabbit.getId(), Entity.RemovalReason.DISCARDED);
        }
        bunnies.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double rad = radius.get();
        net.minecraft.world.entity.LivingEntity foe = attack.get() ? target(player) : null;
        attackingNow = foe != null;

        bunnies.removeIf(b -> {
            boolean far = b.rabbit.isRemoved() || level.getEntity(b.rabbit.getId()) != b.rabbit
                || (Math.hypot(b.x - player.getX(), b.z - player.getZ()) > rad * 2.5 + 8
                    && (foe == null || Math.hypot(b.x - foe.getX(), b.z - foe.getZ()) > 8));
            if (far && !b.rabbit.isRemoved()) level.removeEntity(b.rabbit.getId(), Entity.RemovalReason.DISCARDED);
            return far;
        });
        int want = count.get().intValue();
        while (bunnies.size() > want) {
            Bunny b = bunnies.remove(bunnies.size() - 1);
            level.removeEntity(b.rabbit.getId(), Entity.RemovalReason.DISCARDED);
        }
        for (int i = 0; i < 4 && bunnies.size() < want; i++) {
            Bunny b = spawn(level, player, rad, r);
            if (b == null) break;
            bunnies.add(b);
        }

        for (Bunny b : bunnies) tick(b, level, player, rad, r);

        if (rightHeld && (mc.gui.screen() != null || !player.isShiftKeyDown())) rightHeld = false;
        if (rightHeld && --petCooldown <= 0) {
            Bunny b = looked(player);
            if (b != null) pet(b, level, player, r);
            petCooldown = 6;
        }
    }

    private Bunny spawn(ClientLevel level, LocalPlayer player, double rad, ThreadLocalRandom r) {
        Rabbit rabbit = net.minecraft.world.entity.EntityTypes.RABBIT.create(level, EntitySpawnReason.LOAD);
        if (rabbit == null) return null;
        rabbit.setId(nextId--);
        rabbit.setSilent(true);
        rabbit.setComponent(DataComponents.RABBIT_VARIANT, VARIANTS[r.nextInt(VARIANTS.length)]);
        if (babies.get() && r.nextFloat() < 0.3f) rabbit.setBaby(true);
        Bunny b = new Bunny();
        b.rabbit = rabbit;
        double angle = r.nextDouble() * Math.PI * 2;
        double dist = 2 + r.nextDouble() * (rad - 2);
        b.x = player.getX() + Math.cos(angle) * dist;
        b.z = player.getZ() + Math.sin(angle) * dist;
        b.y = ground(level, b.x, b.z, player.getY()) + 2 + r.nextDouble() * 3;
        b.yaw = r.nextFloat() * 360;
        b.slotAngle = r.nextDouble() * Math.PI * 2;
        b.slotDist = 1.8 + r.nextDouble() * Math.max(1, rad * 0.5);
        b.actTicks = r.nextInt(40);
        rabbit.setPos(b.x, b.y, b.z);
        rabbit.xo = b.x;
        rabbit.yo = b.y;
        rabbit.zo = b.z;
        level.addEntity(rabbit);
        return b;
    }

    private static boolean canMove(Bunny b, ClientLevel level, double x, double z) {
        boolean inWall = blocked(level, b.x, b.z, b.y);
        if (!blocked(level, x, z, b.y)) {
            if (!inWall) b.stuck = 0;
            return true;
        }
        b.stuck++;
        return b.stuck > 40 || inWall;
    }

    private void sound(Bunny b, net.minecraft.sounds.SoundEvent event, float loud, ThreadLocalRandom r) {
        if (!sounds.get()) return;
        if (event == net.minecraft.sounds.SoundEvents.RABBIT_JUMP && r.nextFloat() > 6f / Math.max(6, bunnies.size())) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        float pitch = (b.rabbit.isBaby() ? 1.4f : 1f) * (0.85f + r.nextFloat() * 0.3f);
        level.playLocalSound(b.x, b.y, b.z, event, net.minecraft.sounds.SoundSource.NEUTRAL, volume.get().floatValue() * loud, pitch, false);
    }

    private static boolean blocked(ClientLevel level, double x, double z, double y) {
        double half = 0.22;
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(x - half, y + 0.05, z - half, x + half, y + 0.5, z + half);
        return !level.noCollision(box);
    }

    private static double ground(ClientLevel level, double x, double z, double near) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int start = (int) Math.floor(near) + 1;
        for (int y = start; y > start - 12; y--) {
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(bx, y, bz);
            net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
            net.minecraft.core.BlockPos above = pos.above();
            if (top <= near + 0.6) return top;
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
    }

    private void tick(Bunny b, ClientLevel level, LocalPlayer player, double rad, ThreadLocalRandom r) {
        Rabbit rabbit = b.rabbit;
        double groundY = ground(level, b.x, b.z, b.y);
        boolean onGround = b.vy == 0;

        if (b.pettedTicks > 0) {
            b.pettedTicks--;
            b.act = Act.SIT;
            b.actTicks = Math.max(b.actTicks, 10);
            b.yaw = yawTo(b.x, b.z, player.getX(), player.getZ());
        }
        if (--b.actTicks <= 0 && onGround) {
            Act[] acts = Act.values();
            b.act = acts[r.nextInt(acts.length)];
            b.actTicks = 30 + r.nextInt(90);
            b.chased = b.act == Act.CHASE_BUNNY && bunnies.size() > 1 ? bunnies.get(r.nextInt(bunnies.size())) : null;
            if (b.chased == b) b.act = Act.WANDER;
        }
        double fromYou = Math.hypot(b.x - player.getX(), b.z - player.getZ());
        if (fromYou > rad && b.act != Act.CHASE_YOU) {
            b.act = Act.CHASE_YOU;
            b.actTicks = 40;
        }

        double speed = 0;
        net.minecraft.world.entity.LivingEntity foe = attack.get() ? target(player) : null;
        if (foe != null && b.pettedTicks == 0) {
            if (b.hopCooldown > 0) b.hopCooldown--;
            double ring = 0.8 + (Math.abs(b.rabbit.getId()) % 3) * 0.45;
            b.slotAngle += 0.02;
            double sx = foe.getX() + Math.cos(b.slotAngle) * ring;
            double sz = foe.getZ() + Math.sin(b.slotAngle) * ring;
            double dx = sx - b.x;
            double dz = sz - b.z;
            double dist = Math.hypot(dx, dz);
            b.yaw = yawTo(b.x, b.z, foe.getX(), foe.getZ());
            if (onGround && b.hopCooldown == 0) {
                if (dist < 0.6) {
                    b.vy = 0.45 + r.nextDouble() * 0.35;
                    b.hopCooldown = 4 + r.nextInt(6);
                    b.yaw += (r.nextFloat() - 0.5f) * 50;
                } else {
                    b.vy = 0.3 + r.nextDouble() * 0.12;
                    b.hopCooldown = 1 + r.nextInt(3);
                }
                rabbit.handleEntityEvent((byte) 1);
                sound(b, net.minecraft.sounds.SoundEvents.RABBIT_JUMP, 0.35f, r);
            }
            boolean air = b.vy != 0;
            if (air && dist > 0.05) {
                double step = Math.min(dist, 0.3);
                double nx = b.x + dx / dist * step;
                double nz = b.z + dz / dist * step;
                if (canMove(b, level, nx, nz)) {
                    b.x = nx;
                    b.z = nz;
                }
            }
            b.y += b.vy;
            b.vy -= 0.08;
            double floor = ground(level, b.x, b.z, b.y);
            if (Math.hypot(foe.getX() - b.x, foe.getZ() - b.z) < 0.45 && b.y > foe.getY() + foe.getBbHeight() - 0.2 && b.vy < 0) floor = Math.max(floor, foe.getY() + foe.getBbHeight());
            if (b.y <= floor) {
                b.y = floor;
                b.vy = 0;
            }
            b.act = Act.WANDER;
            b.actTicks = 20;
            separate(b, level, player);
            place(b, rabbit);
            talk(b, rabbit, r);
            return;
        }
        switch (b.act) {
            case WANDER -> {
                if (r.nextFloat() < 0.04f) b.yaw += (r.nextFloat() - 0.5f) * 120;
                speed = 0.12;
            }
            case CHASE_YOU -> {
                b.slotAngle += 0.01;
                double sx = player.getX() + Math.cos(b.slotAngle) * b.slotDist;
                double sz = player.getZ() + Math.sin(b.slotAngle) * b.slotDist;
                double toSlot = Math.hypot(sx - b.x, sz - b.z);
                b.yaw = toSlot > 0.6 ? yawTo(b.x, b.z, sx, sz) : yawTo(b.x, b.z, player.getX(), player.getZ());
                speed = toSlot > 0.6 ? Math.min(0.26, 0.08 + toSlot * 0.05) : 0;
            }
            case CHASE_BUNNY -> {
                if (b.chased != null && !b.chased.rabbit.isRemoved()) {
                    b.yaw = yawTo(b.x, b.z, b.chased.x, b.chased.z);
                    speed = Math.hypot(b.chased.x - b.x, b.chased.z - b.z) > 0.8 ? 0.2 : 0;
                }
            }
            case FLEE -> {
                b.yaw = yawTo(player.getX(), player.getZ(), b.x, b.z);
                speed = fromYou < rad * 0.8 ? 0.25 : 0;
            }
            case SPIN -> b.yaw += 25;
            case BOUNCE, SIT -> {
            }
        }

        if (b.hopCooldown > 0) b.hopCooldown--;
        boolean wantsHop = b.act == Act.BOUNCE || (speed > 0 && b.act != Act.SPIN);
        if (onGround && wantsHop && b.hopCooldown == 0) {
            b.vy = b.act == Act.BOUNCE ? 0.55 + r.nextDouble() * 0.2 : 0.32 + r.nextDouble() * 0.1;
            b.hopCooldown = b.act == Act.BOUNCE ? 2 : 3 + r.nextInt(4);
            rabbit.handleEntityEvent((byte) 1);
                sound(b, net.minecraft.sounds.SoundEvents.RABBIT_JUMP, 0.35f, r);
        }
        boolean air = b.vy != 0;
        if (air && speed > 0) {
            double rad2 = Math.toRadians(b.yaw);
            double nx = b.x - Math.sin(rad2) * speed;
            double nz = b.z + Math.cos(rad2) * speed;
            if (!canMove(b, level, nx, nz)) b.yaw += 180;
            else {
                b.x = nx;
                b.z = nz;
            }
        }
        b.y += b.vy;
        b.vy -= 0.08;
        double floor = ground(level, b.x, b.z, b.y);
        if (b.y <= floor) {
            b.y = floor;
            b.vy = 0;
        }
        separate(b, level, player);
        place(b, rabbit);
        talk(b, rabbit, r);
    }

    private void separate(Bunny b, ClientLevel level, LocalPlayer player) {
        double px = 0, pz = 0;
        for (Bunny o : bunnies) {
            if (o == b) continue;
            double dx = b.x - o.x;
            double dz = b.z - o.z;
            double d2 = dx * dx + dz * dz;
            if (d2 > 0.49 || Math.abs(b.y - o.y) > 1) continue;
            double d = Math.sqrt(Math.max(d2, 1.0e-4));
            double push = (0.7 - d) * 0.25;
            px += dx / d * push;
            pz += dz / d * push;
        }
        List<net.minecraft.world.entity.LivingEntity> solid = new ArrayList<>(level.players());
        net.minecraft.world.entity.LivingEntity foe = attackingNow ? target(player) : null;
        if (foe != null && !solid.contains(foe)) solid.add(foe);
        for (net.minecraft.world.entity.LivingEntity e : solid) {
            if (b.y > e.getY() + e.getBbHeight() - 0.1 || b.y + 0.5 < e.getY()) continue;
            double dx = b.x - e.getX();
            double dz = b.z - e.getZ();
            double d = Math.hypot(dx, dz);
            double keep = e.getBbWidth() / 2 + 0.25 + (e == player ? 0.6 : 0);
            if (d >= keep) continue;
            if (d < 1.0e-3) {
                dx = Math.cos(b.slotAngle);
                dz = Math.sin(b.slotAngle);
                d = 1;
            }
            px += dx / d * (keep - d);
            pz += dz / d * (keep - d);
        }
        if (px == 0 && pz == 0) return;
        if (canMove(b, level, b.x + px, b.z)) b.x += px;
        if (canMove(b, level, b.x, b.z + pz)) b.z += pz;
    }

    private static void place(Bunny b, Rabbit rabbit) {
        rabbit.xo = rabbit.getX();
        rabbit.yo = rabbit.getY();
        rabbit.zo = rabbit.getZ();
        rabbit.setPos(b.x, b.y, b.z);
        rabbit.setDeltaMovement(Vec3.ZERO);
        rabbit.yRotO = rabbit.getYRot();
        rabbit.setYRot(b.yaw);
        rabbit.yBodyRot = b.yaw;
        rabbit.yHeadRot = b.yaw;
    }

    private void talk(Bunny b, Rabbit rabbit, ThreadLocalRandom r) {
        if (b.talkTicks > 0 && --b.talkTicks == 0) rabbit.setCustomNameVisible(false);
        if (b.talkTicks == 0 && r.nextFloat() < 0.004f * chatty.get().floatValue()) {
            String[] from = attackingNow ? ATTACK : PHRASES;
            rabbit.setCustomName(Component.literal(from[r.nextInt(from.length)]));
            rabbit.setCustomNameVisible(true);
            sound(b, attackingNow ? net.minecraft.sounds.SoundEvents.RABBIT_ATTACK : net.minecraft.sounds.SoundEvents.RABBIT_AMBIENT, 0.8f, r);
            b.talkTicks = 40 + r.nextInt(40);
        }
    }

    private boolean attackingNow;

    private static net.minecraft.world.entity.LivingEntity target(LocalPlayer player) {
        Entity aura = dev.boot.Ruhtles.MODULES.get(dev.features.combat.aura.AttackAura.class).getTarget();
        net.minecraft.world.entity.LivingEntity t = aura instanceof net.minecraft.world.entity.LivingEntity l ? l : dev.game.combat.CombatMemory.get().target();
        if (t == null || !t.isAlive() || t == player || dev.gfx.world.BeeBus.isFake(t) || t.distanceTo(player) > 40) return null;
        return t;
    }

    private static float yawTo(double fx, double fz, double tx, double tz) {
        return (float) Math.toDegrees(Math.atan2(-(tx - fx), tz - fz));
    }
}
